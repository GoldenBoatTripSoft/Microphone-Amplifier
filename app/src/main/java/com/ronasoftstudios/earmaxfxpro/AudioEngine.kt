package com.ronasoftstudios.earmaxfxpro

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.Equalizer
import android.media.audiofx.NoiseSuppressor
import android.media.audiofx.Visualizer
import com.ronasoftstudios.earmaxfxpro.util.Logger
import java.io.File
import java.io.RandomAccessFile
import kotlin.concurrent.thread
import kotlin.math.abs

/**
 * Mic → effects → speaker loop, plus optional silent recording to a file.
 *
 * Mirrors the sample's observable behaviour:
 *  - LISTEN opens an [AudioRecord] and pumps it into an [AudioTrack]; an [Equalizer] and a
 *    [NoiseSuppressor] are bound to that session. This is why the sample's preset list is only "OFF"
 *    and its band columns are hidden until LISTEN starts — the effect does not exist before then.
 *  - RECORD can capture the microphone without creating an [AudioTrack], so it stays silent.
 *  - Boost / balance are applied per-sample on the PCM before it reaches the track.
 *
 * Recording is written as 16-bit PCM WAV. The sample names its files `REC<millis><ddMMyyyy>.mp3`;
 * we keep the same visible name shape so the list renders identically.
 */
object AudioEngine {

    private const val SAMPLE_RATE = 44_100
    private val CHANNEL_IN = AudioFormat.CHANNEL_IN_MONO
    private val CHANNEL_OUT = AudioFormat.CHANNEL_OUT_STEREO
    private val ENCODING = AudioFormat.ENCODING_PCM_16BIT

    @Volatile private var running = false
    private var worker: Thread? = null
    /** Serializes writing to and releasing the optional live-playback track. */
    private val outputLock = Any()

    private var record: AudioRecord? = null
    private var track: AudioTrack? = null

    var equalizer: Equalizer? = null
        private set
    private var noiseSuppressor: NoiseSuppressor? = null
    private var visualizer: Visualizer? = null

    /** 0..100, mapped onto a linear gain multiplier. */
    @Volatile var boostPercent: Int = 0

    /** 0 = left, 1 = centre, 2 = right — the sample's balance bar has max=2. */
    @Volatile var balance: Int = 1

    @Volatile var noiseCancelEnabled: Boolean = true
    @Volatile var equalizerEnabled: Boolean = true

    // ---------------------------------------------------------- equalizer state across sessions
    // The Equalizer is bound to the AudioTrack session, so STOP releases it and LISTEN builds a
    // brand new one sitting at the platform default. Everything the user chose therefore has to be
    // held HERE and re-applied in [attachEffects] — `equalizerEnabled` above already worked that
    // way; the preset and the band drags did not, so every LISTEN silently snapped the strip back
    // to NORMAL/flat. In-memory only, by design: this survives STOP/LISTEN within one app run, not
    // a restart (Prefs deliberately has no preset key).

    /** No preset chosen yet — fall back to whatever the fresh effect reports. */
    const val PRESET_NONE = -1

    @Volatile private var presetIndex: Int = PRESET_NONE
    @Volatile private var bandLevels: ShortArray? = null

    /** Preset ordinal to restore on the next session, or [PRESET_NONE]. */
    val eqPreset: Int get() = presetIndex

    /**
     * Record the preset the user picked. Call this for **every** pick, including ones made while
     * stopped: the preset list outlives the session, so the spinner is selectable with no Equalizer
     * alive and that choice still has to be waiting for the next LISTEN.
     *
     * Remembered band levels are dropped because a preset redefines every band — keeping them would
     * let the previous session's bands overwrite the preset the moment it is re-applied.
     */
    fun rememberEqPreset(index: Int) {
        presetIndex = index
        bandLevels = null
    }

    /** Raw waveform capture for [VisualizerView], straight off the audiofx Visualizer. */
    var onWaveform: ((ByteArray) -> Unit)? = null

