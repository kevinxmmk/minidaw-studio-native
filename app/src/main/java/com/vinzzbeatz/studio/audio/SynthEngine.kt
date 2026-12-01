package com.vinzzbeatz.studio.audio

import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.vinzzbeatz.studio.model.Project
import com.vinzzbeatz.studio.model.WaveType
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.sin

class SynthEngine {

    var onPlayhead: ((Float) -> Unit)? = null
    var metronomeEnabled: Boolean = false

    @Volatile
    private var playing: Boolean = false

    @Volatile
    private var currentBeatValue: Float = 0f

    val isPlaying: Boolean
        get() = playing

    val currentBeat: Float
        get() = currentBeatValue

    private var playThread: Thread? = null
    private var audioTrack: AudioTrack? = null
    private val audioLock = Any()

    fun start(project: Project, startBeat: Float = 0f) {
        stop()
        try {
            val sampleRate = SAMPLE_RATE
            val bpm = if (project.bpm > 0f) project.bpm.toDouble() else 128.0
            val secondsPerBeat = 60.0 / bpm
            val events = collectEvents(project, sampleRate, secondsPerBeat)
            val startSample = (startBeat.toDouble() * secondsPerBeat * sampleRate)
                .toLong().coerceAtLeast(0L)
            val totalBeats = project.lengthBeats() + 1f
            val totalSamples = (totalBeats.toDouble() * secondsPerBeat * sampleRate).toLong()
            if (totalSamples <= startSample) return

            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            val bufferBytes = maxOf(minBuf, BLOCK_FRAMES * 2)
            val track = AudioTrack(
                AudioManager.STREAM_MUSIC,
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferBytes,
                AudioTrack.MODE_STREAM
            )
            if (track.state != AudioTrack.STATE_INITIALIZED) {
                try {
                    track.release()
                } catch (e: Exception) {
                    // Abaikan: track memang gagal dibuat.
                }
                return
            }
            synchronized(audioLock) {
                audioTrack = track
            }
            playing = true
            currentBeatValue = startBeat
            val renderer = Renderer(events, sampleRate, secondsPerBeat, startSample, metronomeEnabled)
            val thread = Thread({
                try {
                    try {
                        track.play()
                    } catch (e: Exception) {
                        return@Thread
                    }
                    val handler = Handler(Looper.getMainLooper())
                    var lastCallbackMs = 0L
                    while (playing) {
                        val remaining = totalSamples - renderer.samplePos
                        if (remaining <= 0L) break
                        val frames = minOf(BLOCK_FRAMES.toLong(), remaining).toInt()
                        val pcm = renderer.renderBlock(frames)
                        try {
                            track.write(pcm, 0, pcm.size)
                        } catch (e: Exception) {
                            break
                        }
                        currentBeatValue =
                            (renderer.samplePos.toDouble() / sampleRate / secondsPerBeat).toFloat()
                        val now = SystemClock.uptimeMillis()
                        if (now - lastCallbackMs >= 33L) {
                            lastCallbackMs = now
                            val beat = currentBeatValue
                            try {
                                handler.post { onPlayhead?.invoke(beat) }
                            } catch (e: Exception) {
                                // Handler tidak tersedia: lewati callback.
                            }
                        }
                    }
                } catch (e: Exception) {
                    // Render gagal: hentikan playback dengan aman.
                } finally {
                    playing = false
                    releaseAudioTrack()
                }
            }, "SynthEngine-Play")
            playThread = thread
            thread.start()
        } catch (e: Exception) {
            playing = false
            releaseAudioTrack()
        }
    }

    fun stop() {
        if (!playing && playThread == null && audioTrack == null) return
        playing = false
        val thread = playThread
        playThread = null
        if (thread != null && Thread.currentThread() != thread) {
            try {
                thread.join(1000L)
            } catch (e: InterruptedException) {
                // Lanjut: thread akan berhenti sendiri.
            }
        }
        releaseAudioTrack()
    }

