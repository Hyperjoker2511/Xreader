package app.xreader.ui.more

import androidx.compose.foundation.background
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.xreader.data.prefs.AppDesign
import app.xreader.data.prefs.VoiceEngine
import app.xreader.data.reader.ElevenLabsVoices
import app.xreader.ui.common.GlassCard
import app.xreader.ui.common.SectionHeader
import app.xreader.ui.theme.LocalDesignState
import app.xreader.ui.theme.LocalUiMetrics

/**
 * Settings → Text to speech (code 133, 2026-12-01): the
 * read-aloud home in NORMAL Settings, on both faces — the
 * engine choice for every book, and the ElevenLabs
 * bring-your-own-key setup the owner promised publicly
 * (GitHub issue #1). The reader's Listen sheet keeps its
 * quick per-book switch; it reads these same settings.
 *
 * Code 134 (2026-12-01): under the Material 3 design the
 * page wears its own true-M3 form
 * ([SpeechSettingsM3Content]); Nocturne keeps the glass
 * page below, byte-identical.
 */
@Composable
fun SpeechSettingsScreen(
    viewModel: SpeechSettingsViewModel,
    onBack: () -> Unit
) {
    if (LocalDesignState.current.design != AppDesign.NOCTURNE) {
        SpeechSettingsM3Content(viewModel = viewModel, onBack = onBack)
        return
    }
    SpeechSettingsNocturneContent(viewModel = viewModel, onBack = onBack)
}

@Composable
private fun SpeechSettingsNocturneContent(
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

            // Code 143 (B5): the read-aloud highlight — the
            // switch and the tint, the same persisted fields
            // the reader's Listen sheet switch writes.
            GlassCard {
                SectionHeader(title = "Reading highlight")
                Spacer(Modifier.height(4.dp))
                Text(
                    "The sentence being read is highlighted " +
                        "and the page follows it. Turn it off " +
                        "and the voice still reads — nothing " +
                        "is highlighted and the page stays " +
                        "where you left it.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Highlight the sentence being read",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = state.ttsHighlightEnabled,
                        onCheckedChange = {
                            viewModel.setTtsHighlightEnabled(it)
                        }
                    )
                }
                if (state.ttsHighlightEnabled) {
                    Spacer(Modifier.height(8.dp))
                    TTS_HIGHLIGHT_TINTS.forEach { (token, label) ->
                        PickRow(
                            label = label,
                            selected =
                                state.ttsHighlightTint == token,
                            onClick = {
                                viewModel.setTtsHighlightTint(token)
                            }
                        )
                    }
                }
            }
        }
    }
}

/** Code 143 (B5): the highlight tint picks — token to plain
 * label. "scheme" is each reading surface's own default
 * colour, so the default pick changes nothing on screen. */
private val TTS_HIGHLIGHT_TINTS: List<Pair<String, String>> =
    listOf(
        "scheme" to "App colour (default)",
        "violet" to "Violet",
        "amber" to "Amber",
        "sage" to "Sage",
        "orange" to "Orange",
        "pink" to "Pink"
    )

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

/** Code 134: the group label — DesignSection.kt's
 * M3SettingsGroup atom, replicated locally (the original
 * is private to its file). */
@Composable
private fun SpeechM3Group(title: String) {
    Column {
        Spacer(Modifier.height(16.dp))
        Text(
            title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 8.dp)
        )
        HorizontalDivider(
            Modifier.padding(vertical = 8.dp),
            color = MaterialTheme.colorScheme.outlineVariant
        )
    }
}

/** Code 134: one group as a filled tonal card —
 * DesignSection.kt's M3GroupCard atom, replicated locally. */
@Composable
private fun SpeechM3GroupCard(content: @Composable () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
    ) {
        Column(Modifier.padding(8.dp)) {
            content()
        }
    }
}

/** Code 134: one radio pick as a true-M3 list row — the
 * row itself is the tap target, the radio rides trailing
 * and purely shows the state. */
@Composable
private fun SpeechM3RadioRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    ListItem(
        headlineContent = { Text(label) },
        trailingContent = {
            RadioButton(selected = selected, onClick = null)
        },
        colors = ListItemDefaults.colors(
            containerColor = Color.Transparent
        ),
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onClick)
    )
}

