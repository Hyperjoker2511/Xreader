package app.xreader.data.reader

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.PlaybackParams
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/**
 * One sentence in, MP3 bytes out; throws on any failure. The
 * ElevenLabs mirror of the Edge synthesizer seam: production is
 * the HTTPS call below, tests could substitute a fake.
 */
internal interface ElevenSynthesizer {
    suspend fun synthesize(text: String, voiceId: String): ByteArray

    fun cancelActive() = Unit

    fun shutdown() = Unit
}

/** A synthesis failed (no key, network, service refusal,
 * empty audio). */
internal class ElevenSynthesisException(message: String) :
    Exception(message)

/**
 * The production synthesizer: one HTTPS POST per sentence to
 * ElevenLabs' text-to-speech endpoint under the USER's own key
 * ([keyProvider] reads the KeyVault fresh per sentence — the
 * key is never held by the engine). The multilingual model
 * reads any language the chapters arrive in. No key configured
 * is a plain failure, surfaced per-utterance so the router can
 * fail over to the device voice and say why.
 */
internal class HttpElevenSynthesizer(
    private val client: OkHttpClient,
    private val keyProvider: suspend () -> String?
) : ElevenSynthesizer {

    @Volatile
    private var activeCall: okhttp3.Call? = null

    override suspend fun synthesize(
        text: String,
        voiceId: String
    ): ByteArray {
        val key = keyProvider()?.takeIf { it.isNotBlank() }
            ?: throw ElevenSynthesisException(
                "No ElevenLabs key is saved. Add yours in " +
                    "Settings → Text to speech."
            )
        val payload = JSONObject()
            .put("text", text)
            .put("model_id", MODEL_ID)
            .put(
                "voice_settings",
                JSONObject()
                    .put("stability", 0.5)
                    .put("similarity_boost", 0.75)
            )
            .toString()
        val request = Request.Builder()
            .url("https://api.elevenlabs.io/v1/text-to-speech/$voiceId")
            .header("xi-api-key", key)
            .header("Accept", "audio/mpeg")
            .post(payload.toRequestBody(JSON_MEDIA))
            .build()
        val call = client.newCall(request)
        activeCall = call
        try {
            val response = kotlinx.coroutines.withContext(
                kotlinx.coroutines.Dispatchers.IO
            ) { call.execute() }
            response.use {
                if (!it.isSuccessful) {
                    throw ElevenSynthesisException(
                        "ElevenLabs answered ${it.code} — check " +
                            "the key and its credit in " +
                            "Settings → Text to speech."
                    )
                }
                val bytes = it.body?.bytes()
                if (bytes == null || bytes.isEmpty()) {
                    throw ElevenSynthesisException(
                        "ElevenLabs returned no audio."
                    )
                }
                return bytes
            }
        } finally {
            if (activeCall === call) activeCall = null
        }
    }

    override fun cancelActive() {
        activeCall?.cancel()
    }

    companion object {
        private val JSON_MEDIA = "application/json".toMediaType()

        /** The quality multilingual model: the reading voice
         * for long chapters in any language. */
        const val MODEL_ID = "eleven_multilingual_v2"

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
            .build()
    }
}

/** The MediaPlayer sentence player with PLAYBACK rate (the
 * ElevenLabs API takes no rate; the reader's speed rides the
 * player instead, so cached audio stays rate-free). Modelled
 * on [MediaPlayerSentencePlayer]. */
internal class SpeedSentencePlayer : SentencePlayer {
    private val mp = MediaPlayer()

    /** Playback speed, set by the engine before each load. */
    var speed: Float = 1f

    override var onPrepared: (() -> Unit)? = null
    override var onCompletion: (() -> Unit)? = null
    override var onError: (() -> Unit)? = null
    override val isPlaying: Boolean
        get() = runCatching { mp.isPlaying }.getOrDefault(false)

    override fun load(path: String) {
        mp.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )
        mp.setDataSource(path)
        mp.setOnPreparedListener {
            runCatching {
                mp.playbackParams = PlaybackParams().setSpeed(speed)
            }
            onPrepared?.invoke()
        }
        mp.setOnCompletionListener { onCompletion?.invoke() }
        mp.setOnErrorListener { _, _, _ ->
            onError?.invoke()
            true
        }
        mp.prepareAsync()
    }

    override fun start() = mp.start()
    override fun pause() = mp.pause()
    override fun stop() {
        runCatching { mp.stop() }
    }
    override fun release() = mp.release()
}

/**
 * The ElevenLabs voice engine (code 133, 2026-12-01): the
 * Edge engine's pipeline shape — synthesis ahead of playback
 * into the shared listening cache, MediaPlayer playback,
 * per-sentence audio focus — over ElevenLabs HTTPS synthesis
 * under the user's own key. Differences from Edge, all
 * deliberate: the voice is ONE pick from Settings (no per-text
 * language resolution — the multilingual model handles the
 * language), the rate rides playback speed instead of the
 * synthesis request (so the disk cache is rate-free), and
 * [prime] resolves the voice inside a coroutine because the
 * pick lives behind a suspend provider. Failures are
 * per-utterance onError — failover is the ROUTER's job.
 */
