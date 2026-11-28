// app/src/main/java/com/domain/app/ui/settings/sections/PodPage.kt
package com.domain.app.ui.settings.sections

import android.graphics.BitmapFactory
import android.media.MediaPlayer
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.domain.app.backup.Pack
import com.domain.app.pod.PodContents
import com.domain.app.pod.PodEntry
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Your pod (docs/anthemos-2.md, "Your pod"): what is on it, read from the
 * pod itself. One tile for each kind of thing; tap one to see what's in it.
 * It only shows; nothing here changes the pod.
 */
@Composable
fun PodPage(onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val reader = remember {
        PodContents(context, EntryPointAccessors.fromApplication(context.applicationContext, PodEntry::class.java).dao())
    }
    var contents by remember { mutableStateOf<PodContents.Contents?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var reads by remember { mutableIntStateOf(0) }
    var open by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(reads) {
        busy = true
        problem = null
        runCatching { withContext(Dispatchers.IO) { reader.read() } }
            .onSuccess { contents = it }
            .onFailure { problem = it.message ?: "Couldn't read your pod" }
        busy = false
    }

    // One recording playing at a time, from the pod's copy.
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var playing by remember { mutableStateOf<String?>(null) }
    fun stop() {
        player?.release()
        player = null
        playing = null
    }
    DisposableEffect(Unit) { onDispose { stop() } }
    fun play(media: PodContents.Media) {
        stop()
        playing = media.podPath
        scope.launch {
            val file = withContext(Dispatchers.IO) {
                runCatching { reader.open(media.podPath)?.let { File(context.cacheDir, "pod-play.m4a").apply { writeBytes(it) } } }.getOrNull()
            }
            if (playing != media.podPath) return@launch
            if (file == null) {
                playing = null
                problem = "Couldn't open that recording from the pod"
                return@launch
            }
            player = runCatching {
                MediaPlayer().apply {
                    setDataSource(file.path)
                    setOnCompletionListener { stop() }
                    prepare()
                    start()
                }
            }.getOrElse { playing = null; null }
        }
    }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Your pod", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    IconButton(onClick = { reads++ }, enabled = !busy) { Icon(Icons.Filled.Refresh, contentDescription = "Look again") }
                    IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = "Close") }
                }

                val c = contents
                Text(
                    when {
                        busy && c == null -> "Opening your pod…"
                        busy -> "Looking again…"
                        c != null -> "${c.pod.removePrefix("https://")} · looked at ${TIME.format(c.checked.atZone(ZoneId.systemDefault()))}"
                        else -> ""
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                problem?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 4.dp)) }

                if (c == null) {
                    if (busy) Box(Modifier.fillMaxWidth().padding(top = 48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    return@Column
                }

                Column(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(GAP)
                ) {
                    fun toggle(key: String) { open = if (open == key) null else key }

                    Space(c)

                    val e = c.entries
                    Tile(
                        "Things said",
                        if (e.total == 0) "None yet" else "${plural(e.total, "entry", "entries")}${span(e.first, e.last)}",
                        expanded = open == "entries",
                        onClick = { toggle("entries") }
                    ) {
                        e.kinds.forEach { (kind, count) -> Line(kind, "$count") }
                        if (e.notThere > 0) Note("${plural(e.notThere, "entry", "entries")} on this phone not on the pod yet; the next sync sends them.")
                        if (e.notHere > 0) Note("${plural(e.notHere, "entry", "entries")} on the pod not on this phone.")
                        if (e.unread > 0) Note("${e.unread} of them not opened here; too many to read at once.")
                    }

                    Tile(
                        "Recordings",
                        if (c.recordings.isEmpty()) "None yet" else "${plural(c.recordings.size, "recording", "recordings")} · ${size(c.recordings.sumOf { it.size ?: 0 })}",
                        expanded = open == "recordings",
                        onClick = { toggle("recordings") }
                    ) {
                        c.recordings.forEach { r ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(r.title ?: day(r.modified), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        listOfNotNull(if (r.title != null) day(r.modified) else null, size(r.size ?: 0), if (r.file == null) "not on this phone" else null).joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { if (playing == r.podPath) stop() else play(r) }) {
                                    Icon(
                                        if (playing == r.podPath) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                                        contentDescription = if (playing == r.podPath) "Stop" else "Play"
                                    )
                                }
                            }
                        }
                    }

                    Tile(
                        "Sketches",
                        if (c.sketches.isEmpty()) "None yet" else "${plural(c.sketches.size, "sketch", "sketches")} · ${size(c.sketches.sumOf { it.size ?: 0 })}",
                        expanded = open == "sketches",
                        onClick = { toggle("sketches") }
                    ) {
                        c.sketches.chunked(3).forEach { row ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { s -> Thumb(s, reader, Modifier.weight(1f)) }
                                repeat(3 - row.size) { Box(Modifier.weight(1f)) }
                            }
                        }
                    }

                    val b = c.backup
                    Tile(
                        "Phone backup",
                        if (b == null) "Nothing backed up yet" else Pack.KINDS.joinToString(" · ") { "${b.total(it)} ${NAMES[it]}" },
                        expanded = open == "backup",
                        onClick = { toggle("backup") }
                    ) {
                        if (b == null) {
                            Note("Turn on Phone backup in Connections to keep your contacts, texts and calls here.")
                        } else {
                            Pack.KINDS.forEach { kind ->
                                val months = b.counts.keys.filter { Pack.kindOf(it) == kind }.mapNotNull { it.substringAfter(':', "").ifEmpty { null } }.sorted()
                                Line(NAMES[kind]!!.replaceFirstChar { it.uppercase() }, "${b.total(kind)}${if (months.isEmpty()) "" else ", ${month(months.first())} – ${month(months.last())}"}")
                            }
                            if (b.made > 0) Note("Last backed up ${TIME.format(Instant.ofEpochMilli(b.made).atZone(ZoneId.systemDefault()))}${if (b.phone.isNotBlank()) " from ${b.phone}" else ""}.")
                        }
                    }

                    Tile(
                        "Your voice",
                        if (c.voice == 0) "Not started" else "${c.voice} of ${c.voiceOf} sentences recorded",
                        expanded = false,
                        onClick = {}
                    ) {}
                }
            }
        }
    }
}

