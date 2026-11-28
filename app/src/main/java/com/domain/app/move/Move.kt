package com.domain.app.move

import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Moving to the new Anthemos (docs/anthemos.md, "Moving to the new
 * Anthemos"; Tal, 2026-11-28): the app's id went from com.anthemos.app.two
 * to com.anthemos.app, which Android treats as another app. The old one
 * packs everything into one file and hands it to the new one on the same
 * phone, which puts it in place the next time it starts.
 *
 * Settings kept locked with the phone's keystore (EncryptedSharedPreferences,
 * told apart by the keyset it keeps in the same file) can't be copied as files,
 * since each app's keystore is its own: the old app writes them out plainly
 * inside the file, and the new one locks them again with its own key. The
 * file goes only to an app signed with the same key, and is deleted once
 * handed over.
 */
object Move {
    const val OLD = "com.anthemos.app.two"
    const val NEW = "com.anthemos.app"
    const val ACTION = "com.anthemos.MOVE_IN"

    /** EncryptedSharedPreferences keeps its keys under this, in the same file. */
    private const val KEYSET = "__androidx_security_crypto_encrypted_prefs_key_keyset__"

    /** Not moved: Kronk's link rests on a key that can't leave the old app's keystore, so it's linked again. */
    private val LEFT = setOf("anthemos_kronk")

    /** Not moved: unpacked again from the app (voice/SpeechModel.kt). */
    private const val MODEL = "vosk-model-small-en-us-0.15"

    private const val STAGED = "move-in.zip"
    private const val FAILED = "move-failed.txt"

    fun isOld(context: Context) = context.packageName == OLD

    fun newInstalled(context: Context) = runCatching { context.packageManager.getPackageInfo(NEW, 0) }.isSuccess

    /** Old app: everything in one file, in the cache, to hand over. */
    fun pack(context: Context): File {
        cleanUp(context)
        val out = File(context.cacheDir, "move/anthemos.zip").apply { parentFile?.mkdirs() }
        ZipOutputStream(out.outputStream().buffered()).use { zip ->
            fun add(name: String, file: File) {
                zip.putNextEntry(ZipEntry(name))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
            context.filesDir.walkTopDown()
                .onEnter { it.name != MODEL }
                .filter { it.isFile && it.name != STAGED }
                .forEach { add("files/" + it.relativeTo(context.filesDir).path, it) }
            context.getDatabasePath("x").parentFile?.listFiles().orEmpty()
                .filter { it.isFile }
                .forEach { add("databases/" + it.name, it) }
            zip.putNextEntry(ZipEntry("prefs.json"))
            zip.write(prefs(context).toString().toByteArray())
            zip.closeEntry()
        }
        return out
    }

    /** Old app: the handed-over file holds settings written out plainly, so it goes once handed over. */
    fun cleanUp(context: Context) {
        File(context.cacheDir, "move").deleteRecursively()
    }

    /** New app: takes the file only from the old app, signed as this one is, and keeps it for the next start. */
    fun stage(context: Context, from: String?, uri: Uri) {
        val pm = context.packageManager
        require(from == OLD && pm.checkSignatures(OLD, context.packageName) == PackageManager.SIGNATURE_MATCH) {
            "That didn't come from Anthemos"
        }
        val staged = File(context.filesDir, STAGED)
        context.contentResolver.openInputStream(uri)!!.use { input -> staged.outputStream().use { input.copyTo(it) } }
    }

    /** New app: why the last move didn't finish, if it didn't. */
    fun failed(context: Context): String? = File(context.filesDir, FAILED).takeIf { it.exists() }?.readText()

    /**
     * New app, first thing at each start: puts a staged move in place, replacing what's here.
     * If it fails, the file stays for the next start and Settings says why.
     */
    fun applyStaged(context: Context) {
        val staged = File(context.filesDir, STAGED)
        if (!staged.exists()) return
        val failed = File(context.filesDir, FAILED)
        runCatching { apply(context, staged) }
            .onSuccess { staged.delete(); failed.delete() }
            .onFailure { failed.writeText("${it.javaClass.simpleName}: ${it.message}") }
    }

    private fun apply(context: Context, staged: File) {
        val databases = context.getDatabasePath("x").parentFile!!.apply { mkdirs() }
        databases.listFiles().orEmpty().forEach { it.delete() }
        ZipInputStream(staged.inputStream().buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name
                when {
                    name == "prefs.json" -> restorePrefs(context, JSONObject(zip.readBytes().decodeToString()))
                    name.startsWith("files/") -> write(context.filesDir, name.removePrefix("files/"), zip)
                    name.startsWith("databases/") -> write(databases, name.removePrefix("databases/"), zip)
                }
            }
        }
    }

    private fun write(root: File, path: String, zip: ZipInputStream) {
        val to = File(root, path)
        // Nothing outside where it belongs.
        require(to.canonicalPath.startsWith(root.canonicalPath + File.separator)) { "Bad path in the move: $path" }
        to.parentFile?.mkdirs()
        to.outputStream().use { zip.copyTo(it) }
    }

    private fun open(context: Context, name: String, locked: Boolean): SharedPreferences =
        if (locked) {
            EncryptedSharedPreferences.create(
                context, name,
                MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } else {
            context.getSharedPreferences(name, Context.MODE_PRIVATE)
        }

    /** Every settings file, by name, each value with its type. */
    private fun prefs(context: Context): JSONObject {
        val all = JSONObject()
        val names = File(context.dataDir, "shared_prefs").listFiles().orEmpty()
            .filter { it.extension == "xml" }
            .map { it.nameWithoutExtension }
            .filter { it !in LEFT && !it.startsWith("__androidx_security") }
        for (name in names) {
            val locked = context.getSharedPreferences(name, Context.MODE_PRIVATE).contains(KEYSET)
            val values = JSONObject()
            for ((key, value) in open(context, name, locked).all) {
                val typed = when (value) {
                    is String -> "s" to value
                    is Boolean -> "b" to value
                    is Int -> "i" to value
                    is Long -> "l" to value
                    is Float -> "f" to value.toDouble()
                    is Set<*> -> "set" to JSONArray(value.map { it.toString() })
                    else -> continue
                }
                values.put(key, JSONObject().put("t", typed.first).put("v", typed.second))
            }
            all.put(name, JSONObject().put("locked", locked).put("values", values))
        }
        return all
    }

    private fun restorePrefs(context: Context, all: JSONObject) {
        for (name in all.keys()) {
            val o = all.getJSONObject(name)
            val values = o.getJSONObject("values")
            val edit = open(context, name, o.getBoolean("locked")).edit().clear()
            for (key in values.keys()) {
                val v = values.getJSONObject(key)
                when (v.getString("t")) {
                    "s" -> edit.putString(key, v.getString("v"))
                    "b" -> edit.putBoolean(key, v.getBoolean("v"))
                    "i" -> edit.putInt(key, v.getInt("v"))
                    "l" -> edit.putLong(key, v.getLong("v"))
                    "f" -> edit.putFloat(key, v.getDouble("v").toFloat())
                    "set" -> edit.putStringSet(key, v.getJSONArray("v").let { a -> (0 until a.length()).map(a::getString).toSet() })
                }
            }
            edit.commit()
        }
    }
}
