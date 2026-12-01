package app.xreader.ui.more

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.xreader.data.prefs.VoiceEngine
import app.xreader.data.reader.ElevenLabsVoices
import app.xreader.ui.common.GlassCard
import app.xreader.ui.common.SectionHeader
import app.xreader.ui.theme.LocalUiMetrics

/**
 * Settings → Text to speech (code 133, 2026-12-01): the
 * read-aloud home in NORMAL Settings, on both faces — the
 * engine choice for every book, and the ElevenLabs
 * bring-your-own-key setup the owner promised publicly
 * (GitHub issue #1). The reader's Listen sheet keeps its
 * quick per-book switch; it reads these same settings.
 */
@Composable
fun SpeechSettingsScreen(
    viewModel: SpeechSettingsViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.state.collectAsState()
    val settings = state.voiceSettings
    Column(
        Modifier
            .fillMaxSize()
            .padding(
                start = 20.dp, end = 20.dp,
                top = LocalUiMetrics.current.topGap, bottom = 16.dp
            )
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back"
                )
            }
            Text(
                "Text to speech",
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.padding(start = 4.dp)
            )
        }
        Spacer(Modifier.height(8.dp))
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            state.statusMessage?.let { message ->
                Text(
                    message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (state.statusIsError) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.secondary
                    }
                )
            }

            GlassCard {
                SectionHeader(title = "Voice engine")
                Spacer(Modifier.height(4.dp))
                Text(
                    "Which voice reads chapters aloud, for " +
                        "every book. A book can pick its own " +
                        "in its Listen sheet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                PickRow(
                    label = "Device voice — on this phone (default)",
                    selected = settings.engine == VoiceEngine.DEVICE,
                    onClick = { viewModel.setEngine(VoiceEngine.DEVICE) }
                )
                PickRow(
                    label = "Online voice — Microsoft Edge voices, " +
                        "free, no key",
                    selected = settings.engine == VoiceEngine.EDGE,
                    onClick = { viewModel.setEngine(VoiceEngine.EDGE) }
                )
                PickRow(
                    label = "ElevenLabs — your own key, best quality",
                    selected =
                        settings.engine == VoiceEngine.ELEVENLABS,
                    onClick = {
                        viewModel.setEngine(VoiceEngine.ELEVENLABS)
                    }
                )
                if (settings.engine == VoiceEngine.EDGE) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Chapter text is sent to Microsoft for " +
                            "online voices. If the online voice " +
                            "can't be reached, the device voice " +
                            "reads instead and the Listen sheet " +
                            "says so.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme
                            .colorScheme.onSurfaceVariant
                    )
                }
                if (settings.engine == VoiceEngine.ELEVENLABS) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Chapter text is sent to ElevenLabs " +
                            "under your own key and charged to " +
                            "your ElevenLabs account. If it " +
                            "can't read, the device voice reads " +
                            "instead and the Listen sheet says so.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme
                            .colorScheme.onSurfaceVariant
                    )
                }
            }

            GlassCard {
                SectionHeader(title = "ElevenLabs key")
                Spacer(Modifier.height(4.dp))
                Text(
                    "ElevenLabs is bring-your-own-key: get a " +
                        "key at elevenlabs.io, paste it here, " +
                        "and the ElevenLabs voice can read your " +
                        "books. The key stays encrypted on this " +
                        "phone — it is never backed up, never " +
                        "synced, and only ever sent to " +
                        "ElevenLabs itself.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                if (!state.elevenKeyPresent) {
                    var keyInput by remember { mutableStateOf("") }
                    OutlinedTextField(
                        value = keyInput,
                        onValueChange = { keyInput = it },
                        label = { Text("ElevenLabs API key") },
                        singleLine = true,
                        visualTransformation =
                            PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = {
                            viewModel.saveElevenKey(keyInput)
                            keyInput = ""
                        }
                    ) { Text("Save key") }
                } else {
                    Text(
                        "Key saved on this phone.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        horizontalArrangement =
                            Arrangement.spacedBy(8.dp),
                        verticalAlignment =
                            Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = { viewModel.testElevenKey() },
                            enabled = !state.testing
                        ) {
                            Text(
                                if (state.testing) {
                                    "Testing…"
                                } else {
                                    "Test the key"
                                }
                            )
                        }
                        TextButton(
                            onClick = { viewModel.removeElevenKey() }
                        ) { Text("Remove key") }
                    }
                }
            }

            GlassCard {
                SectionHeader(title = "ElevenLabs voice")
                Spacer(Modifier.height(4.dp))
                Text(
                    "The voice that reads when ElevenLabs is " +
                        "the engine. It reads every language " +
                        "your books arrive in.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                ElevenLabsVoices.ALL.forEach { voice ->
                    PickRow(
                        label = "${voice.name} — ${voice.note}",
                        selected =
                            settings.elevenLabsVoiceId == voice.id,
                        onClick = {
                            viewModel.setElevenVoice(voice.id)
                        }
                    )
                }
            }
        }
    }
}

/** One radio row, in the Providers page's ModelRow shape. */
@Composable
private fun PickRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
