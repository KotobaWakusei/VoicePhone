package dev.ygkali.vocalchat.asr

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.nio.ByteOrder

/**
 * 音频文件解码：任意系统可解格式（M4A/AAC/MP3/WAV…）→ 16k 单声道 FloatArray（-1..1），
 * 直接可喂 sherpa-onnx acceptWaveform。MediaExtractor 找音轨 + MediaCodec 硬解 + 线性重采样。
 */
object AudioFileDecoder {

    /**
     * 阻塞解码整个文件。失败抛异常；输出定长 16k 单声道 PCM。
     */
    fun decodeTo16kMono(path: String): FloatArray {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(path)
            var trackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) { trackIndex = i; format = f; break }
            }
            require(trackIndex >= 0 && format != null) { "无音频轨" }
            extractor.selectTrack(trackIndex)

            val srcMime = format!!.getString(MediaFormat.KEY_MIME)!!
            val srcRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val srcChannels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION))
                format.getLong(MediaFormat.KEY_DURATION) else 0L

            val codec = MediaCodec.createDecoderByType(srcMime)
            codec.configure(format, null, null, 0)
            codec.start()

            // 估容量：时长×16k，未知时长按 5 分钟上限
            val capSamples = (if (durationUs > 0) durationUs / 1_000_000 * 16_000 else 300 * 16_000).toInt() + 16_000
            var pcm = FloatArray(capSamples)
            var filled = 0

            fun appendResampled(input: ShortArray, count: Int) {
                val need = (count.toLong() * 16_000 / srcRate + 64).toInt() * 1
                if (filled + need > pcm.size) {
                    pcm = pcm.copyOf((pcm.size * 2).coerceAtLeast(filled + need))
                }
                // 线性插值重采样 + 声道混合
                val ratio = srcRate.toDouble() / 16_000.0
                var outIdx = 0
                var pos = 0.0
                while (pos < count - 1) {
                    val i = pos.toInt()
                    val frac = pos - i
                    val l = when {
                        srcChannels >= 2 -> (input[i * 2].toInt() + input[i * 2 + 1].toInt()) / 2.0
                        else -> input[i].toDouble()
                    }
                    val iNext = (i + 1) * srcChannels.coerceAtLeast(1)
                    val r = when {
                        srcChannels >= 2 && iNext + 1 < count -> (input[iNext].toInt() + input[iNext + 1].toInt()) / 2.0
                        srcChannels >= 2 && i * 2 + 1 < count -> input[i * 2 + 1].toDouble()
                        else -> input[i.coerceAtMost(count - 1)].toDouble()
                    }
                    val v = ((l + (r - l) * frac) / 32768.0).toFloat()
                    pcm[filled + outIdx] = v
                    outIdx++
                    pos += ratio
                }
                filled += outIdx
            }

            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val buf = codec.getInputBuffer(inIdx)!!
                        val size = extractor.readSampleData(buf, 0)
                        if (size < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)!!
                        val shorts = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                        val count = info.size / 2
                        val arr = ShortArray(count)
                        shorts.get(arr)
                        appendResampled(arr, count)
                        codec.releaseOutputBuffer(outIdx, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    }
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> { /* 新格式无需处理，声道/采样率不变 */ }
                }
            }
            codec.stop()
            codec.release()
            return pcm.copyOf(filled)
        } finally {
            extractor.release()
        }
    }
}