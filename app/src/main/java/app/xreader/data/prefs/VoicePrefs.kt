package app.xreader.data.prefs

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Which voice reads chapters aloud (Patch 12). [DEVICE] is the
 * default and never leaves the phone. [EDGE] is Microsoft's Edge
 * read-aloud voices — free and keyless, but chapter text is sent
 * to Microsoft to be read, so it is strictly opt-in. [ELEVENLABS]
 * (code 133, 2026-12-01) is the bring-your-own-key ElevenLabs
 * voice the owner publicly promised in GitHub issue #1 ("you
 * could add ur API and use it"): chapter text is sent to
 * ElevenLabs under the USER's own key, which lives in the
 * KeyVault — never in this store, never in a backup.
 */
enum class VoiceEngine(val label: String) {
    DEVICE("Device voice"),
    EDGE("Online voice"),
    ELEVENLABS("ElevenLabs")
}

data class VoiceSettings(
    val engine: VoiceEngine = VoiceEngine.DEVICE,
    /** The ElevenLabs voice (a premade voice id from
     * [app.xreader.data.reader.ElevenLabsVoices]); only read
     * while the engine is ELEVENLABS. */
    val elevenLabsVoiceId: String =
        app.xreader.data.reader.ElevenLabsVoices.DEFAULT_ID
)

/** The single writer/reader of the voice choice, in the AiPrefs
 * pattern: the enum is stored by name and validated on read — an
 * unknown stored value falls back to the device voice rather
 * than breaking read-aloud. */
class VoicePrefs(private val store: DataStore<Preferences>) {

    val settings: Flow<VoiceSettings> = store.data.map { prefs ->
        VoiceSettings(
            engine = prefs[KEY_ENGINE]?.let { stored ->
                VoiceEngine.entries.firstOrNull { it.name == stored }
            } ?: VoiceEngine.DEVICE,
            elevenLabsVoiceId = prefs[KEY_ELEVEN_VOICE]
                ?.takeIf { stored ->
                    app.xreader.data.reader.ElevenLabsVoices
                        .byId(stored) != null
                }
                ?: app.xreader.data.reader.ElevenLabsVoices.DEFAULT_ID
        )
    }

    suspend fun setEngine(engine: VoiceEngine) {
        store.edit { it[KEY_ENGINE] = engine.name }
    }

    suspend fun setElevenLabsVoiceId(voiceId: String) {
        store.edit { it[KEY_ELEVEN_VOICE] = voiceId }
    }

    private companion object {
        val KEY_ENGINE = stringPreferencesKey("voice.engine")
        val KEY_ELEVEN_VOICE =
            stringPreferencesKey("voice.elevenlabs_voice")
    }
}