    /** Raised when the engine stops itself (e.g. the mic was taken by another app). */
    var onStoppedUnexpectedly: (() -> Unit)? = null

    /** True only while microphone audio is being played back to the user. */
    @Volatile private var listening = false
    val isListening: Boolean get() = listening

    // ------------------------------------------------------------------ recording state
    @Volatile private var recFile: RandomAccessFile? = null
    @Volatile private var recBytes = 0L
    var currentRecordingFile: File? = null
        private set
    val isRecording: Boolean get() = recFile != null

    /** Audio session the effects are attached to; -1 until listening starts. */
    var sessionId: Int = -1
        private set

    @SuppressLint("MissingPermission")
    fun start(context: Context, source: Int): Boolean {
        // A silent recording already owns the microphone. LISTEN then only needs to add an output
        // track; restarting capture here would interrupt the recording.
        if (running) {
            if (listening) return true
            val recSession = record?.audioSessionId ?: return false
            return startOutput(recSession)
        }
        val minIn = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL_IN, ENCODING)
        val minOut = AudioTrack.getMinBufferSize(SAMPLE_RATE, CHANNEL_OUT, ENCODING)
        if (minIn <= 0 || minOut <= 0) {
            Logger.e("AUDIO_START_FAIL", "minIn=$minIn minOut=$minOut")
            return false
        }
        val bufIn = minIn * 2

