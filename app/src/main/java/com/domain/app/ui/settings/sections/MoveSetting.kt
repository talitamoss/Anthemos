package com.domain.app.ui.settings.sections

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Upgrade
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.domain.app.move.Move
import com.domain.app.ui.settings.SettingsItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Move to the new Anthemos (docs/anthemos.md, "Moving to the new
 * Anthemos"), shown only in the old one: install the new one, then hand
 * everything over to it, then uninstall this one.
 */
@Composable
fun MoveSetting() {
    val context = LocalContext.current
    if (!Move.isOld(context)) return MoveFailed()
    val scope = rememberCoroutineScope()
    // Back from installing the new one: look again.
    var resumed by remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) resumed++ }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val installed = remember(resumed) { Move.newInstalled(context) }
    var asking by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var moved by remember { mutableStateOf(false) }

    val handOver = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        Move.cleanUp(context)
        moved = result.resultCode == Activity.RESULT_OK
        status = if (moved) null else "The new Anthemos didn't take it. Try again."
    }

    SettingsItem(
        icon = Icons.Default.Upgrade,
        title = "Move to the new Anthemos",
        subtitle = status ?: when {
            moved -> "Moved. The new Anthemos has everything; link Kronk again there. Tap to uninstall this one."
            !installed -> "Anthemos has a new home on your phone. Tap to download it, install it, then come back here."
            else -> "The new Anthemos is installed. Tap to move everything into it: recordings, sketches, voice, settings and your log."
        },
        onClick = {
            when {
                moved -> context.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${Move.OLD}")))
                !installed -> context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(NEW_APK)))
                else -> asking = true
            }
        }
    )

    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            text = { Text("Move everything into the new Anthemos? Anything already in it is replaced. This one stays as it is until you uninstall it.") },
            confirmButton = {
                TextButton(onClick = {
                    asking = false
                    status = "Packing…"
                    scope.launch {
                        val packed = runCatching { withContext(Dispatchers.IO) { Move.pack(context) } }
                        packed.onSuccess { file ->
                            status = "Handing over…"
                            val uri = FileProvider.getUriForFile(context, "${context.packageName}.move", file)
                            handOver.launch(
                                Intent(Move.ACTION).setPackage(Move.NEW).setData(uri)
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            )
                        }.onFailure { status = "Couldn't pack it: ${it.message ?: "try again"}" }
                    }
                }) { Text("Move") }
            },
            dismissButton = { TextButton(onClick = { asking = false }) { Text("Not now") } }
        )
    }
}

/** In the new Anthemos: only if a move didn't finish, and why. */
@Composable
private fun MoveFailed() {
    val why = Move.failed(LocalContext.current) ?: return
    SettingsItem(
        icon = Icons.Default.Upgrade,
        title = "The move didn't finish",
        subtitle = "It will try again next time Anthemos opens. $why",
        onClick = {}
    )
}

private const val NEW_APK = "https://anthemos.org/builds/anthemos-latest.apk"
