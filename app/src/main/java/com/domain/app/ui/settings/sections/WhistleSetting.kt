// app/src/main/java/com/domain/app/ui/settings/sections/WhistleSetting.kt
package com.domain.app.ui.settings.sections

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.domain.app.ui.settings.SettingsItem
import com.domain.app.ui.settings.SettingsItemWithSwitch
import com.domain.app.voice.ClipRecorder
import com.domain.app.voice.Tune
import com.domain.app.voice.WakeService
import com.domain.app.voice.WhistleHearer
import com.domain.app.voice.YourWhistle

/**
 * Whistle to wake (docs/anthemos.md, "Whistle to wake"): listening for
 * your whistle, all the time, and teaching it your whistle by whistling it
 * three times. Turning it on asks for the microphone, then for "Display
 * over other apps", which lets it open Speak when it hears you.
 */
@Composable
fun WhistleSetting() {
    val context = LocalContext.current
    var taught by remember { mutableStateOf(YourWhistle.load(context) != null) }
    var on by remember { mutableStateOf(WakeService.on(context)) }
    var teaching by remember { mutableStateOf(false) }

    fun set(value: Boolean) {
        WakeService.set(context, value)
        on = value
        if (value && !Settings.canDrawOverlays(context)) {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    // The microphone first, for teaching it or for listening.
    var afterMic by remember { mutableStateOf<() -> Unit>({}) }
    val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) afterMic()
    }
    fun withMic(then: () -> Unit) {
        if (WakeService.allowed(context)) then() else { afterMic = then; mic.launch(Manifest.permission.RECORD_AUDIO) }
    }

    SettingsItemWithSwitch(
        icon = Icons.Default.Mic,
        title = "Whistle to wake",
        subtitle = when {
            !taught -> "Teach it your whistle, then whistle to start Speak."
            !on -> "Off. Turn on to start Speak by whistling."
            !Settings.canDrawOverlays(context) -> "On. Allow Display over other apps so it can open Speak."
            else -> listOfNotNull(
                WakeService.status ?: "Open Anthemos to start it",
                WakeService.lastHeard?.let { "Last heard: $it" }
            ).joinToString("\n")
        },
        checked = on,
        onCheckedChange = { value ->
            when {
                !value -> set(false)
                !taught -> withMic { teaching = true }
                else -> withMic { set(true) }
            }
        }
    )
    SettingsItem(
        icon = Icons.Default.GraphicEq,
        title = if (taught) "Teach it again" else "Teach it your whistle",
        subtitle = "Whistle the same short tune three times.",
        onClick = { withMic { teaching = true } }
    )

    if (teaching) TeachWhistle(
        onDone = { whistle ->
            YourWhistle.save(context, whistle)
            taught = true
            teaching = false
            WakeService.set(context, false) // a listener already running starts again with the new one
            set(true)
        },
        onCancel = { teaching = false }
    )
}

/** Three takes of your whistle, each recorded with Record and Stop. */
@Composable
private fun TeachWhistle(onDone: (YourWhistle) -> Unit, onCancel: () -> Unit) {
    val recorder = remember { ClipRecorder() }
    val takes = remember { mutableStateListOf<Tune>() }
    var recording by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    fun record() {
        message = null
        WakeService.appListening = true // the whistle listener lets go of the microphone
        recorder.start()
        recording = true
    }

    fun stop() {
        val tune = WhistleHearer.inWav(recorder.stop(), ClipRecorder.RATE)
        WakeService.appListening = false
        recording = false
        if (tune == null) {
            message = "No whistle in that. Try again: one clear whistle, close to the phone."
            return
        }
        takes += tune
        if (takes.size < YourWhistle.TAKES) return
        val whistle = YourWhistle.learn(takes.toList())
        if (whistle != null) return onDone(whistle)
        takes.clear()
        message = "Those three were too different from each other. Start again, whistling it the same way each time."
    }

    DisposableEffect(Unit) {
        onDispose { if (recording) { recorder.stop(); WakeService.appListening = false } }
    }

    AlertDialog(
        onDismissRequest = { if (!recording) onCancel() },
        title = { Text("Your whistle") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Whistle a short tune, a second or two, that you'd whistle the same way each time. Two notes, low then high, works well. Tap Record, whistle, tap Stop.",
                    style = MaterialTheme.typography.bodySmall
                )
                Text("Take ${minOf(takes.size + 1, YourWhistle.TAKES)} of ${YourWhistle.TAKES}", style = MaterialTheme.typography.titleMedium)
                if (recording) Text("Recording… tap Stop when you've whistled.", style = MaterialTheme.typography.bodySmall)
                message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            if (recording) TextButton(onClick = { stop() }) { Text("Stop") }
            else TextButton(onClick = { record() }) { Text("Record") }
        },
        dismissButton = {
            if (!recording) TextButton(onClick = onCancel) { Text("Cancel") }
        }
    )
}
