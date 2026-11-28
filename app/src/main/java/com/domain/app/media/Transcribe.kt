package com.domain.app.media

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import com.domain.app.voice.SpeechModel
import org.json.JSONObject
import org.vosk.Recognizer
import java.io.File

/**
 * The words spoken in a recording (docs/anthemos-2.md, "Record and Sketch"),
 * heard on the phone by the same Vosk model as Speak; nothing leaves it.
 */
object Transcribe {
    /** What was said, or "" if no one spoke. Slow: call off the main thread. */
    fun words(context: Context, file: File): String {
        val model = SpeechModel.get(context)
        val extractor = MediaExtractor().apply { setDataSource(file.path) }
        try {
            val track = (0 until extractor.trackCount).first {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            }
            val format = extractor.getTrackFormat(track)
            extractor.selectTrack(track)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            codec.configure(format, null, null, 0)
            codec.start()
            val recognizer = Recognizer(model, format.getInteger(MediaFormat.KEY_SAMPLE_RATE).toFloat())
            val said = mutableListOf<String>()
            try {
                val info = MediaCodec.BufferInfo()
                var fed = false
                while (true) {
                    if (!fed) {
                        val i = codec.dequeueInputBuffer(10_000)
                        if (i >= 0) {
                            val n = extractor.readSampleData(codec.getInputBuffer(i)!!, 0)
                            if (n < 0) {
                                codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                fed = true
                            } else {
                                codec.queueInputBuffer(i, 0, n, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                    val o = codec.dequeueOutputBuffer(info, 10_000)
                    if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        channels = codec.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    } else if (o >= 0) {
                        val pcm = ByteArray(info.size)
                        codec.getOutputBuffer(o)!!.apply { position(info.offset) }.get(pcm)
                        codec.releaseOutputBuffer(o, false)
                        val mono = if (channels > 1) mono(pcm, channels) else pcm
                        if (recognizer.acceptWaveForm(mono, mono.size)) text(recognizer.result)?.let(said::add)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                    }
                }
                text(recognizer.finalResult)?.let(said::add)
            } finally {
                recognizer.close()
                codec.stop()
                codec.release()
            }
            return said.joinToString(" ")
        } finally {
            extractor.release()
        }
    }

    private fun text(json: String): String? = JSONObject(json).optString("text").takeIf { it.isNotBlank() }

    /** 16-bit samples, channels interleaved, averaged into one. */
    private fun mono(pcm: ByteArray, channels: Int): ByteArray {
        val frames = pcm.size / (2 * channels)
        val out = ByteArray(frames * 2)
        for (f in 0 until frames) {
            var sum = 0
            for (c in 0 until channels) {
                val at = (f * channels + c) * 2
                sum += (pcm[at].toInt() and 0xff) or (pcm[at + 1].toInt() shl 8)
            }
            val v = sum / channels
            out[f * 2] = v.toByte()
            out[f * 2 + 1] = (v shr 8).toByte()
        }
        return out
    }
}
