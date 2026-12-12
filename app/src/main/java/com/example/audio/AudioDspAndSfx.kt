package com.example.audio

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import com.example.data.AcousticCheck
import com.example.data.SlideItem
import com.example.data.SlideType
import com.example.data.StudioSettings
import com.example.data.calculateSlideTiming
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

object AudioDspAndSfx {

    const val SAMPLE_RATE = 44100

    fun generateWhoosh(volume: Float, sr: Int = SAMPLE_RATE): FloatArray {
        val len = (0.17f * sr).toInt()
        val out = FloatArray(len)
        var phase = 0.0
        for (i in 0 until len) {
            val t = i.toFloat() / sr
            val freq = 190.0 * (540.0 / 190.0).pow((t / 0.14).coerceIn(0.0, 1.0))
            phase += 2.0 * PI * freq / sr
            val env = when {
                t < 0.04f -> 0.001f + (0.20f - 0.001f) * (t / 0.04f)
                t < 0.16f -> 0.20f * (0.001f / 0.20f).pow(((t - 0.04f) / 0.12f).coerceIn(0f, 1f))
                else -> 0f
            }
            out[i] = (sin(phase) * env * volume).toFloat()
        }
        return out
    }

    fun generateOptionPop(volume: Float, sr: Int = SAMPLE_RATE): FloatArray {
        val len = (0.08f * sr).toInt()
        val out = FloatArray(len)
        var phase = 0.0
        for (i in 0 until len) {
            val t = i.toFloat() / sr
            val freq = 440.0 * (780.0 / 440.0).pow((t / 0.06).coerceIn(0.0, 1.0))
            phase += 2.0 * PI * freq / sr
            val env = if (t < 0.075f) 0.20f * (0.001f / 0.20f).pow((t / 0.075f).coerceIn(0f, 1f)) else 0f
            out[i] = (sin(phase) * env * volume).toFloat()
        }
        return out
    }

    fun generateTick(urgent: Boolean, volume: Float, sr: Int = SAMPLE_RATE): FloatArray {
        val len = (0.06f * sr).toInt()
        val out = FloatArray(len)
        var phase = 0.0
        val startFreq = if (urgent) 1140.0 else 860.0
        for (i in 0 until len) {
            val t = i.toFloat() / sr
            val freq = startFreq * (300.0 / startFreq).pow((t / 0.045).coerceIn(0.0, 1.0))
            phase += freq / sr
            val frac = phase - kotlin.math.floor(phase)
            val tri = 4.0 * abs(frac - 0.5) - 1.0
            val env = if (t < 0.055f) 0.24f * (0.001f / 0.24f).pow((t / 0.055f).coerceIn(0f, 1f)) else 0f
            out[i] = (tri * env * volume).toFloat()
        }
        return out
    }

    fun generateDing(volume: Float, sr: Int = SAMPLE_RATE): FloatArray {
        val len = (0.72f * sr).toInt()
        val out = FloatArray(len)
        val freqs = doubleArrayOf(1046.5, 1318.5, 1568.0)
        freqs.forEachIndexed { idx, freq ->
            val startOff = (idx * 0.055f * sr).toInt()
            val noteLen = (0.58f * sr).toInt()
            for (i in 0 until noteLen) {
                val pos = startOff + i
                if (pos >= len) break
                val t = i.toFloat() / sr
                val env = when {
                    t < 0.015f -> 0.001f + (0.22f - 0.001f) * (t / 0.015f)
                    t < 0.55f -> 0.22f * (0.001f / 0.22f).pow(((t - 0.015f) / 0.535f).coerceIn(0f, 1f))
                    else -> 0f
                }
                out[pos] += (sin(2.0 * PI * freq * t) * env * volume).toFloat()
            }
        }
        return out
    }

