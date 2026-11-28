// app/src/main/java/com/domain/app/pod/PodContents.kt
package com.domain.app.pod

import android.content.Context
import com.domain.app.backup.Pack
import com.domain.app.backup.PhoneBackup
import com.domain.app.core.storage.dao.DataPointDao
import com.domain.app.core.storage.entity.DataPointEntity
import com.domain.app.media.Saved
import com.domain.app.voice.Entry
import com.domain.app.voice.OwnVoice
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.time.Instant

/**
 * What is on your pod (docs/anthemos-2.md, "Your pod"), read from the pod
 * itself rather than from what the phone thinks it sent. Everything there is
 * sealed under scrambled names, so each is named here: one the phone also
 * has is known by its sealed name; one it doesn't is opened with the key.
 * Nothing is changed. Network: call off the main thread.
 */
class PodContents(private val context: Context, private val dao: DataPointDao) {

    data class Contents(
        val pod: String,
        val checked: Instant,
        val used: Long,
        val usedByAnthemos: Long,
        val entries: Entries,
        val recordings: List<Media>,
        val sketches: List<Media>,
        val backup: Pack.Index?,
        val voice: Int,
        val voiceOf: Int
    )

    data class Entries(
        val total: Int,
        val first: Instant?,
        val last: Instant?,
        /** What the readings found in the things said ("food", "drink"), and how many of each. */
        val kinds: List<Pair<String, Int>>,
        /** On the pod, not on this phone. */
        val notHere: Int,
        /** On this phone, not on the pod yet (the next sync sends them). */
        val notThere: Int,
        /** Too many to open on the phone at once; counted, not read. */
        val unread: Int
    )

    /** A recording or a sketch on the pod: its name if it was given one, and this phone's copy when it has one. */
    data class Media(val podPath: String, val title: String?, val size: Long?, val modified: Instant?, val file: File?)

    suspend fun read(): Contents {
        val (client, seal) = PodSync(context).open() ?: throw PodClient.PodError("Connect a pod first")
        val pod = PodSync(context).status().pod.orEmpty()
        val walked = walk(client, "")
        val anthemos = walked.filter { it.first.startsWith("anthemos/") }

        return Contents(
            pod = pod,
            checked = Instant.now(),
            used = walked.sumOf { it.second.size ?: 0 },
            usedByAnthemos = anthemos.sumOf { it.second.size ?: 0 },
            entries = entries(client, seal),
            recordings = media(client, seal, Saved.recordings(context), "recordings", AUDIO),
            sketches = media(client, seal, Saved.sketches(context), "sketches", PNG),
            backup = runCatching { PhoneBackup(context).look() }.getOrNull(),
            voice = client.list(OwnVoice.DIR).count { !it.endsWith("/") },
            voiceOf = OwnVoice(context).sentences.size
        )
    }

    /** The bytes of one, opened. */
    fun open(podPath: String): ByteArray? {
        val (client, seal) = PodSync(context).open() ?: return null
        return client.get(podPath)?.let(seal::open)
    }

    /** Every file under [container], with its path, a few folders deep. */
    private fun walk(client: PodClient, container: String, depth: Int = 0): List<Pair<String, PodClient.Held>> =
        client.contents(container).flatMap { held ->
            val path = container + held.name
            if (held.isContainer) {
                if (depth < MAX_DEPTH) walk(client, path, depth + 1) else emptyList()
            } else {
                listOf(path to held)
            }
        }

    private suspend fun entries(client: PodClient, seal: Seal): Entries {
        val there = client.list(PodSync.DIR).filterNot { it.endsWith("/") }.toSet()
        val phone = dao.getAllDataPoints().associateBy { seal.name(it.id) }
        val known = phone.filterKeys { it in there }.values.toList()
        val unknown = (there - phone.keys).toList()
        val opened = unknown.take(MAX_OPENED).mapNotNull { name ->
            runCatching { client.get(PodSync.DIR + name)?.let { PodSync.decode(String(seal.open(it))) } }.getOrNull()
        }
        val items = known + opened
        val kinds = items.flatMap(::kindsOf).groupingBy { it }.eachCount()
            .toList().sortedByDescending { it.second }
        return Entries(
            total = there.size,
            first = items.minOfOrNull { it.timestamp },
            last = items.maxOfOrNull { it.timestamp },
            kinds = kinds,
            notHere = unknown.size,
            notThere = phone.keys.count { it !in there },
            unread = (unknown.size - MAX_OPENED).coerceAtLeast(0)
        )
    }

    /** What one entry is: the kinds its reading found, or what kept it when it isn't a thing said. */
    private fun kindsOf(item: DataPointEntity): List<String> {
        if (item.pluginId != Entry.PLUGIN_ID) return listOf(item.pluginId)
        val found = runCatching {
            (Json.parseToJsonElement(item.valueJson).jsonObject["items"] as? JsonArray).orEmpty()
                .mapNotNull { (it as? JsonObject)?.get("kind")?.jsonPrimitive?.content }
        }.getOrDefault(emptyList())
        return found.distinct().ifEmpty { listOf(UNREAD_KIND) }
    }

    /**
     * Recordings or sketches. This phone's are known by their sealed names
     * (the name and transcript notes beside them are left out); one from
     * another phone is opened to tell a recording or sketch from a note.
     */
    private fun media(client: PodClient, seal: Seal, saved: Saved, kind: String, looks: (ByteArray) -> Boolean): List<Media> {
        val dir = "anthemos/$kind/v1/"
        val here = File(context.filesDir, kind).listFiles().orEmpty().associateBy { seal.name("$kind:${it.name}") }
        var opened = 0
        return client.contents(dir).filterNot { it.isContainer }.mapNotNull { held ->
            val file = here[held.name]
            when {
                file != null && file.extension == "txt" -> null
                file != null -> Media(dir + held.name, saved.note(file, "name"), held.size, held.modified, file)
                opened++ >= MAX_MEDIA_OPENED -> null
                else -> {
                    val head = runCatching { client.get(dir + held.name)?.let(seal::open) }.getOrNull()
                    if (head != null && looks(head)) Media(dir + held.name, null, held.size, held.modified, null) else null
                }
            }
        }.sortedByDescending { it.modified ?: Instant.EPOCH }
    }

    companion object {
        /** Entries on the pod and not on the phone opened at most at once. */
        private const val MAX_OPENED = 500
        /** Recordings or sketches from another phone opened at most; each is a download. */
        private const val MAX_MEDIA_OPENED = 30
        private const val MAX_DEPTH = 6
        /** An .m4a recording: "ftyp" four bytes in. */
        private val AUDIO = { b: ByteArray -> b.size > 8 && String(b, 4, 4, Charsets.US_ASCII) == "ftyp" }
        private val PNG = { b: ByteArray -> b.size > 8 && b[0] == 0x89.toByte() && String(b, 1, 3, Charsets.US_ASCII) == "PNG" }
        const val UNREAD_KIND = "not read yet"
        const val QUOTA = 1_000_000_000L
    }
}