/**
 * Code 134: the Material 3 form of this page — the same
 * three sections in the same order with the same wiring
 * as the Nocturne form, composed from stock M3 atoms:
 * a TopAppBar, group labels over tonal cards, list-item
 * radio rows, the key field inside its card and stock
 * buttons. It composes inside the SettingsM3Theme fence
 * at the "speech" route, which supplies the true-M3
 * theme; this branch supplies the containers.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun SpeechSettingsM3Content(
    viewModel: SpeechSettingsViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.state.collectAsState()
    val settings = state.voiceSettings
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        TopAppBar(
            title = { Text("Text to speech") },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back"
                    )
                }
            }
        )
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(
                    start = 16.dp, end = 16.dp,
                    bottom = app.xreader.ui.theme.effectiveBottomPadding(
                        88.dp,
                        app.xreader.ui.theme.LocalDockClearance.current
                    )
                )
        ) {
            state.statusMessage?.let { message ->
                Text(
                    message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (state.statusIsError) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.secondary
                    },
                    modifier = Modifier.padding(
                        horizontal = 8.dp, vertical = 4.dp
                    )
                )
            }

            SpeechM3Group("Voice engine")
            SpeechM3GroupCard {
                Text(
                    "Which voice reads chapters aloud, for " +
                        "every book. A book can pick its own " +
                        "in its Listen sheet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(
                        horizontal = 8.dp, vertical = 8.dp
                    )
                )
                SpeechM3RadioRow(
                    label = "Device voice — on this phone (default)",
                    selected = settings.engine == VoiceEngine.DEVICE,
                    onClick = { viewModel.setEngine(VoiceEngine.DEVICE) }
                )
                SpeechM3RadioRow(
                    label = "Online voice — Microsoft Edge voices, " +
                        "free, no key",
                    selected = settings.engine == VoiceEngine.EDGE,
                    onClick = { viewModel.setEngine(VoiceEngine.EDGE) }
                )
                SpeechM3RadioRow(
                    label = "ElevenLabs — your own key, best quality",
                    selected =
                        settings.engine == VoiceEngine.ELEVENLABS,
                    onClick = {
                        viewModel.setEngine(VoiceEngine.ELEVENLABS)
                    }
                )
                if (settings.engine == VoiceEngine.EDGE) {
                    Text(
                        "Chapter text is sent to Microsoft for " +
                            "online voices. If the online voice " +
                            "can't be reached, the device voice " +
                            "reads instead and the Listen sheet " +
                            "says so.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme
                            .colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(
                            horizontal = 8.dp, vertical = 8.dp
                        )
                    )
                }
                if (settings.engine == VoiceEngine.ELEVENLABS) {
                    Text(
                        "Chapter text is sent to ElevenLabs " +
                            "under your own key and charged to " +
                            "your ElevenLabs account. If it " +
                            "can't read, the device voice reads " +
                            "instead and the Listen sheet says so.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme
                            .colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(
                            horizontal = 8.dp, vertical = 8.dp
                        )
                    )
                }
            }

            SpeechM3Group("ElevenLabs key")
            SpeechM3GroupCard {
                Text(
                    "ElevenLabs is bring-your-own-key: get a " +
                        "key at elevenlabs.io, paste it here, " +
                        "and the ElevenLabs voice can read your " +
                        "books. The key stays encrypted on this " +
                        "phone — it is never backed up, never " +
                        "synced, and only ever sent to " +
                        "ElevenLabs itself.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(
                        horizontal = 8.dp, vertical = 8.dp
                    )
                )
                if (!state.elevenKeyPresent) {
                    var keyInput by remember { mutableStateOf("") }
                    OutlinedTextField(
                        value = keyInput,
                        onValueChange = { keyInput = it },
                        label = { Text("ElevenLabs API key") },
                        singleLine = true,
                        visualTransformation =
                            PasswordVisualTransformation(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = {
                            viewModel.saveElevenKey(keyInput)
                            keyInput = ""
                        },
                        modifier = Modifier.padding(horizontal = 8.dp)
                    ) { Text("Save key") }
                    Spacer(Modifier.height(8.dp))
                } else {
                    Text(
                        "Key saved on this phone.",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(
                            horizontal = 8.dp, vertical = 8.dp
                        )
                    )
                    Row(
                        horizontalArrangement =
                            Arrangement.spacedBy(8.dp),
                        verticalAlignment =
                            Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 8.dp)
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
                    Spacer(Modifier.height(8.dp))
                }
            }

            SpeechM3Group("ElevenLabs voice")
            SpeechM3GroupCard {
                Text(
                    "The voice that reads when ElevenLabs is " +
                        "the engine. It reads every language " +
                        "your books arrive in.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(
                        horizontal = 8.dp, vertical = 8.dp
                    )
                )
                ElevenLabsVoices.ALL.forEach { voice ->
                    SpeechM3RadioRow(
                        label = "${voice.name} — ${voice.note}",
                        selected =
                            settings.elevenLabsVoiceId == voice.id,
                        onClick = {
                            viewModel.setElevenVoice(voice.id)
                        }
                    )
                }
            }

            // Code 143 (B5): the read-aloud highlight — the
            // switch and the tint, the same persisted fields
            // the reader's Listen sheet switch writes.
            SpeechM3Group("Reading highlight")
            SpeechM3GroupCard {
                Text(
                    "The sentence being read is highlighted " +
                        "and the page follows it. Turn it off " +
                        "and the voice still reads — nothing " +
                        "is highlighted and the page stays " +
                        "where you left it.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(
                        horizontal = 8.dp, vertical = 8.dp
                    )
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Highlight the sentence being read",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = state.ttsHighlightEnabled,
                        onCheckedChange = {
                            viewModel.setTtsHighlightEnabled(it)
                        }
                    )
                }
                if (state.ttsHighlightEnabled) {
                    TTS_HIGHLIGHT_TINTS.forEach { (token, label) ->
                        SpeechM3RadioRow(
                            label = label,
                            selected =
                                state.ttsHighlightTint == token,
                            onClick = {
                                viewModel.setTtsHighlightTint(token)
                            }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}
