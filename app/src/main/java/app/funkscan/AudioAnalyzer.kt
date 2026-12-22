package app.funkscan

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder

/** Liest das Mikrofon und liefert Analyseframes. Es wird nichts gespeichert oder weitergegeben. */
class AudioAnalyzer(
    private val onFrame: (AudioMath.Frame) -> Unit,
    private val onError: (String) -> Unit,
    /** Optional: Rohblock für das Stimmgerät (wird nur ausgewertet, nie gespeichert). */
    private val onSamples: ((ShortArray, Int, Int) -> Unit)? = null
) {
    @Volatile private var running = false
    val sampleRate = 44100
    private val block = 2048

    fun start() {
        if (running) return
        running = true
        Thread { loop() }.apply { isDaemon = true; start() }
    }

    fun stop() { running = false }

    @SuppressLint("MissingPermission") // RECORD_AUDIO wird vor dem Start (SensorTab) geprüft; Konstruktor zusätzlich in try/catch
    private fun loop() {
        val minBuf = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minBuf <= 0) { onError("Mikrofon liefert keine Aufnahmeparameter."); running = false; return }
        var rec: AudioRecord? = null
        for (src in intArrayOf(MediaRecorder.AudioSource.VOICE_RECOGNITION, MediaRecorder.AudioSource.MIC)) {
            try {
                val r = AudioRecord(src, sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuf, block * 8))
                if (r.state == AudioRecord.STATE_INITIALIZED) { rec = r; break } else r.release()
            } catch (_: Exception) {
            }
        }
        if (rec == null) { onError("Mikrofon konnte nicht geöffnet werden (vielleicht benutzt es eine andere App)."); running = false; return }
        try {
            rec.startRecording()
            val buf = ShortArray(block)
            while (running) {
                var read = 0
                while (read < block && running) {
                    val r = rec.read(buf, read, block - read)
                    if (r <= 0) { running = false; break }
                    read += r
                }
                if (read == block) {
                    onSamples?.invoke(buf, block, sampleRate)
                    onFrame(AudioMath.analyze(buf, block, sampleRate))
                }
            }
        } catch (e: Exception) {
            onError("Mikrofon-Fehler: ${e.message}")
        } finally {
            try { rec.stop() } catch (_: Exception) {}
            rec.release()
        }
    }
}