    /**
     * Studio Broadcast Voice Polish:
     * 1) Clean 2nd-order Butterworth 85Hz high-pass filter (removes mic rumble/pops without coloring tone).
     * 2) Smooth soft-knee broadcast dynamics compressor (-20dB, 3:1, 10ms attack / 180ms release).
     * 3) Transparent peak limiter at -1.2 dBFS (zero harsh harmonic distortion or robotic fuzz).
     */
    fun applyVoicePolish(samples: FloatArray, sr: Int = SAMPLE_RATE): FloatArray {
        if (samples.isEmpty()) return FloatArray(0)
        val out = FloatArray(samples.size)

        // 2nd-order Butterworth High-Pass at 85Hz
        val omega = 2.0 * PI * 85.0 / sr
        val sn = sin(omega)
        val cs = cos(omega)
        val alpha = sn / (2.0 * 0.70710678) // Q = 1/sqrt(2)
        val a0 = 1.0 + alpha
        val b0 = ((1.0 + cs) / 2.0) / a0
        val b1 = (-(1.0 + cs)) / a0
        val b2 = ((1.0 + cs) / 2.0) / a0
        val a1 = (-2.0 * cs) / a0
        val a2 = (1.0 - alpha) / a0

        var x1 = 0.0
        var x2 = 0.0
        var y1 = 0.0
        var y2 = 0.0

        // Smooth compressor envelope
        var env = 0f
        val attackCoeff = exp(-1.0f / (0.010f * sr))
        val releaseCoeff = exp(-1.0f / (0.180f * sr))
        val thresholdDb = -20f
        val kneeDb = 6f
        val ratio = 3.0f
        var maxAbs = 0f

        for (i in samples.indices) {
            val x0 = samples[i].toDouble()
            val y0 = b0 * x0 + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1; x1 = x0
            y2 = y1; y1 = y0

            val hp = y0.toFloat()
            val level = abs(hp)
            env = if (level > env) {
                attackCoeff * env + (1f - attackCoeff) * level
            } else {
                releaseCoeff * env + (1f - releaseCoeff) * level
            }

            val envDb = 20f * log10(max(env, 1e-6f))
            val gainDb = when {
                envDb <= thresholdDb - kneeDb / 2f -> 0f
                envDb >= thresholdDb + kneeDb / 2f -> (thresholdDb - envDb) * (1f - 1f / ratio)
                else -> {
                    val delta = envDb - (thresholdDb - kneeDb / 2f)
                    -(1f - 1f / ratio) * (delta * delta) / (2f * kneeDb)
                }
            }
            val comp = hp * 10f.pow(gainDb / 20f) * 1.25f
            out[i] = comp
            val a = abs(comp)
            if (a > maxAbs) maxAbs = a
        }

        // Gentle peak normalization + transparent soft ceiling (keeps voice crisp & natural)
        val normScale = if (maxAbs > 0.88f) 0.88f / maxAbs else 1.0f
        if (normScale < 1.0f) {
            for (i in out.indices) {
                out[i] *= normScale
            }
        }
        // 5ms fade-in and fade-out to eliminate click/pop at voice clip edges
        val fadeSamples = min((0.005f * sr).toInt(), out.size / 4)
        for (i in 0 until fadeSamples) {
            val g = i.toFloat() / fadeSamples
            out[i] *= g
            out[out.lastIndex - i] *= g
        }
        return out
    }

