package com.example.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.media.PlaybackParams
import com.example.data.AcousticCheck
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class RecordingResult(
    val file: File,
    val durationSec: Float,
    val acousticChecks: List<AcousticCheck>
)

class VoiceRecorderAndPlayer(private val context: Context) {

    private var recordJob: Job? = null
    private val isRecordingFlag = AtomicBoolean(false)
    private var currentOutputFile: File? = null
    private var recordedSamplesCount: Long = 0

    private var voicePlayer: MediaPlayer? = null
    private var bgmPlayer: MediaPlayer? = null
    private var tempPolishedVoiceFile: File? = null

    @SuppressLint("MissingPermission")
    fun startRecording(
        scope: CoroutineScope,
        outputFile: File,
        onLevel: (Float) -> Unit,
        onElapsed: (Float) -> Unit,
        onFinished: (RecordingResult?) -> Unit
    ) {
        if (isRecordingFlag.getAndSet(true)) return
        currentOutputFile = outputFile
        recordedSamplesCount = 0

        val sr = AudioDspAndSfx.SAMPLE_RATE
        val minBuf = AudioRecord.getMinBufferSize(
            sr,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        recordJob = scope.launch(Dispatchers.IO) {
            var recorder: AudioRecord? = null
            var raf: RandomAccessFile? = null
            val startMs = System.currentTimeMillis()
            try {
                outputFile.parentFile?.mkdirs()
                raf = RandomAccessFile(outputFile, "rw")
                raf.setLength(0)
                AudioDspAndSfx.writeWavHeader(raf, 0L, sr)

                recorder = AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    sr,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf * 2
                )
                if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                    throw IllegalStateException("AudioRecord failed to initialize")
                }
                recorder.startRecording()

                val shortBuf = ShortArray(minBuf / 2)
                val byteBuf = ByteArray(shortBuf.size * 2)
                var totalBytes = 0L

                while (isActive && isRecordingFlag.get()) {
                    val read = recorder.read(shortBuf, 0, shortBuf.size)
                    if (read > 0) {
                        var peak = 0
                        val bb = ByteBuffer.wrap(byteBuf).order(ByteOrder.LITTLE_ENDIAN)
                        for (i in 0 until read) {
                            val s = shortBuf[i]
                            val a = abs(s.toInt())
                            if (a > peak) peak = a
                            bb.putShort(s)
                        }
                        raf.write(byteBuf, 0, read * 2)
                        totalBytes += read * 2L
                        recordedSamplesCount += read

                        val normLevel = min(1f, (peak / 32768f) * 1.5f)
                        val elapsed = (System.currentTimeMillis() - startMs) / 1000f
                        withContext(Dispatchers.Main) {
                            onLevel(normLevel)
                            onElapsed(elapsed)
                        }
                        if (elapsed >= 90f) {
                            isRecordingFlag.set(false)
                            break
                        }
                    }
                }
                AudioDspAndSfx.writeWavHeader(raf, totalBytes, sr)
                raf.close()
                raf = null

                val samples = AudioDspAndSfx.decodeWav16Bit(outputFile, sr)
                val durSec = max(0.1f, samples.size.toFloat() / sr)
                val checks = AudioDspAndSfx.computeAcousticChecks(samples, sr)
                withContext(Dispatchers.Main) {
                    onLevel(0f)
                    onFinished(RecordingResult(outputFile, durSec, checks))
                }
            } catch (_: Exception) {
                runCatching { raf?.close() }
                withContext(Dispatchers.Main) {
                    onLevel(0f)
                    onFinished(null)
                }
            } finally {
                isRecordingFlag.set(false)
                runCatching { recorder?.stop() }
                runCatching { recorder?.release() }
                runCatching { raf?.close() }
            }
        }
    }

    fun stopRecording() {
        isRecordingFlag.set(false)
    }

    fun playVoicePitchSafe(
        scope: CoroutineScope,
        voiceFile: File,
        speed: Float,
        polish: Boolean,
        bgmBaseVol: Float,
        onEnded: () -> Unit = {}
    ) {
        stopVoice()
        if (!voiceFile.exists()) return
        scope.launch(Dispatchers.IO) {
            val fileToPlay = if (polish) {
                val raw = AudioDspAndSfx.decodeWav16Bit(voiceFile, AudioDspAndSfx.SAMPLE_RATE)
                val polished = AudioDspAndSfx.applyVoicePolish(raw, AudioDspAndSfx.SAMPLE_RATE)
                val tmp = File(context.cacheDir, "polished_preview.wav")
                tmp.writeBytes(AudioDspAndSfx.encodeWav16Bit(polished, AudioDspAndSfx.SAMPLE_RATE))
                tempPolishedVoiceFile = tmp
                tmp
            } else {
                voiceFile
            }

            withContext(Dispatchers.Main) {
                try {
                    setBgmDucked(true, bgmBaseVol)
                    val mp = MediaPlayer()
                    mp.setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    mp.setDataSource(fileToPlay.absolutePath)
                    mp.prepare()
                    runCatching {
                        mp.playbackParams = PlaybackParams()
                            .setSpeed(speed.coerceIn(1.0f, 1.15f))
                            .setPitch(1.0f) // True native pitch-safe playback!
                    }
                    mp.setOnCompletionListener {
                        setBgmDucked(false, bgmBaseVol)
                        onEnded()
                    }
                    voicePlayer = mp
                    mp.start()
                } catch (_: Exception) {
                    setBgmDucked(false, bgmBaseVol)
                    onEnded()
                }
            }
        }
    }

    fun stopVoice(bgmBaseVol: Float = 0.12f) {
        runCatching {
            voicePlayer?.stop()
            voicePlayer?.release()
        }
        voicePlayer = null
        setBgmDucked(false, bgmBaseVol)
    }

    fun startBgm(bgmFile: File?, volume: Float) {
        stopBgm()
        if (bgmFile == null || !bgmFile.exists()) return
        runCatching {
            val mp = MediaPlayer()
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            mp.setDataSource(bgmFile.absolutePath)
            mp.isLooping = true
            mp.setVolume(volume, volume)
            mp.prepare()
            mp.start()
            bgmPlayer = mp
        }
    }

    fun setBgmDucked(ducked: Boolean, baseVolume: Float) {
        val v = if (ducked) baseVolume * 0.45f else baseVolume
        runCatching { bgmPlayer?.setVolume(v, v) }
    }

    fun stopBgm() {
        runCatching {
            bgmPlayer?.stop()
            bgmPlayer?.release()
        }
        bgmPlayer = null
    }

    fun playSfxAsync(scope: CoroutineScope, samples: FloatArray) {
        if (samples.isEmpty()) return
        scope.launch(Dispatchers.IO) {
            val pcm = AudioDspAndSfx.floatToPcm16(samples)
            val byteSize = pcm.size * 2
            var track: AudioTrack? = null
            try {
                track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(AudioDspAndSfx.SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(byteSize)
                    .build()
                track.write(pcm, 0, pcm.size)
                track.play()
                val waitMs = ((samples.size.toFloat() / AudioDspAndSfx.SAMPLE_RATE) * 1000f).toLong() + 120L
                kotlinx.coroutines.delay(waitMs)
            } catch (_: Exception) {
                // Ignore transient audio focus errors during preview
            } finally {
                runCatching { track?.stop() }
                runCatching { track?.release() }
            }
        }
    }

    fun releaseAll() {
        stopRecording()
        stopVoice()
        stopBgm()
        runCatching { tempPolishedVoiceFile?.delete() }
    }
}
