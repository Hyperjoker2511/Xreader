package app.xreader.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.xreader.data.prefs.PosterBackgroundChoice
import app.xreader.data.prefs.PosterBackgroundKind
import coil.compose.AsyncImage
import java.io.File

/**
 * Patch 3: the poster-background layer both faces share.
 * Painted as the FIRST child of a hero/header Box, sized by
 * the caller's modifier (usually matchParentSize). DEFAULT
 * paints nothing, so the face's own designed background
 * shows exactly as before; a photo that has gone missing
 * also paints nothing rather than a broken box. The choice
 * is read from already-loaded appearance state, so it never
 * delays or repaints the theme-first Details opening.
 */
@Composable
fun PosterBackgroundLayer(
    choice: PosterBackgroundChoice,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(0.dp)
) {
    when (choice.kind) {
        PosterBackgroundKind.DEFAULT -> Unit
        PosterBackgroundKind.AMOLED_BLACK -> Box(
            modifier.clip(shape).background(Color.Black)
        )
        PosterBackgroundKind.WHITE -> Box(
            modifier.clip(shape).background(Color.White)
        )
        PosterBackgroundKind.MATERIAL3 -> Box(
            modifier.clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainer)
        )
        PosterBackgroundKind.PHOTO -> {
            val context = LocalContext.current
            val name = choice.photoName
            if (!name.isNullOrBlank()) {
                val file = File(
                    File(context.filesDir, "backgrounds"), name
                )
                if (file.exists()) {
                    AsyncImage(
                        model = rememberSizedImage(file, 720, 720),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = modifier.clip(shape)
                    )
                }
            }
        }
    }
}

/**
 * Patch 3: the long-press door on a book's background (and
 * the Profile header's) — Change redirects to Customise
 * scoped to that book/profile; Cancel stays put. Nothing is
 * changed from this dialog itself.
 */
@Composable
fun PosterBackgroundChangeDialog(
    title: String,
    onChange: () -> Unit,
    onCancel: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title) },
        text = {
            Text(
                "Change the background behind the poster — " +
                    "AMOLED black, white, Material 3, or your " +
                    "own photo."
            )
        },
        confirmButton = {
            TextButton(onClick = onChange) { Text("Change") }
        },
        dismissButton = {
            TextButton(onClick = onCancel) { Text("Cancel") }
        }
    )
}

/**
 * Patch 3: the Customise-home picker, shared by both faces.
 * [scopeLabel] says whose background is being set ("All
 * books", "This book only", "Profile header"); the standard
 * backgrounds are big visible swatches, the photo door is a
 * plain labelled row. Selecting a swatch applies at once.
 */
@Composable
fun PosterBackgroundSection(
    scopeLabel: String,
    current: PosterBackgroundChoice,
    onPick: (PosterBackgroundChoice) -> Unit,
    onPickPhoto: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            "Poster background",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            "Behind the poster on the book page. " +
                "Setting it for: $scopeLabel.",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant
        )
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PosterSwatch(
                label = "Default",
                selected = current.kind ==
                    PosterBackgroundKind.DEFAULT,
                swatch = colors.surfaceContainerHigh,
                modifier = Modifier.weight(1f),
                onClick = {
                    onPick(PosterBackgroundChoice.DEFAULT)
                }
            )
            PosterSwatch(
                label = "AMOLED black",
                selected = current.kind ==
                    PosterBackgroundKind.AMOLED_BLACK,
                swatch = Color.Black,
                modifier = Modifier.weight(1f),
                onClick = {
                    onPick(
                        PosterBackgroundChoice(
                            PosterBackgroundKind.AMOLED_BLACK
                        )
                    )
                }
            )
            PosterSwatch(
                label = "White",
                selected = current.kind ==
                    PosterBackgroundKind.WHITE,
                swatch = Color.White,
                modifier = Modifier.weight(1f),
                onClick = {
                    onPick(
                        PosterBackgroundChoice(
                            PosterBackgroundKind.WHITE
                        )
                    )
                }
            )
            PosterSwatch(
                label = "Material 3",
                selected = current.kind ==
                    PosterBackgroundKind.MATERIAL3,
                swatch = colors.surfaceContainer,
                modifier = Modifier.weight(1f),
                onClick = {
                    onPick(
                        PosterBackgroundChoice(
                            PosterBackgroundKind.MATERIAL3
                        )
                    )
                }
            )
        }
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surfaceContainerLow)
                .border(
                    if (current.kind == PosterBackgroundKind.PHOTO) {
                        2.dp
                    } else {
                        1.dp
                    },
                    if (current.kind == PosterBackgroundKind.PHOTO) {
                        colors.primary
                    } else {
                        colors.outlineVariant
                    },
                    RoundedCornerShape(14.dp)
                )
                .clickable(onClick = onPickPhoto)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "Your photo",
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    if (current.kind == PosterBackgroundKind.PHOTO) {
                        "In use — tap to choose another photo"
                    } else {
                        "Pick a photo from your device"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
            Text(
                "Choose",
                style = MaterialTheme.typography.labelLarge,
                color = colors.primary
            )
        }
    }
}

@Composable
private fun PosterSwatch(
    label: String,
    selected: Boolean,
    swatch: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .border(
                if (selected) 2.dp else 1.dp,
                if (selected) colors.primary else colors.outlineVariant,
                RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick)
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(44.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(swatch)
                .border(
                    1.dp, colors.outlineVariant,
                    RoundedCornerShape(10.dp)
                )
        )
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) colors.primary else colors.onSurface,
            maxLines = 2
        )
        if (selected) {
            Text(
                "In use",
                style = MaterialTheme.typography.labelSmall,
                color = colors.primary
            )
        }
    }
}