    /**
     * True WSOLA (Waveform Similarity Overlap-Add) pitch-preserving time-scale modification.
     * Searches for the highest waveform cross-correlation match before every splice so
     * consecutive pitch periods stay phase-locked — producing 100% smooth, natural,
     * ZERO-robotic speech at any speed between 1.00x and 1.20x!
     */
    fun timeStretchPitchSafe(samples: FloatArray, speed: Float, sr: Int = SAMPLE_RATE): FloatArray {
        if (samples.size < sr / 10 || abs(speed - 1.0f) < 0.004f) return samples.copyOf()
        val s = speed.coerceIn(0.85f, 1.35f)

        val overlap = (0.015f * sr).toInt()      // 15ms smooth Hann crossfade region
        val frameLen = (0.045f * sr).toInt()     // 45ms frame length
        val synHop = frameLen - overlap          // 30ms synthesis advance
        val searchDelta = (0.012f * sr).toInt()  // +/- 12ms correlation search window (covers 80Hz-500Hz vocal pitch!)

        val estOutLen = max(frameLen, (samples.size / s).roundToInt())
        val out = FloatArray(estOutLen + frameLen * 2)

        // Precompute raised-cosine crossfade ramps (sum to exactly 1.0 -> zero amplitude modulation!)
        val fadeIn = FloatArray(overlap) { i ->
            (0.5 * (1.0 - cos(PI * i / overlap))).toFloat()
        }
        val fadeOut = FloatArray(overlap) { i -> 1f - fadeIn[i] }

        // Copy first frame directly
        val firstCopy = min(frameLen, samples.size)
        System.arraycopy(samples, 0, out, 0, firstCopy)

        var outPos = synHop
        var naturalInPos = synHop // Where the previous segment naturally continued in the input
        var stepIdx = 1

        while (true) {
            val targetInPos = (stepIdx * synHop * s).roundToInt()
            if (targetInPos + frameLen >= samples.size) break
            if (outPos + frameLen >= out.size) break

            // Find best alignment offset around targetInPos matching the natural continuation waveform
            val bestInPos = if (naturalInPos + overlap < samples.size) {
                findBestCorrelationOffset(
                    samples = samples,
                    refStart = naturalInPos,
                    targetCenter = targetInPos,
                    searchDelta = searchDelta,
                    compareLen = overlap
                )
            } else {
                targetInPos
            }

            // Crossfade the overlap region cleanly (fadeOut existing tail + fadeIn new aligned segment)
            for (i in 0 until overlap) {
                out[outPos + i] = out[outPos + i] * fadeOut[i] + samples[bestInPos + i] * fadeIn[i]
            }
            // Copy the non-overlapping body directly (zero distortion or double-windowing!)
            val bodyLen = frameLen - overlap
            val safeBody = min(bodyLen, min(samples.size - (bestInPos + overlap), out.size - (outPos + overlap)))
            if (safeBody > 0) {
                System.arraycopy(samples, bestInPos + overlap, out, outPos + overlap, safeBody)
            }

            naturalInPos = bestInPos + synHop
            outPos += synHop
            stepIdx++
        }

        val finalLen = min(outPos + overlap, out.size).coerceAtLeast(1)
        return out.copyOf(finalLen)
    }

    private fun findBestCorrelationOffset(
        samples: FloatArray,
        refStart: Int,
        targetCenter: Int,
        searchDelta: Int,
        compareLen: Int
    ): Int {
        val minStart = max(0, targetCenter - searchDelta)
        val maxStart = min(samples.size - compareLen - 1, targetCenter + searchDelta)
        if (minStart >= maxStart) return targetCenter.coerceIn(0, max(0, samples.size - compareLen - 1))

        // Coarse search (step 4) then fine search (step 1) for fast, exact phase locking
        var bestPos = targetCenter.coerceIn(minStart, maxStart)
        var bestScore = Double.NEGATIVE_INFINITY

        // Reference energy for normalized correlation
        var refEnergy = 1e-9
        var k = 0
        while (k < compareLen) {
            val r = samples[refStart + k].toDouble()
            refEnergy += r * r
            k += 2
        }

        var cand = minStart
        while (cand <= maxStart) {
            var dot = 0.0
            var candEnergy = 1e-9
            var j = 0
            while (j < compareLen) {
                val r = samples[refStart + j].toDouble()
                val c = samples[cand + j].toDouble()
                dot += r * c
                candEnergy += c * c
                j += 2
            }
            val score = dot / sqrt(refEnergy * candEnergy)
            if (score > bestScore) {
                bestScore = score
                bestPos = cand
            }
            cand += 4
        }

        // Fine refinement +/- 4 samples around coarse peak
        val fineMin = max(minStart, bestPos - 4)
        val fineMax = min(maxStart, bestPos + 4)
        for (cPos in fineMin..fineMax) {
            var dot = 0.0
            var candEnergy = 1e-9
            for (j in 0 until compareLen step 2) {
                val r = samples[refStart + j].toDouble()
                val c = samples[cPos + j].toDouble()
                dot += r * c
                candEnergy += c * c
            }
            val score = dot / sqrt(refEnergy * candEnergy)
            if (score > bestScore) {
                bestScore = score
                bestPos = cPos
            }
        }
        return bestPos
    }