    fun previewNote(midi: Int, wave: WaveType, velocity: Int = 100) {
        Thread({
            try {
                val sampleRate = SAMPLE_RATE
                val durationSec = 0.3
                val totalSamples = (durationSec * sampleRate).toInt()
                val freq = NoteFreq.midiToFreq(midi)
                val gain = (velocity.coerceIn(0, 127) / 127.0) * 0.8
                val pcm = ShortArray(totalSamples)
                var phase = 0.0
                val phaseInc = freq / sampleRate
                for (i in 0 until totalSamples) {
                    val t = i.toDouble() / sampleRate
                    val env = adsrEnvelope(t, durationSec, ATTACK, DECAY, SUSTAIN, RELEASE)
                    val osc = waveSample(wave, phase)
                    phase += phaseInc
                    if (phase >= 1.0) phase -= 1.0
                    val sample = (osc * env * gain * Short.MAX_VALUE.toDouble())
                        .toInt().coerceIn(-32768, 32767)
                    pcm[i] = sample.toShort()
                }
                val minBuf = AudioTrack.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                )
                val track = AudioTrack(
                    AudioManager.STREAM_MUSIC,
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    maxOf(minBuf, totalSamples * 2),
                    AudioTrack.MODE_STATIC
                )
                try {
                    if (track.state == AudioTrack.STATE_INITIALIZED) {
                        track.write(pcm, 0, pcm.size)
                        track.play()
                        // Tunggu sampai bunyi selesai diputar.
                        Thread.sleep(350L)
                        try {
                            track.stop()
                        } catch (e: Exception) {
                            // Sudah berhenti: abaikan.
                        }
                    }
                } finally {
                    try {
                        track.release()
                    } catch (e: Exception) {
                        // Abaikan.
                    }
                }
            } catch (e: Exception) {
                // Preview gagal (mis. tidak ada output audio): diam saja.
            }
        }, "SynthEngine-Preview").start()
    }

    fun renderToPcm(project: Project, sampleRate: Int = 44100): ShortArray {
        val safeRate = if (sampleRate > 0) sampleRate else 44100
        val bpm = if (project.bpm > 0f) project.bpm.toDouble() else 128.0
        val secondsPerBeat = 60.0 / bpm
        val events = collectEvents(project, safeRate, secondsPerBeat)
        val totalSeconds = project.lengthBeats().toDouble() * secondsPerBeat + 1.0
        val totalSamples = (totalSeconds * safeRate).toInt().coerceAtLeast(0)
        val result = ShortArray(totalSamples)
        val renderer = Renderer(events, safeRate, secondsPerBeat, 0L, false)
        var written = 0
        while (written < totalSamples) {
            val frames = minOf(BLOCK_FRAMES, totalSamples - written)
            val block = renderer.renderBlock(frames)
            block.copyInto(result, written)
            written += frames
        }
        return result
    }

    fun release() {
        stop()
    }

    private fun releaseAudioTrack() {
        synchronized(audioLock) {
            val track = audioTrack
            audioTrack = null
            if (track != null) {
                try {
                    track.stop()
                } catch (e: Exception) {
                    // Belum play / sudah release: abaikan.
                }
                try {
                    track.release()
                } catch (e: Exception) {
                    // Abaikan.
                }
            }
        }
    }

    private fun collectEvents(
        project: Project,
        sampleRate: Int,
        secondsPerBeat: Double
    ): List<NoteEvent> {
        val events = mutableListOf<NoteEvent>()
        for (track in project.tracks) {
            if (track.muted) continue
            for (clip in track.clips) {
                for (note in clip.notes) {
                    val startBeatAbs = clip.startBeat + note.startBeat
                    if (startBeatAbs < 0f) continue
                    val startSample = (startBeatAbs.toDouble() * secondsPerBeat * sampleRate).toLong()
                    val durationSamples =
                        (note.lengthBeats.toDouble() * secondsPerBeat * sampleRate)
                            .toLong().coerceAtLeast(1L)
                    val gain = (note.velocity.coerceIn(0, 127) / 127.0) * track.volume.toDouble()
                    events.add(
                        NoteEvent(
                            startSample = startSample,
                            durationSamples = durationSamples,
                            freq = NoteFreq.midiToFreq(note.midi),
                            wave = track.wave,
                            gain = gain
                        )
                    )
                }
            }
        }
        events.sortBy { it.startSample }
        return events
    }

    private class NoteEvent(
        val startSample: Long,
        val durationSamples: Long,
        val freq: Double,
        val wave: WaveType,
        val gain: Double
    )

    private class Voice(val event: NoteEvent, var phase: Double) {
        var finished: Boolean = false

        fun sampleAt(pos: Long, sampleRate: Int): Double {
            val t = (pos - event.startSample).toDouble() / sampleRate
            val noteDur = event.durationSamples.toDouble() / sampleRate
            val env = adsrEnvelope(t, noteDur, ATTACK, DECAY, SUSTAIN, RELEASE)
            if (env <= 0.0) {
                finished = true
                return 0.0
            }
            val osc = waveSample(event.wave, phase)
            phase += event.freq / sampleRate
            if (phase >= 1.0) phase -= 1.0
            return osc * env * event.gain
        }
    }

    private class Renderer(
        events: List<NoteEvent>,
        private val sampleRate: Int,
        private val secondsPerBeat: Double,
        startSample: Long,
        private val metronome: Boolean
    ) {
        private val sortedEvents: List<NoteEvent> = events
        private var eventIndex: Int = 0
        private val voices = mutableListOf<Voice>()
        private val releaseSamples: Long = (RELEASE * sampleRate).toLong()
        private val clickSamples: Long = (CLICK_DURATION * sampleRate).toLong()

        var samplePos: Long = startSample
            private set

        private var nextClickBeat: Long
        private var clickStartSample: Long
        private var clickFreq: Double

        init {
            // Lewati event yang sudah habis (termasuk ekor release) sebelum titik mulai.
            while (eventIndex < sortedEvents.size &&
                sortedEvents[eventIndex].startSample +
                sortedEvents[eventIndex].durationSamples + releaseSamples <= startSample
            ) {
                eventIndex++
            }
            val startBeat = startSample.toDouble() / sampleRate / secondsPerBeat
            nextClickBeat = ceil(startBeat).toLong()
            clickStartSample = (nextClickBeat.toDouble() * secondsPerBeat * sampleRate).toLong()
            clickFreq = if (nextClickBeat % 4L == 0L) CLICK_ACCENT_FREQ else CLICK_FREQ
        }

        fun renderBlock(frames: Int): ShortArray {
            val out = ShortArray(frames)
            for (i in 0 until frames) {
                val pos = samplePos + i
                while (eventIndex < sortedEvents.size && sortedEvents[eventIndex].startSample <= pos) {
                    val event = sortedEvents[eventIndex]
                    if (event.startSample + event.durationSamples + releaseSamples > pos) {
                        val initialPhase =
                            ((pos - event.startSample).toDouble() * event.freq / sampleRate) % 1.0
                        voices.add(Voice(event, initialPhase))
                    }
                    eventIndex++
                }
                var mix = 0.0
                if (metronome) {
                    if (pos >= clickStartSample + clickSamples) {
                        nextClickBeat++
                        clickStartSample =
                            (nextClickBeat.toDouble() * secondsPerBeat * sampleRate).toLong()
                        clickFreq = if (nextClickBeat % 4L == 0L) CLICK_ACCENT_FREQ else CLICK_FREQ
                    }
                    if (pos >= clickStartSample && pos < clickStartSample + clickSamples) {
                        val clickT = (pos - clickStartSample).toDouble() / sampleRate
                        val decay = 1.0 - clickT / CLICK_DURATION
                        mix += 0.5 * sin(2.0 * PI * clickFreq * clickT) * decay
                    }
                }
                val iterator = voices.iterator()
                while (iterator.hasNext()) {
                    val voice = iterator.next()
                    mix += voice.sampleAt(pos, sampleRate)
                    if (voice.finished) iterator.remove()
                }
                val clamped = mix.coerceIn(-1.0, 1.0)
                out[i] = (clamped * Short.MAX_VALUE.toDouble()).toInt()
                    .coerceIn(-32768, 32767).toShort()
            }
            samplePos += frames
            return out
        }
    }

    companion object {
        const val SAMPLE_RATE: Int = 44100
        const val BLOCK_FRAMES: Int = 4096
        const val ATTACK: Double = 0.01
        const val DECAY: Double = 0.15
        const val SUSTAIN: Double = 0.7
        const val RELEASE: Double = 0.2
        const val CLICK_DURATION: Double = 0.05
        const val CLICK_FREQ: Double = 700.0
        const val CLICK_ACCENT_FREQ: Double = 1000.0

        fun waveSample(wave: WaveType, phase: Double): Double {
            return when (wave) {
                WaveType.SINE -> sin(2.0 * PI * phase)
                WaveType.SAW -> 2.0 * (phase - floor(phase)) - 1.0
                WaveType.SQUARE -> if (sin(2.0 * PI * phase) >= 0.0) 1.0 else -1.0
            }
        }

        fun adsrEnvelope(
            t: Double,
            noteDur: Double,
            attack: Double,
            decay: Double,
            sustain: Double,
            release: Double
        ): Double {
            return when {
                t < 0.0 -> 0.0
                t < attack -> t / attack
                t < attack + decay -> 1.0 - (1.0 - sustain) * (t - attack) / decay
                t < noteDur -> sustain
                t < noteDur + release -> sustain * (1.0 - (t - noteDur) / release)
                else -> 0.0
            }
        }
    }
}
