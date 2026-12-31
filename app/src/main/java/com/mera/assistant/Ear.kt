package com.mera.assistant

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AudioEffect
import android.media.audiofx.NoiseSuppressor
import org.vosk.Recognizer

/**
 * Wake word ke liye kaan. Gaana chal raha ho to phone ka echo-canceller lagata hai,
 * jo speaker ki awaaz ko mic se ghatata hai, taaki "Hey Piu" suna ja sake.
 */
@SuppressLint("MissingPermission")
class Ear(private val rec: Recognizer, private val am: AudioManager, private val heard: (String) -> Unit, private val failed: () -> Unit) {
    @Volatile private var run = true
    private var mic: AudioRecord? = null
    private var fx = ArrayList<AudioEffect>()
    private var music = false
    private var thread: Thread? = null

    private fun open(): Boolean {
        shut()
        music = am.isMusicActive
        val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val src = if (music) MediaRecorder.AudioSource.VOICE_COMMUNICATION else MediaRecorder.AudioSource.VOICE_RECOGNITION
        val m = AudioRecord(src, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, RATE))
        mic = m
        if (m.state != AudioRecord.STATE_INITIALIZED) return false
        if (music) try {
            if (AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(m.audioSessionId)?.let { it.enabled = true; fx.add(it) }
            if (NoiseSuppressor.isAvailable()) NoiseSuppressor.create(m.audioSessionId)?.let { it.enabled = true; fx.add(it) }
        } catch (e: Exception) { }
        m.startRecording()
        return m.recordingState == AudioRecord.RECORDSTATE_RECORDING
    }

    private fun shut() {
        fx.forEach { try { it.release() } catch (e: Exception) { } }; fx.clear()
        mic?.let { try { it.stop() } catch (e: Exception) { }; it.release() }; mic = null
    }

    fun start(): Boolean {
        if (!try { open() } catch (e: Exception) { false }) { shut(); return false }
        thread = Thread {
            val buf = ShortArray(RATE / 10); var n = 0; var last = ""
            try {
                while (run) {
                    val got = mic?.read(buf, 0, buf.size) ?: -1
                    if (got < 0) { if (run) failed(); break }
                    val s = if (rec.acceptWaveForm(buf, got)) rec.result else rec.partialResult
                    if (s != last) { last = s; if (run) heard(s) }
                    // Gaana shuru ya band hua ho to mic ka tareeka badlo
                    if (++n % 15 == 0 && run && am.isMusicActive != music && !open()) { if (run) failed(); break }
                }
            } catch (e: Exception) { if (run) failed() }
            shut()
        }.also { it.start() }
        return true
    }

    /** Thread poori tarah rukne ke baad hi lautta hai, taaki recognizer band karna surakshit ho */
    fun stop() { run = false; thread?.join(); thread = null }

    private companion object { const val RATE = 16000 }
}