    /**
     * 4 Instant Acoustic Checks matching the HTML Gatekeeper logic.
     */
    fun computeAcousticChecks(samples: FloatArray, sr: Int = SAMPLE_RATE): List<AcousticCheck> {
        if (samples.isEmpty()) return emptyList()
        val duration = samples.size.toFloat() / sr
        val fLen = max(1, (sr * 0.05f).toInt())
        val rmsList = ArrayList<Float>(samples.size / fLen + 1)
        var peak = 0f
        var sumSq = 0.0

        var i = 0
        while (i < samples.size) {
            var fSq = 0.0
            val end = min(i + fLen, samples.size)
            for (j in i until end) {
                val v = samples[j]
                val av = abs(v)
                if (av > peak) peak = av
                val sq = (v * v).toDouble()
                fSq += sq
                sumSq += sq
            }
            rmsList.add(sqrt(fSq / max(1, end - i)).toFloat())
            i += fLen
        }

        val rms = sqrt(sumSq / samples.size).toFloat()
        val rmsDb = 20f * log10(max(rms, 1e-6f))
        val peakDb = 20f * log10(max(peak, 1e-6f))

        val volPass = rmsDb >= -25f && peakDb <= -0.6f
        val volVal = when {
            peakDb > -0.6f -> "Clipping!"
            rmsDb < -25f -> "Low (${rmsDb.roundToInt()}dB)"
            else -> "Ideal (${rmsDb.roundToInt()}dB)"
        }

        val thresh = max(0.015f, rms * 0.35f)
        val voiced = rmsList.filter { it >= thresh }
        val meanV = if (voiced.isNotEmpty()) voiced.sum() / voiced.size else 1e-5f
        val varV = if (voiced.isNotEmpty()) {
            voiced.fold(0.0) { acc, v -> acc + (v - meanV).toDouble().pow(2) } / voiced.size
        } else 0.0
        val cv = sqrt(varV).toFloat() / max(meanV, 1e-5f)
        val engPass = cv >= 0.28f && rmsDb >= -26f

        val sorted = rmsList.sorted()
        val p15 = sorted.getOrElse((sorted.size * 0.15f).toInt()) { 1e-6f }
        val floorDb = 20f * log10(max(p15, 1e-6f))
        val noisePass = floorDb <= -35f

        val flowPass = duration >= 1.5f

        return listOf(
            AcousticCheck("volume", "Volume", volPass, volVal),
            AcousticCheck("energy", "Energy", engPass, if (engPass) "Lively Punch" else "Thoda Flat"),
            AcousticCheck("noise", "Noise", noisePass, "${floorDb.roundToInt()} dB"),
            AcousticCheck("flow", "Flow", flowPass, "${"%.1f".format(duration)}s Natural")
        )
    }

    fun mixMasterTrack(
        slides: List<SlideItem>,
        indices: List<Int>,
        settings: StudioSettings,
        sr: Int = SAMPLE_RATE
    ): FloatArray {
        val totalDur = indices.sumOf { slides[it].duration.toDouble() }.toFloat().coerceAtLeast(0.5f)
        val totalSamples = ceil(totalDur * sr).toInt()
        val mix = FloatArray(totalSamples)

        val bgmPcm = settings.bgmPath?.let { path ->
            val f = File(path)
            if (f.exists() && settings.bgmVol > 0.005f) {
                runCatching { decodeAnyAudioToMonoPcm(f, sr) }.getOrNull()
            } else null
        }
        val voiceMask = if (bgmPcm != null && bgmPcm.isNotEmpty()) BooleanArray(totalSamples) else null

        val whoosh = if (settings.sfxWhoosh) generateWhoosh(settings.sfxVol, sr) else null
        val pop = if (settings.sfxPop) generateOptionPop(settings.sfxVol, sr) else null
        val tickNormal = if (settings.sfxTick) generateTick(false, settings.sfxVol, sr) else null
        val tickUrgent = if (settings.sfxTick) generateTick(true, settings.sfxVol, sr) else null
        val ding = if (settings.sfxDing) generateDing(settings.sfxVol, sr) else null

        var cursorSec = 0f
        for (idx in indices) {
            val s = slides[idx]
            val tm = calculateSlideTiming(s)

            if (whoosh != null) addInto(mix, whoosh, (cursorSec * sr).toInt())
            if (s.type == SlideType.A && ding != null) {
                addInto(mix, ding, ((cursorSec + 0.2f) * sr).toInt())
            }

            if (!s.voicePath.isNullOrBlank()) {
                val vf = File(s.voicePath)
                if (vf.exists()) {
                    val rawVoice = decodeWav16Bit(vf, sr)
                    val stretched = timeStretchPitchSafe(rawVoice, s.voiceSpeed, sr)
                    val finalVoice = if (settings.voicePolish) applyVoicePolish(stretched, sr) else stretched
                    val startIdx = ((cursorSec + 0.25f) * sr).toInt()
                    val slideEndIdx = min(totalSamples, ((cursorSec + s.duration) * sr).toInt())
                    for (i in finalVoice.indices) {
                        val pos = startIdx + i
                        if (pos in 0 until slideEndIdx) {
                            mix[pos] += finalVoice[i]
                            if (voiceMask != null) voiceMask[pos] = true
                        }
                    }
                }
            }

            if (s.type == SlideType.Q) {
                if (pop != null) {
                    tm.opts.forEachIndexed { i, _ ->
                        addInto(mix, pop, ((cursorSec + tm.optStart + i * tm.optStep) * sr).toInt())
                    }
                }
                if (tm.cd > 0 && tickNormal != null && tickUrgent != null) {
                    for (k in 0 until tm.cd) {
                        val urgent = k >= tm.cd - 2
                        addInto(mix, if (urgent) tickUrgent else tickNormal, ((cursorSec + tm.timerStart + k) * sr).toInt())
                    }
                }
            }
            cursorSec += s.duration
        }

        // Mix looping BGM with smooth auto-ducking
        if (bgmPcm != null && bgmPcm.isNotEmpty() && voiceMask != null) {
            var currentGain = settings.bgmVol
            val duckVol = settings.bgmVol * 0.45f
            val smooth = 1f - exp(-1f / (0.12f * sr))
            for (i in 0 until totalSamples) {
                val target = if (voiceMask[i]) duckVol else settings.bgmVol
                currentGain += (target - currentGain) * smooth
                mix[i] += bgmPcm[i % bgmPcm.size] * currentGain
            }
        }

        // Transparent peak limiter (zero coloration unless peak exceeds 0.94)
        var peak = 0f
        for (v in mix) {
            val a = abs(v)
            if (a > peak) peak = a
        }
        if (peak > 0.94f) {
            val scale = 0.94f / peak
            for (i in mix.indices) {
                mix[i] *= scale
            }
        }
        return mix
    }

