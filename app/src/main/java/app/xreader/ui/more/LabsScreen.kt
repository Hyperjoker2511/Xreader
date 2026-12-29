package app.xreader.ui.more

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.xreader.di.AppContainer
import app.xreader.domain.reader.ReaderConfig
import app.xreader.ui.common.GlassCard
import app.xreader.ui.common.NocturneSwitch
import kotlinx.coroutines.launch
import app.xreader.ui.theme.LocalUiMetrics

/**
 * Labs (PLAN §0.2 / Amendment 3): experimental features live here,
 * clearly labelled, off by default, and never allowed to block normal
 * reading. Phase 4 ships one: eye-tracking page turns. The same
 * switch also lives in the reader's Display settings.
 */
@Composable
fun LabsScreen(container: AppContainer, onBack: () -> Unit) {
    val config by container.readerPrefs.config
        .collectAsStateWithLifecycle(initialValue = ReaderConfig())
    val scope = rememberCoroutineScope()
    // Code 122 (R36, audit item #31): the Material 3 form —
    // settings-list language (small top app bar, list item with
    // the spec Switch), the SAME single eye-tracking row with
    // the SAME wiring (readerPrefs eyeTracking). The Nocturne
    // form below is untouched.
    if (app.xreader.ui.sources.isM3Design()) {
        Column(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            androidx.compose.material3.TopAppBar(
                title = { Text("Labs") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                }
            )
            app.xreader.ui.common.M3AdaptiveContainer {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(
                            start = 16.dp, end = 16.dp, top = 8.dp,
                            bottom = app.xreader.ui.theme.effectiveBottomPadding(
                                88.dp,
                                app.xreader.ui.theme.LocalDockClearance.current
                            )
                        ),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        "Experiments live here. They're real features, but their " +
                            "quality depends on your device — if one misbehaves it " +
                            "turns itself off and tells you why. Your reading is " +
                            "never affected.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                    app.xreader.ui.common.M3SettingsGroupCard {
                        androidx.compose.material3.ListItem(
                            headlineContent = {
                                Text("Eye-tracking page turns — EXPERIMENTAL")
                            },
                            supportingContent = {
                                Text(
                                    "Double-blink, nod, or hold your gaze down to turn " +
                                        "the page. Uses the front camera on this device " +
                                        "only — nothing is recorded or sent anywhere. " +
                                        "Needs the camera permission, asked for only " +
                                        "when you turn this on."
                                )
                            },
                            trailingContent = {
                                androidx.compose.material3.Switch(
                                    checked = config.eyeTracking,
                                    onCheckedChange = { on ->
                                        scope.launch {
                                            container.readerPrefs.update {
                                                it.copy(eyeTracking = on)
                                            }
                                        }
                                    }
                                )
                            },
                            colors = androidx.compose.material3.ListItemDefaults.colors(
                                containerColor = androidx.compose.ui.graphics.Color.Transparent
                            )
                        )
                    }
                }
            }
        }
        return
    }
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = LocalUiMetrics.current.topGap, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Text("Labs", style = MaterialTheme.typography.headlineMedium)
        }
        Text(
            "Experiments live here. They're real features, but their " +
                "quality depends on your device — if one misbehaves it " +
                "turns itself off and tells you why. Your reading is " +
                "never affected.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Eye-tracking page turns — EXPERIMENTAL",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        "Double-blink, nod, or hold your gaze down to turn " +
                            "the page. Uses the front camera on this device " +
                            "only — nothing is recorded or sent anywhere. " +
                            "Needs the camera permission, asked for only " +
                            "when you turn this on.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                NocturneSwitch(
                    checked = config.eyeTracking,
                    onCheckedChange = { on ->
                        scope.launch {
                            container.readerPrefs.update { it.copy(eyeTracking = on) }
                        }
                    },
                    enabled = true
                )
            }
        }
    }
}
