package app.xreader.ui.more

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.xreader.data.prefs.AppearanceState
import app.xreader.data.prefs.PosterBackgroundLogic
import app.xreader.ui.common.NocturneChip
import app.xreader.ui.common.PosterBackgroundSection

/**
 * Patch 3: the Customise-home poster-background section,
 * shared by the Nocturne hub and the Material 3 page so both
 * faces offer the same choices. [scopedBookId] is the book
 * the long-press door redirected from (positive), the
 * Profile header ([PosterBackgroundLogic.PROFILE_SCOPE_ID]),
 * or no scope (the set-for-all default). From a book scope
 * the reader can set this book only, or set for all books —
 * the scope chips say which, plainly, before anything is
 * picked.
 */
@Composable
fun PosterBackgroundCustomiseSection(
    viewModel: CustomiseViewModel,
    appearance: AppearanceState,
    scopedBookId: Long,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    // From a book, "this book only" is the scope the redirect
    // promised; the reader can widen it to all books here.
    var forAllBooks by remember(scopedBookId) {
        mutableStateOf(scopedBookId <= 0)
    }
    val effectiveScope = when {
        scopedBookId == PosterBackgroundLogic.PROFILE_SCOPE_ID ->
            PosterBackgroundLogic.PROFILE_SCOPE_ID
        scopedBookId > 0 && !forAllBooks -> scopedBookId
        else -> PosterBackgroundLogic.NO_SCOPE_ID
    }
    val photoPicker =
        androidx.activity.compose.rememberLauncherForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts
                .GetContent()
        ) { uri ->
            if (uri != null) {
                viewModel.setPosterBackgroundPhoto(
                    context, uri, effectiveScope
                )
            }
        }
    Column(
        modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (scopedBookId > 0) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                NocturneChip(
                    selected = !forAllBooks,
                    onClick = { forAllBooks = false },
                    label = "This book only"
                )
                NocturneChip(
                    selected = forAllBooks,
                    onClick = { forAllBooks = true },
                    label = "Set for all books"
                )
            }
        }
        PosterBackgroundSection(
            scopeLabel = when (effectiveScope) {
                PosterBackgroundLogic.PROFILE_SCOPE_ID ->
                    "Profile header"
                PosterBackgroundLogic.NO_SCOPE_ID -> "All books"
                else -> "This book only"
            },
            current = PosterBackgroundLogic.currentForScope(
                scopeBookId = effectiveScope,
                global = appearance.posterBackground,
                perBook = appearance.posterBackgroundPerBook,
                profile = appearance.profileBackground
            ),
            onPick = { choice ->
                viewModel.setPosterBackground(effectiveScope, choice)
            },
            onPickPhoto = { photoPicker.launch("image/*") }
        )
    }
}
