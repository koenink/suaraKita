package id.suarakita.personaltts

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Offline conversion of a recorded AAC/M4A reference into mono 16-bit PCM WAV. */
object VoiceSamplePreparer {
    data class Result(
        val wavFile: File,
        val durationSeconds: Double,
        val sampleRate: Int,
        val peak: Double,
        val rms: Double,
        val guidance: String
    )

    fun prepare(source: File, targetRate: Int = 22_050): Result {
        require(source.exists() && source.length() > 1024) { "File rekaman tidak ditemukan atau terlalu kecil." }
        val pcm: ByteArrayOutputStream
        var sourceRate = 0
        var sourceChannels = 1
        if (source.extension.equals("wav", ignoreCase = true)) {
            val wav = readPcmWav(source)
            pcm = ByteArrayOutputStream().apply { write(wav.third) }
            sourceRate = wav.first
            sourceChannels = wav.second
        } else {
            val extractor = MediaExtractor()
            var decoder: MediaCodec? = null
            pcm = ByteArrayOutputStream()
            try {
                extractor.setDataSource(source.absolutePath)
            var audioTrack = -1
            var inputFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrack = i
                    inputFormat = format
                    break
                }
            }
            require(audioTrack >= 0 && inputFormat != null) { "Track audio tidak ditemukan." }
            extractor.selectTrack(audioTrack)
            val mime = inputFormat.getString(MediaFormat.KEY_MIME) ?: error("Format audio tidak dikenal.")
            decoder = MediaCodec.createDecoderByType(mime)
            decoder.configure(inputFormat, null, null, 0)
            decoder.start()

            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var loops = 0
            while (!outputDone && loops++ < 200_000) {
                if (!inputDone) {
                    val inputIndex = decoder.dequeueInputBuffer(10_000)
                    if (inputIndex >= 0) {
                        val inputBuffer = decoder.getInputBuffer(inputIndex) ?: error("Input decoder tidak tersedia.")
                        inputBuffer.clear()
                        val size = extractor.readSampleData(inputBuffer, 0)
                        if (size < 0) {
                            decoder.queueInputBuffer(inputIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(inputIndex, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }

                when (val outputIndex = decoder.dequeueOutputBuffer(info, 10_000)) {
                    MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val format = decoder.outputFormat
                        sourceRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        sourceChannels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    }
                    MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                    else -> if (outputIndex >= 0) {
                        val outputBuffer = decoder.getOutputBuffer(outputIndex)
                        if (outputBuffer != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                            outputBuffer.position(info.offset)
                            outputBuffer.limit(info.offset + info.size)
                            val chunk = ByteArray(info.size)
                            outputBuffer.get(chunk)
                            pcm.write(chunk)
                        }
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
                        decoder.releaseOutputBuffer(outputIndex, false)
                    }
                }
            }
            require(outputDone) { "Proses dekode audio melewati batas waktu." }
            if (sourceRate <= 0) {
                sourceRate = inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                sourceChannels = inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            }
            } finally {
                runCatching { decoder?.stop() }
                runCatching { decoder?.release() }
                extractor.release()
            }
        }

        val raw = pcm.toByteArray()
        require(raw.size >= 4096) { "Audio hasil dekode terlalu pendek atau kosong." }
        val bytesPerFrame = sourceChannels * 2
        val frameCount = raw.size / bytesPerFrame
        require(frameCount > 0 && sourceRate > 0) { "Parameter audio tidak valid." }
        val mono = ShortArray(frameCount)
        val buffer = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        for (frame in 0 until frameCount) {
            var sum = 0L
            for (channel in 0 until sourceChannels) sum += buffer.short.toLong()
            mono[frame] = (sum / sourceChannels).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }

        val outputCount = max(1, (frameCount.toDouble() * targetRate / sourceRate).toInt())
        val resampled = ShortArray(outputCount)
        for (i in 0 until outputCount) {
            val position = i.toDouble() * sourceRate / targetRate
            val left = floor(position).toInt().coerceIn(0, frameCount - 1)
            val right = min(left + 1, frameCount - 1)
            val fraction = position - left
            val value = mono[left] * (1.0 - fraction) + mono[right] * fraction
            resampled[i] = value.toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }

        var peak = 0.0
        var sumSquares = 0.0
        for (sample in resampled) {
            val normalized = sample / 32768.0
            peak = max(peak, kotlin.math.abs(normalized))
            sumSquares += normalized * normalized
        }
        val rms = sqrt(sumSquares / resampled.size)
        val duration = resampled.size.toDouble() / targetRate
        val output = File(source.parentFile, source.nameWithoutExtension + "_prepared_22050.wav")
        writeWav(output, resampled, targetRate)
        val guidance = when {
            duration < 3.0 -> "Terlalu singkat. Rekam ulang minimal sekitar 5–10 detik."
            duration < 8.0 -> "Bisa diperiksa, tetapi sampel 10–20 detik yang bersih biasanya lebih informatif."
            duration > 60.0 -> "Sampel panjang. Pertimbangkan potong menjadi 10–30 detik yang bersih."
            peak < 0.03 -> "Volume sangat rendah. Rekam ulang lebih dekat ke mikrofon tanpa clipping."
            peak > 0.995 -> "Ada kemungkinan clipping. Rekam ulang dengan jarak mikrofon lebih baik."
            else -> "Format siap sebagai WAV mono PCM 16-bit 22.05 kHz. Pastikan hanya suara yang diizinkan."
        }
        return Result(output, duration, targetRate, peak, rms, guidance)
    }

    /** Read standard little-endian RIFF/WAVE PCM 16-bit files, including extra metadata chunks. */
    private fun readPcmWav(file: File): Triple<Int, Int, ByteArray> {
        val bytes = file.readBytes()
        require(bytes.size >= 44) { "Header WAV tidak lengkap." }
        fun ascii(offset: Int, length: Int) = String(bytes, offset, length, Charsets.US_ASCII)
        fun u16(offset: Int) = (bytes[offset].toInt() and 0xff) or ((bytes[offset + 1].toInt() and 0xff) shl 8)
        fun u32(offset: Int): Long = (bytes[offset].toLong() and 0xff) or
            ((bytes[offset + 1].toLong() and 0xff) shl 8) or
            ((bytes[offset + 2].toLong() and 0xff) shl 16) or
            ((bytes[offset + 3].toLong() and 0xff) shl 24)
        require(ascii(0, 4) == "RIFF" && ascii(8, 4) == "WAVE") { "File bukan WAV RIFF standar." }
        var offset = 12
        var format = -1
        var channels = 0
        var rate = 0
        var bits = 0
        var dataOffset = -1
        var dataSize = 0
        while (offset + 8 <= bytes.size) {
            val chunk = ascii(offset, 4)
            val size = u32(offset + 4).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            val start = offset + 8
            if (start + size > bytes.size) break
            when (chunk) {
                "fmt " -> if (size >= 16) {
                    format = u16(start)
                    channels = u16(start + 2)
                    rate = u32(start + 4).toInt()
                    bits = u16(start + 14)
                }
                "data" -> { dataOffset = start; dataSize = size; break }
            }
            offset = start + size + (size and 1)
        }
        require(format == 1 && bits == 16) { "WAV harus berupa PCM 16-bit tanpa kompresi." }
        require(channels in 1..2 && rate > 0) { "WAV harus mono atau stereo dengan sample rate valid." }
        require(dataOffset >= 0 && dataSize >= channels * 2) { "Chunk audio WAV tidak ditemukan atau kosong." }
        val usable = dataSize - (dataSize % (channels * 2))
        return Triple(rate, channels, bytes.copyOfRange(dataOffset, dataOffset + usable))
    }

    private fun writeWav(file: File, samples: ShortArray, sampleRate: Int) {
        val dataSize = samples.size * 2
        FileOutputStream(file).use { out ->
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            header.put("RIFF".toByteArray(Charsets.US_ASCII))
            header.putInt(36 + dataSize)
            header.put("WAVE".toByteArray(Charsets.US_ASCII))
            header.put("fmt ".toByteArray(Charsets.US_ASCII))
            header.putInt(16)
            header.putShort(1)
            header.putShort(1)
            header.putInt(sampleRate)
            header.putInt(sampleRate * 2)
            header.putShort(2)
            header.putShort(16)
            header.put("data".toByteArray(Charsets.US_ASCII))
            header.putInt(dataSize)
            out.write(header.array())
            val bytes = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
            samples.forEach { bytes.putShort(it) }
            out.write(bytes.array())
        }
    }
}