        val rec = try {
            AudioRecord(source, SAMPLE_RATE, CHANNEL_IN, ENCODING, bufIn)
        } catch (e: Exception) {
            Logger.e("AUDIO_RECORD_CREATE_FAIL", "source=$source", e)
            return false
        }
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            Logger.e("AUDIO_RECORD_UNINITIALIZED", "source=$source")
            rec.release()
            return false
        }

        val trk = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(ENCODING)
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(CHANNEL_OUT)
                    .build()
            )
            .setBufferSizeInBytes(minOut * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        record = rec
        track = trk
        sessionId = trk.audioSessionId

        attachOutputEffects(trk.audioSessionId)
        attachCaptureEffects(rec.audioSessionId)

        running = true
        listening = true
        rec.startRecording()
        trk.play()
        Logger.d("AUDIO_START", "source=$source session=$sessionId sampleRate=$SAMPLE_RATE")

        worker = thread(name = "mic-amp-loop", priority = Thread.MAX_PRIORITY) { loop(bufIn) }
        return true
    }

    /** Enable speaker/headset playback without touching an active microphone capture. */
    private fun startOutput(recSession: Int): Boolean {
        val minOut = AudioTrack.getMinBufferSize(SAMPLE_RATE, CHANNEL_OUT, ENCODING)
        if (minOut <= 0) {
            Logger.e("AUDIO_OUTPUT_START_FAIL", "minOut=$minOut")
            return false
        }
        val trk = try {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(ENCODING)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(CHANNEL_OUT)
                        .build()
                )
                .setBufferSizeInBytes(minOut * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        } catch (e: Exception) {
            Logger.e("AUDIO_OUTPUT_CREATE_FAIL", null, e)
            return false
        }
        if (trk.state != AudioTrack.STATE_INITIALIZED) {
            Logger.e("AUDIO_OUTPUT_UNINITIALIZED")
            trk.release()
            return false
        }

        synchronized(outputLock) {
            track = trk
            sessionId = trk.audioSessionId
            attachOutputEffects(trk.audioSessionId)
            trk.play()
            listening = true
        }
        Logger.d("AUDIO_OUTPUT_START", "session=$sessionId recSession=$recSession")
        return true
    }

    /** Stop only live playback; capture and any active recording continue. */
    fun stopListening() {
        if (!listening) return
        releaseOutput()
        Logger.d("AUDIO_OUTPUT_STOP", "recording=$isRecording")
    }

    /**
     * Start a microphone capture that writes only to the current recording file.  Unlike [start],
     * this deliberately creates no [AudioTrack], Equalizer, or Visualizer, so no microphone audio
     * is routed to the speaker or headset.
     */
    @SuppressLint("MissingPermission")
    fun startSilentRecording(source: Int, file: File): Boolean {
        if (running) return false

        val minIn = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL_IN, ENCODING)
        if (minIn <= 0) {
            Logger.e("SILENT_REC_START_FAIL", "minIn=$minIn")
            return false
        }
        val bufIn = minIn * 2
        val rec = try {
            AudioRecord(source, SAMPLE_RATE, CHANNEL_IN, ENCODING, bufIn)
        } catch (e: Exception) {
            Logger.e("SILENT_REC_CREATE_FAIL", "source=$source", e)
            return false
        }
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            Logger.e("SILENT_REC_UNINITIALIZED", "source=$source")
            rec.release()
            return false
        }
        if (!startRecording(file)) {
            rec.release()
            return false
        }

        record = rec
        track = null
        sessionId = -1
        attachCaptureEffects(rec.audioSessionId)
        running = true
        listening = false
        try {
            rec.startRecording()
        } catch (e: Exception) {
            Logger.e("SILENT_REC_CAPTURE_START_FAIL", "source=$source", e)
            running = false
            record = null
            rec.release()
            stopRecording()
            return false
        }
        Logger.d("SILENT_REC_CAPTURE_START", "source=$source sampleRate=$SAMPLE_RATE")
        worker = thread(name = "silent-rec-loop", priority = Thread.MAX_PRIORITY) { loop(bufIn) }
        return true
    }

    private fun attachOutputEffects(trackSession: Int) {
        // Equalizer rides the OUTPUT session (that is what the user hears).
        equalizer = try {
            Equalizer(0, trackSession).apply {
                enabled = equalizerEnabled
                restoreEqSettings(this)
            }
        } catch (e: Exception) {
            Logger.e("EQ_ATTACH_FAIL", "session=$trackSession", e); null
        }
        // The waveform strip rides the same OUTPUT session as the Equalizer, so it traces what the
        // user actually hears (boost/EQ included) — matching the sample.
        visualizer = try {
            Visualizer(trackSession).apply {
                captureSize = Visualizer.getCaptureSizeRange()[1]
                setDataCaptureListener(
                    object : Visualizer.OnDataCaptureListener {
                        override fun onWaveFormDataCapture(v: Visualizer?, wave: ByteArray?, rate: Int) {
                            wave?.let { onWaveform?.invoke(it) }
                        }

                        override fun onFftDataCapture(v: Visualizer?, fft: ByteArray?, rate: Int) = Unit
                    },
                    Visualizer.getMaxCaptureRate() / 2,
                    /* waveform = */ true,
                    /* fft = */ false
                )
                enabled = true
            }
        } catch (e: Exception) {
            Logger.e("VISUALIZER_ATTACH_FAIL", "session=$trackSession", e); null
        }
        Logger.d(
            "AUDIO_EFFECTS",
            "eq=${equalizer != null} bands=${equalizer?.numberOfBands} ns=${noiseSuppressor != null} " +
                "vis=${visualizer != null} captureSize=${visualizer?.captureSize}"
        )
    }

    /** Noise suppression belongs to the microphone session and works in either capture mode. */
    private fun attachCaptureEffects(recSession: Int) {
        // NoiseSuppressor rides the CAPTURE session.
        noiseSuppressor = try {
            if (NoiseSuppressor.isAvailable()) {
                NoiseSuppressor.create(recSession)?.apply { enabled = noiseCancelEnabled }
            } else {
                Logger.w("NS_UNAVAILABLE", "device has no NoiseSuppressor")
                null
            }
        } catch (e: Exception) {
            Logger.e("NS_ATTACH_FAIL", "session=$recSession", e); null
        }
    }

    /**
     * Put the user's equalizer choices back onto a freshly created [eq].
     *
     * A new Equalizer reports `currentPreset == PRESET_UNDEFINED` and flat bands, so without this the
     * strip resets on every LISTEN. Preset goes on first and band levels last: a band drag leaves the
     * effect deliberately off-preset, so the levels are the finer truth and must win.
     */
    private fun restoreEqSettings(eq: Equalizer) {
        val preset = presetIndex
        if (preset >= PRESET_NONE + 1) {
            runCatching {
                if (preset < eq.numberOfPresets) eq.usePreset(preset.toShort())
            }.onFailure { Logger.e("EQ_PRESET_RESTORE_FAIL", "preset=$preset", it) }
        }
        val levels = bandLevels ?: return
        runCatching {
            for (i in 0 until minOf(levels.size, eq.numberOfBands.toInt())) {
                eq.setBandLevel(i.toShort(), levels[i])
            }
        }.onFailure { Logger.e("EQ_BANDS_RESTORE_FAIL", "bands=${levels.size}", it) }
    }

    /**
     * Snapshot the live band levels just before the effect is released.
     *
     * Taking it here rather than at each call site means every way of changing a band — preset pick,
     * seekbar drag, profile load — is covered by one line, and none of them can forget to.
     */
    private fun rememberEqSettings() {
        val eq = equalizer ?: return
        runCatching {
            ShortArray(eq.numberOfBands.toInt()) { i -> eq.getBandLevel(i.toShort()) }
        }.onSuccess { bandLevels = it }
            .onFailure { Logger.e("EQ_BANDS_SNAPSHOT_FAIL", null, it) }
    }

    private fun loop(bufIn: Int) {
        val mono = ShortArray(bufIn / 2)
        val stereo = ShortArray(mono.size * 2)
        try {
            while (running) {
                val n = record?.read(mono, 0, mono.size) ?: break
                if (n <= 0) continue

                val gain = 1f + (boostPercent / 100f) * 4f     // up to 5x at 100%
                val (lMul, rMul) = when (balance) {
                    0 -> 1f to 0f
                    2 -> 0f to 1f
                    else -> 1f to 1f
                }

                for (i in 0 until n) {
                    val v = (mono[i] * gain).toInt().coerceIn(-32768, 32767)
                    stereo[i * 2] = (v * lMul).toInt().toShort()
                    stereo[i * 2 + 1] = (v * rMul).toInt().toShort()
                }
                // Output can be toggled while a recording is in progress. Holding this lock keeps
                // the worker from writing to an AudioTrack at the same instant the UI releases it.
                synchronized(outputLock) { track?.write(stereo, 0, n * 2) }
                writeRecording(mono, n)
                // The waveform strip is fed by the audiofx Visualizer on the output session, not
                // from this loop — see attachEffects().
            }
        } catch (e: Exception) {
            Logger.e("AUDIO_LOOP_FAIL", null, e)
            if (running) {
                running = false
                listening = false
                onStoppedUnexpectedly?.invoke()
            }
        }
    }

    fun stop() {
        if (!running && worker == null) return
        running = false
        listening = false
        worker?.join(500)
        worker = null
        stopRecording()
        runCatching { record?.stop() }
        runCatching { record?.release() }
        releaseOutput()
        runCatching { noiseSuppressor?.release() }
        noiseSuppressor = null
        record = null
        Logger.d("AUDIO_STOP")
    }

    /** Release resources belonging to the optional playback half of the audio pipeline. */
    private fun releaseOutput() = synchronized(outputLock) {
        val oldTrack = track
        track = null
        listening = false
        runCatching { visualizer?.enabled = false }
        runCatching { visualizer?.release() }
        rememberEqSettings()          // must run BEFORE the release below
        runCatching { equalizer?.release() }
        runCatching { oldTrack?.stop() }
        runCatching { oldTrack?.release() }
        equalizer = null
        visualizer = null
        sessionId = -1
    }

    // ------------------------------------------------------------------ recording

    fun startRecording(file: File): Boolean {
        if (recFile != null) return true
        return try {
            val raf = RandomAccessFile(file, "rw")
            raf.setLength(0)
            raf.write(ByteArray(44))          // WAV header placeholder, filled in on stop
            recBytes = 0
            recFile = raf
            currentRecordingFile = file
            Logger.d("REC_START", "file=${file.name}")
            true
        } catch (e: Exception) {
            Logger.e("REC_START_FAIL", "file=${file.name}", e); false
        }
    }

    private fun writeRecording(data: ShortArray, n: Int) {
        val raf = recFile ?: return
        try {
            val bytes = ByteArray(n * 2)
            for (i in 0 until n) {
                val s = data[i].toInt()
                bytes[i * 2] = (s and 0xFF).toByte()
                bytes[i * 2 + 1] = ((s shr 8) and 0xFF).toByte()
            }
            raf.write(bytes)
            recBytes += bytes.size
        } catch (e: Exception) {
            Logger.e("REC_WRITE_FAIL", null, e)
        }
    }

    fun stopRecording(): File? {
        val raf = recFile ?: return null
        val file = currentRecordingFile
        recFile = null
        try {
            raf.seek(0)
            raf.write(wavHeader(recBytes, 1, SAMPLE_RATE, 16))
            raf.close()
            Logger.d("REC_STOP", "file=${file?.name} bytes=$recBytes")
        } catch (e: Exception) {
            Logger.e("REC_STOP_FAIL", null, e)
        }
        currentRecordingFile = null
        return file
    }

    private fun wavHeader(dataLen: Long, channels: Int, rate: Int, bits: Int): ByteArray {
        val byteRate = rate * channels * bits / 8
        val total = dataLen + 36
        val h = ByteArray(44)
        fun ascii(off: Int, s: String) = s.forEachIndexed { i, c -> h[off + i] = c.code.toByte() }
        fun le32(off: Int, v: Long) {
            h[off] = (v and 0xFF).toByte()
            h[off + 1] = ((v shr 8) and 0xFF).toByte()
            h[off + 2] = ((v shr 16) and 0xFF).toByte()
            h[off + 3] = ((v shr 24) and 0xFF).toByte()
        }
        fun le16(off: Int, v: Int) {
            h[off] = (v and 0xFF).toByte()
            h[off + 1] = ((v shr 8) and 0xFF).toByte()
        }
        ascii(0, "RIFF"); le32(4, total); ascii(8, "WAVE")
        ascii(12, "fmt "); le32(16, 16); le16(20, 1)
        le16(22, channels); le32(24, rate.toLong()); le32(28, byteRate.toLong())
        le16(32, channels * bits / 8); le16(34, bits)
        ascii(36, "data"); le32(40, dataLen)
        return h
    }

    /** Map the sample's mic spinner positions onto real capture sources. */
    fun sourceFor(position: Int): Int = when (position) {
        1 -> MediaRecorder.AudioSource.CAMCORDER          // headset / wired
        2 -> MediaRecorder.AudioSource.VOICE_COMMUNICATION // bluetooth SCO
        else -> MediaRecorder.AudioSource.MIC             // phone mic
    }

    /** Route audio to a Bluetooth headset when the BLUETOOTH MIC source is picked. */
    @Suppress("DEPRECATION")
    fun applyRouting(context: Context, position: Int) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        runCatching {
            if (position == 2) {
                am.startBluetoothSco(); am.isBluetoothScoOn = true
            } else {
                am.isBluetoothScoOn = false; am.stopBluetoothSco()
            }
        }.onFailure { Logger.w("BT_ROUTE_FAIL", "position=$position", it) }
    }

    /** Current media-volume percentage — the sample's BOOST label tracks the real stream volume. */
    fun volumePercent(context: Context): Int {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return (am.getStreamVolume(AudioManager.STREAM_MUSIC) * 100f / max).toInt().coerceIn(0, 100)
    }

    @Suppress("unused")
    private fun peak(data: ShortArray, n: Int): Int {
        var p = 0
        for (i in 0 until n) p = maxOf(p, abs(data[i].toInt()))
        return p
    }
}