    private fun addInto(dest: FloatArray, src: FloatArray, offset: Int) {
        for (i in src.indices) {
            val pos = offset + i
            if (pos in dest.indices) {
                dest[pos] += src[i]
            }
        }
    }

    fun floatToPcm16(samples: FloatArray): ShortArray =
        ShortArray(samples.size) { i ->
            val v = samples[i].coerceIn(-1f, 1f)
            (v * 32767f).roundToInt().toShort()
        }

    fun floatMonoToStereoPcm16(samples: FloatArray): ShortArray {
        val stereo = ShortArray(samples.size * 2)
        for (i in samples.indices) {
            val s = (samples[i].coerceIn(-1f, 1f) * 32767f).roundToInt().toShort()
            stereo[i * 2] = s
            stereo[i * 2 + 1] = s
        }
        return stereo
    }

    fun encodeWav16Bit(samples: FloatArray, sr: Int = SAMPLE_RATE): ByteArray {
        val dataSize = samples.size * 2
        val buf = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("RIFF".toByteArray(Charsets.US_ASCII))
        buf.putInt(36 + dataSize)
        buf.put("WAVE".toByteArray(Charsets.US_ASCII))
        buf.put("fmt ".toByteArray(Charsets.US_ASCII))
        buf.putInt(16)
        buf.putShort(1)
        buf.putShort(1)
        buf.putInt(sr)
        buf.putInt(sr * 2)
        buf.putShort(2)
        buf.putShort(16)
        buf.put("data".toByteArray(Charsets.US_ASCII))
        buf.putInt(dataSize)
        for (s in samples) {
            val c = s.coerceIn(-1f, 1f)
            buf.putShort((c * 32767f).roundToInt().toShort())
        }
        return buf.array()
    }