class ElevenLabsTtsEngine internal constructor(
    private val scope: CoroutineScope,
    private val cache: TtsAudioCache,
    private val synthesizer: ElevenSynthesizer,
    private val focusGate: FocusGate,
    private val playerFactory: () -> SentencePlayer,
    private val keyPresent: () -> Boolean,
    private val voiceProvider: suspend () -> String
) : TtsEngine {

    constructor(
        context: Context,
        scope: CoroutineScope,
        cache: TtsAudioCache,
        keyPresent: () -> Boolean,
        keyProvider: suspend () -> String?,
        voiceProvider: suspend () -> String
    ) : this(
        scope = scope,
        cache = cache,
        synthesizer = HttpElevenSynthesizer(
            HttpElevenSynthesizer.defaultClient(), keyProvider
        ),
        focusGate = AndroidFocusGate(context.applicationContext),
        playerFactory = { SpeedSentencePlayer() },
        keyPresent = keyPresent,
        voiceProvider = voiceProvider
    )

    private var listener: TtsEngine.Listener? = null

    /** The reader's speed; applied to each player at load. */
    @Volatile
    private var rate: Float = 1f

    @Volatile
    private var generation = 0

    private val lock = Any()
    private val ready = HashMap<String, File>()
    private val inFlight = HashMap<String, Job>()
    private val queue = ArrayDeque<PrimedSentence>()
    private var workerJob: Job? = null

    private var fillList: List<String> = emptyList()
    private var fillIndex = 0

    @Volatile
    private var hasSpoken = false

    private var player: SentencePlayer? = null

    @Volatile
    private var focusPaused = false

    /** No key, no service: readiness here means a key exists
     * at all (its validity is proven by the first synthesis;
     * a bad key fails per-utterance and the router fails
     * over). */
    override val isReady: Boolean get() = keyPresent()

    init {
        focusGate.listener = { event ->
            when (event) {
                FocusEvent.TRANSIENT_LOSS -> {
                    val mp = player
                    if (mp != null && mp.isPlaying) {
                        runCatching { mp.pause() }
                        focusPaused = true
                    }
                }
                FocusEvent.GAIN -> {
                    if (focusPaused) {
                        focusPaused = false
                        player?.let { runCatching { it.start() } }
                    }
                }
                FocusEvent.PERMANENT_LOSS -> {
                    stopPlayback()
                    focusGate.abandon()
                    listener?.onInterrupted()
                }
            }
        }
    }

    override fun setListener(listener: TtsEngine.Listener?) {
        this.listener = listener
    }

    override fun setRate(rate: Float) {
        this.rate = rate
        // Nothing else to do: the rate rides playback speed,
        // so primed and cached audio stay valid (unlike the
        // Edge engine, whose rate is baked into synthesis).
    }

    override fun prime(sentences: List<PrimedSentence>) {
        if (sentences.isEmpty()) return
        scope.launch {
            val voiceId = voiceProvider()
            var added = false
            synchronized(lock) {
                for (entry in sentences) {
                    if (entry.utteranceId in ready ||
                        entry.utteranceId in inFlight
                    ) {
                        continue
                    }
                    if (queue.any {
                            it.utteranceId == entry.utteranceId
                        }
                    ) {
                        continue
                    }
                    val cached = cache.get(
                        cacheVoice(voiceId), PROSODY, entry.text
                    )
                    if (cached != null) {
                        ready[entry.utteranceId] = cached
                        continue
                    }
                    queue.addLast(entry)
                    added = true
                }
            }
            if (added) nudgeWorker()
        }
    }

    override fun cacheChapter(sentences: List<String>) {
        fillList = sentences
        fillIndex = 0
        if (hasSpoken) nudgeWorker()
    }

    override fun speak(utteranceId: String, text: String) {
        hasSpoken = true
        stopPlayback()
        val gen = generation
        synchronized(lock) { ready[utteranceId] }?.let { file ->
            scope.launch {
                playFile(gen, utteranceId, file, voiceProvider())
            }
            return
        }
        val existing = synchronized(lock) { inFlight[utteranceId] }
        if (existing != null) {
            scope.launch {
                existing.join()
                if (gen != generation) return@launch
                val file = synchronized(lock) { ready[utteranceId] }
                if (file != null) {
                    playFile(gen, utteranceId, file, voiceProvider())
                } else {
                    fetchAndPlay(gen, utteranceId, text)
                }
            }
            return
        }
        synchronized(lock) {
            queue.removeAll { it.utteranceId == utteranceId }
        }
        fetchAndPlay(gen, utteranceId, text)
    }

    override fun stop() {
        generation++
        stopPlayback()
        focusGate.abandon()
        synchronized(lock) {
            queue.clear()
            ready.clear()
            inFlight.values.forEach { it.cancel() }
            inFlight.clear()
        }
        workerJob?.cancel()
        workerJob = null
        synthesizer.cancelActive()
        fillList = emptyList()
        fillIndex = 0
        hasSpoken = false
    }

    override fun shutdown() {
        stop()
        synthesizer.shutdown()
    }

    // -- Pipeline ---------------------------------------------------------------

    private fun cacheVoice(voiceId: String) = "eleven-$voiceId"

    private fun voiceName(voiceId: String) =
        "ElevenLabs · " + ElevenLabsVoices.nameFor(voiceId)

    private fun fetchAndPlay(gen: Int, utteranceId: String, text: String) {
        val job = startFetch(PrimedSentence(utteranceId, text), registerReady = true)
        scope.launch {
            job?.join()
            if (gen != generation) return@launch
            val file = synchronized(lock) { ready[utteranceId] }
            if (file != null) {
                playFile(gen, utteranceId, file, voiceProvider())
            } else {
                listener?.onError(utteranceId)
            }
        }
    }

    private fun startFetch(entry: PrimedSentence, registerReady: Boolean): Job? {
        synchronized(lock) {
            inFlight[entry.utteranceId]?.let { return it }
            if (registerReady && entry.utteranceId in ready) return null
        }
        val job = scope.launch { runFetch(entry, registerReady) }
        synchronized(lock) { inFlight[entry.utteranceId] = job }
        return job
    }

    private suspend fun runFetch(entry: PrimedSentence, registerReady: Boolean) {
        val self = currentCoroutineContext().job
        try {
            val voiceId = voiceProvider()
            val cached = cache.get(cacheVoice(voiceId), PROSODY, entry.text)
            val gen = generation
            val file = if (cached != null) {
                cached
            } else {
                val bytes = synthesizer.synthesize(entry.text, voiceId)
                if (gen != generation) return
                cache.put(cacheVoice(voiceId), PROSODY, entry.text, bytes)
            }
            if (registerReady) {
                synchronized(lock) { ready[entry.utteranceId] = file }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Nothing recorded: speak() retries and surfaces
            // the real error; a fill entry is skipped.
        } finally {
            synchronized(lock) {
                if (inFlight[entry.utteranceId] === self) {
                    inFlight.remove(entry.utteranceId)
                }
            }
        }
    }

    private fun nudgeWorker() {
        if (workerJob?.isActive == true) return
        val gen = generation
        workerJob = scope.launch {
            while (gen == generation) {
                val entry = synchronized(lock) {
                    queue.firstOrNull {
                        it.utteranceId !in inFlight &&
                            it.utteranceId !in ready
                    }?.also { queue.remove(it) }
                }
                if (entry != null) {
                    startFetch(entry, registerReady = true)?.join()
                    continue
                }
                val fillText = claimNextFill() ?: break
                startFetch(
                    PrimedSentence(FILL_ID_PREFIX + fillText.hashCode(), fillText),
                    registerReady = false
                )?.join()
            }
        }
    }

    private suspend fun claimNextFill(): String? {
        if (!hasSpoken) return null
        val voiceId = voiceProvider()
        while (fillIndex < fillList.size) {
            val text = fillList[fillIndex++]
            val file = cache.fileFor(cacheVoice(voiceId), PROSODY, text)
            if (!file.isFile || file.length() == 0L) return text
        }
        return null
    }

    // -- Playback -----------------------------------------------------------------

    private fun playFile(gen: Int, utteranceId: String, file: File, voiceId: String) {
        if (gen != generation) return
        if (!focusGate.request()) {
            listener?.onInterrupted()
            return
        }
        val mp = playerFactory()
        (mp as? SpeedSentencePlayer)?.speed = rate
        player = mp
        cache.protectedFile = file
        focusPaused = false
        mp.onPrepared = {
            if (gen == generation) {
                listener?.onStart(utteranceId)
                listener?.onVoiceStatus(
                    VoiceStatus(VoiceSurface.ONLINE, voiceName = voiceName(voiceId))
                )
                mp.start()
            }
        }
        mp.onCompletion = {
            if (cache.protectedFile == file) cache.protectedFile = null
            focusGate.abandon()
            if (gen == generation) listener?.onDone(utteranceId)
        }
        mp.onError = {
            if (cache.protectedFile == file) cache.protectedFile = null
            focusGate.abandon()
            if (gen == generation) listener?.onError(utteranceId)
        }
        try {
            mp.load(file.absolutePath)
        } catch (e: Exception) {
            if (cache.protectedFile == file) cache.protectedFile = null
            focusGate.abandon()
            if (gen == generation) listener?.onError(utteranceId)
        }
    }

    private fun stopPlayback() {
        player?.let { mp ->
            runCatching { mp.stop() }
            runCatching { mp.release() }
        }
        player = null
        cache.protectedFile = null
        focusPaused = false
    }

    companion object {
        /** The cache prosody slot: ElevenLabs audio carries no
         * baked rate, so one slot serves every speed. */
        const val PROSODY = "std"

        const val FILL_ID_PREFIX = "fill-"
    }
}