/** How much of the pod is used, and how much of that is Anthemos's. */
@Composable
private fun Space(c: PodContents.Contents) {
    Tile("Space", "${size(c.used)} of ${size(PodContents.QUOTA)}", expanded = true, onClick = {}) {
        LinearProgressIndicator(
            progress = { (c.used.toFloat() / PodContents.QUOTA).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
        )
        val other = c.used - c.usedByAnthemos
        if (other > 0) Note("Anthemos ${size(c.usedByAnthemos)}, everything else ${size(other)}.")
    }
}

/** A sketch from the pod's copy, or this phone's when it has one. */
@Composable
private fun Thumb(s: PodContents.Media, reader: PodContents, modifier: Modifier) {
    val image by produceState<ImageBitmap?>(null, s.podPath) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val bytes = s.file?.takeIf { it.exists() }?.readBytes() ?: reader.open(s.podPath) ?: return@runCatching null
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= THUMB) sample *= 2
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
            }.getOrNull()
        }
    }
    Box(
        modifier.aspectRatio(1f).border(1.dp, MaterialTheme.colorScheme.outline),
        contentAlignment = Alignment.Center
    ) {
        image?.let { Image(it, contentDescription = s.title ?: "Sketch", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
            ?: CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
    }
}

/** One tile: a thin line round a slightly raised block, its title in glaucous, what it holds under it. */
@Composable
private fun Tile(title: String, summary: String, expanded: Boolean, onClick: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(1.dp, MaterialTheme.colorScheme.outline)
            .clickable(onClick = onClick)
            .padding(14.dp)
    ) {
        Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Text(summary, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
        if (expanded) {
            Column(Modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { content() }
        }
    }
}

@Composable
private fun Line(name: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(name, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
}

private val GAP = 10.dp
private const val THUMB = 300
private val TIME = DateTimeFormatter.ofPattern("d MMM, h:mm a")
private val DAY = DateTimeFormatter.ofPattern("d MMM yyyy")
private val NAMES = mapOf(Pack.CONTACTS to "contacts", Pack.TEXTS to "texts", Pack.CALLS to "calls")

private fun plural(n: Int, one: String, many: String) = "$n ${if (n == 1) one else many}"

private fun day(at: Instant?) = at?.let { DAY.format(it.atZone(ZoneId.systemDefault())) } ?: "Undated"

private fun span(first: Instant?, last: Instant?): String =
    if (first == null || last == null) "" else ", ${day(first)} – ${day(last)}"

/** "2026-11" as "Nov 2026". */
private fun month(ym: String): String = runCatching {
    java.time.YearMonth.parse(ym).format(DateTimeFormatter.ofPattern("MMM yyyy"))
}.getOrDefault(ym)

private fun size(bytes: Long): String = when {
    bytes >= 1_000_000_000 -> "%.1f GB".format(bytes / 1e9)
    bytes >= 1_000_000 -> "%.0f MB".format(bytes / 1e6)
    bytes >= 1_000 -> "%.0f KB".format(bytes / 1e3)
    else -> "$bytes bytes"
}