    fun writeWavHeader(raf: RandomAccessFile, dataByteLength: Long, sr: Int = SAMPLE_RATE) {
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray(Charsets.US_ASCII))
        header.putInt((36L + dataByteLength).toInt())
        header.put("WAVE".toByteArray(Charsets.US_ASCII))
        header.put("fmt ".toByteArray(Charsets.US_ASCII))
        header.putInt(16)
        header.putShort(1)
        header.putShort(1)
        header.putInt(sr)
        header.putInt(sr * 2)
        header.putShort(2)
        header.putShort(16)
        header.put("data".toByteArray(Charsets.US_ASCII))
        header.putInt(dataByteLength.toInt())
        raf.seek(0)
        raf.write(header.array())
    }

    fun decodeWav16Bit(file: File, targetSr: Int = SAMPLE_RATE): FloatArray {
        val bytes = file.readBytes()
        if (bytes.size <= 44) return FloatArray(0)
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val srcSr = bb.getInt(24).coerceIn(8000, 96000)
        val channels = bb.getShort(22).toInt().coerceIn(1, 2)
        val dataOffset = findWavDataOffset(bytes)
        val sampleCount = (bytes.size - dataOffset) / (2 * channels)
        if (sampleCount <= 0) return FloatArray(0)
        val mono = FloatArray(sampleCount)
        var pos = dataOffset
        for (i in 0 until sampleCount) {
            var sum = 0f
            for (ch in 0 until channels) {
                if (pos + 1 < bytes.size) {
                    sum += bb.getShort(pos) / 32768f
                }
                pos += 2
            }
            mono[i] = sum / channels
        }
        return if (srcSr == targetSr) mono else resampleLinear(mono, srcSr, targetSr)
    }

    fun resampleTo16kHzWavBytes(wavFile: File): ByteArray {
        val pcm16k = decodeWav16Bit(wavFile, 16000)
        return encodeWav16Bit(pcm16k, 16000)
    }

    fun resampleLinear(input: FloatArray, srcSr: Int, dstSr: Int): FloatArray {
        if (input.isEmpty() || srcSr == dstSr) return input
        val ratio = srcSr.toDouble() / dstSr.toDouble()
        val outLen = max(1, (input.size / ratio).roundToInt())
        return FloatArray(outLen) { i ->
            val srcPos = i * ratio
            val i0 = srcPos.toInt().coerceIn(0, input.lastIndex)
            val i1 = min(i0 + 1, input.lastIndex)
            val frac = (srcPos - i0).toFloat()
            input[i0] * (1f - frac) + input[i1] * frac
        }
    }

    fun decodeAnyAudioToMonoPcm(file: File, targetSr: Int = SAMPLE_RATE): FloatArray {
        val extractor = MediaExtractor()
        extractor.setDataSource(file.absolutePath)
        var trackIndex = -1
        var format: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
            val f = extractor.getTrackFormat(i)
            val mime = f.getString(MediaFormat.KEY_MIME) ?: ""
            if (mime.startsWith("audio/")) {
                trackIndex = i
                format = f
                break
            }
        }
        if (trackIndex < 0 || format == null) {
            extractor.release()
            return decodeWav16Bit(file, targetSr)
        }

        extractor.selectTrack(trackIndex)
        val mime = format.getString(MediaFormat.KEY_MIME)!!
        val srcSr = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)

        val codec = MediaCodec.createDecoderByType(mime)
        codec.configure(format, null, null, 0)
        codec.start()

        val pcmBytes = ByteArrayOutputStream()
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        var outputDone = false

        try {
            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)!!
                        val sampleSize = extractor.readSampleData(inBuf, 0)
                        if (sampleSize < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, 10_000)
                if (outIdx >= 0) {
                    if (info.size > 0) {
                        val outBuf = codec.getOutputBuffer(outIdx)!!
                        outBuf.position(info.offset)
                        val chunk = ByteArray(info.size)
                        outBuf.get(chunk)
                        pcmBytes.write(chunk)
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputDone = true
                    }
                }
            }
        } finally {
            runCatching { codec.stop() }
            runCatching { codec.release() }
            runCatching { extractor.release() }
        }

        val raw = pcmBytes.toByteArray()
        val bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        val frames = raw.size / (2 * channels)
        val mono = FloatArray(frames)
        var pos = 0
        for (i in 0 until frames) {
            var acc = 0f
            for (c in 0 until channels) {
                acc += bb.getShort(pos) / 32768f
                pos += 2
            }
            mono[i] = acc / channels
        }
        return if (srcSr == targetSr) mono else resampleLinear(mono, srcSr, targetSr)
    }

    private fun findWavDataOffset(bytes: ByteArray): Int {
        var i = 12
        while (i + 8 < bytes.size) {
            if (bytes[i] == 'd'.code.toByte() &&
                bytes[i + 1] == 'a'.code.toByte() &&
                bytes[i + 2] == 't'.code.toByte() &&
                bytes[i + 3] == 'a'.code.toByte()
            ) {
                return i + 8
            }
            val chunkSize = ByteBuffer.wrap(bytes, i + 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
            i += 8 + max(0, chunkSize)
        }
        return 44
    }
}
