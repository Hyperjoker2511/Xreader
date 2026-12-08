package app.xreader.ui.more

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.xreader.core.security.KeyVault
import app.xreader.data.prefs.VoiceEngine
import app.xreader.data.prefs.VoiceSettings
import app.xreader.di.AppContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Settings → Text to speech (code 133, 2026-12-01): the
 * NORMAL Settings home for read-aloud — the owner's ruling
 * was explicit that the ElevenLabs key must not live only
 * inside the reader. Owns the engine choice (the same
 * VoicePrefs the Providers page and the Listen sheet read),
 * the ElevenLabs key (KeyVault — encrypted on the phone,
 * never backed up or synced), the ElevenLabs voice pick and
 * the key test.
 */
class SpeechSettingsViewModel(
    private val container: AppContainer
) : ViewModel() {

    data class UiState(
        val voiceSettings: VoiceSettings = VoiceSettings(),
        val elevenKeyPresent: Boolean = false,
        val testing: Boolean = false,
        val statusMessage: String? = null,
        val statusIsError: Boolean = false,
        // Code 143 (B5): the read-aloud highlight's persisted
        // fields, read from the reader config so this page
        // and the reader's Listen sheet always agree.
        val ttsHighlightEnabled: Boolean = true,
        val ttsHighlightTint: String = "scheme"
    )

    private data class LocalState(
        val testing: Boolean = false,
        val statusMessage: String? = null,
        val statusIsError: Boolean = false
    )

    private val local = MutableStateFlow(LocalState())

    val state: StateFlow<UiState> = combine(
        container.voicePrefs.settings,
        container.keyVault.presentKeys,
        container.readerPrefs.config,
        local
    ) { voiceSettings, presentKeys, readerConfig, localState ->
        UiState(
            voiceSettings = voiceSettings,
            elevenKeyPresent = KeyVault.ELEVENLABS_KEY in presentKeys,
            testing = localState.testing,
            statusMessage = localState.statusMessage,
            statusIsError = localState.statusIsError,
            ttsHighlightEnabled = readerConfig.ttsHighlightEnabled,
            ttsHighlightTint = readerConfig.ttsHighlightTint
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, UiState())

    /** Code 143 (B5): the highlight switch (the Listen sheet
     * carries the same field). */
    fun setTtsHighlightEnabled(enabled: Boolean) {
        viewModelScope.launch {
            container.readerPrefs.update {
                it.copy(ttsHighlightEnabled = enabled)
            }
        }
    }

    /** Code 143 (B5): the highlight tint token (the
     * highlight vocabulary; "scheme" = each surface's own
     * default colour). */
    fun setTtsHighlightTint(token: String) {
        viewModelScope.launch {
            container.readerPrefs.update {
                it.copy(ttsHighlightTint = token)
            }
        }
    }

    private fun say(message: String, isError: Boolean = false) {
        local.update {
            it.copy(statusMessage = message, statusIsError = isError)
        }
    }

    fun setEngine(engine: VoiceEngine) {
        viewModelScope.launch {
            container.voicePrefs.setEngine(engine)
            say(
                when (engine) {
                    VoiceEngine.DEVICE ->
                        "The device voice reads — nothing leaves " +
                            "this phone."
                    VoiceEngine.EDGE ->
                        "The online voice reads. If it can't be " +
                            "reached, the device voice reads " +
                            "instead and the Listen sheet says so."
                    VoiceEngine.ELEVENLABS ->
                        "ElevenLabs reads, under your own key. " +
                            "If it can't read, the device voice " +
                            "reads instead and the Listen sheet " +
                            "says so."
                }
            )
        }
    }

    fun setElevenVoice(voiceId: String) {
        viewModelScope.launch {
            container.voicePrefs.setElevenLabsVoiceId(voiceId)
        }
    }

    fun saveElevenKey(key: String) {
        val trimmed = key.trim()
        if (trimmed.isBlank()) {
            say("Paste your ElevenLabs key first.", isError = true)
            return
        }
        viewModelScope.launch {
            container.keyVault.put(KeyVault.ELEVENLABS_KEY, trimmed)
            say(
                "ElevenLabs key saved — it stays encrypted on " +
                    "this phone and is never backed up. Tap " +
                    "Test the key to check it works."
            )
        }
    }

    fun removeElevenKey() {
        viewModelScope.launch {
            container.keyVault.remove(KeyVault.ELEVENLABS_KEY)
            say("ElevenLabs key removed from this phone.")
        }
    }

    /** Proves the saved key against ElevenLabs itself (the
     * voices list): the honest check, on the user's tap. */
    fun testElevenKey() {
        if (local.value.testing) return
        local.update { it.copy(testing = true) }
        viewModelScope.launch {
            try {
                val key = container.keyVault.get(KeyVault.ELEVENLABS_KEY)
                if (key.isNullOrBlank()) {
                    say(
                        "No ElevenLabs key is saved yet.",
                        isError = true
                    )
                    return@launch
                }
                val count = withContext(Dispatchers.IO) {
                    val request = Request.Builder()
                        .url("https://api.elevenlabs.io/v1/voices")
                        .header("xi-api-key", key)
                        .get()
                        .build()
                    testClient.newCall(request).execute().use { resp ->
                        if (!resp.isSuccessful) {
                            throw IllegalStateException(
                                "ElevenLabs answered ${resp.code}"
                            )
                        }
                        val body = resp.body?.string().orEmpty()
                        org.json.JSONObject(body)
                            .optJSONArray("voices")?.length() ?: 0
                    }
                }
                say(
                    "The key works — ElevenLabs answered with " +
                        "$count voices on your account."
                )
            } catch (e: Exception) {
                say(
                    "The key didn't work: ${e.message ?: "no " +
                        "answer from ElevenLabs"}. Check the key " +
                        "and your connection.",
                    isError = true
                )
            } finally {
                local.update { it.copy(testing = false) }
            }
        }
    }

    companion object {
        private val testClient = OkHttpClient.Builder()
            .connectTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
            .build()

        fun factory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    SpeechSettingsViewModel(container) as T
            }
    }
}
