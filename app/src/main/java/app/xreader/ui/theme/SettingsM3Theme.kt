package app.xreader.ui.theme

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.xreader.data.prefs.AppDesign
import app.xreader.data.prefs.DesignState
import app.xreader.data.prefs.M3MotionChoice

/**
 * Code 134 (2026-12-01): the settings fence. The owner's
 * ruling: every Settings page in the Material 3 design must
 * wear TRUE Material 3 — platform type throughout (no
 * Fraunces), the true M3 scheme (no pure-black AMOLED
 * floor) and the M3 shape scale — while the rest of the
 * face (Me, Profile, Library, …) keeps the Editorial design
 * exactly as it is, and Nocturne keeps its own settings
 * design untouched.
 *
 * The wrapper is applied inside individual settings
 * destinations in MainScaffold; composition flows downward
 * only, so nothing here can reach the sibling Me / Profile
 * destinations or the shell chrome, which stay under
 * [EditorialThemeRoot].
 *
 * Colour identity is preserved: the scheme resolves from
 * the same seed through the same MCU recipe as
 * [EditorialThemeRoot] (`editorialSchemeFor` over
 * `editorialSeedArgb`). The ONLY colour change inside the
 * fence is that `withAmoledFloor()` is never applied — the
 * Design door's AMOLED-dark toggle keeps ruling the rest
 * of the app exactly as before.
 *
 * Under Nocturne this is a literal passthrough: the content
 * composes with no wrapper at all, byte-identical by
 * construction.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsM3Theme(
    design: DesignState,
    reduceMotion: Boolean,
    content: @Composable () -> Unit
) {
    if (design.design != AppDesign.EDITORIAL) {
        content()
        return
    }
    val context = LocalContext.current
    val dark = m3DarkTheme(design)
    // The Editorial root's own resolution, minus the floor:
    // the same seed, the same recipe, light and dark.
    val seed = remember(context, design.colourSource, design.seedArgb) {
        editorialSeedArgb(context, design)
    }
    val darkColors = remember(seed, design.colourStyle) {
        editorialSchemeFor(seed, dark = true, design.colourStyle)
    }
    val lightColors = remember(seed, design.colourStyle) {
        editorialSchemeFor(seed, dark = false, design.colourStyle)
    }
    val colors = if (dark) darkColors else lightColors
    // The root's exact motion rule: Standard under the
    // Standard/Reduced picks or the Reduce-motion gate,
    // Expressive otherwise.
    val motionScheme = if (
        design.motionChoice == M3MotionChoice.STANDARD ||
        design.motionChoice == M3MotionChoice.REDUCED ||
        reduceMotion
    ) {
        MotionScheme.standard()
    } else {
        MotionScheme.expressive()
    }
    // Re-provided from THIS wrapper's unfloored pair, exactly
    // as EditorialThemeRoot provides it from its own pair —
    // otherwise a settings screen reading LocalAppScheme
    // would still resolve text variants from the floored
    // Editorial schemes. LocalDesignState is deliberately
    // NOT re-provided: the design is still EDITORIAL, and
    // every settings screen's design branch must keep firing.
    val appScheme = remember(darkColors, lightColors) {
        editorialAppScheme(darkColors, lightColors)
    }
    CompositionLocalProvider(
        LocalAppScheme provides appScheme,
        LocalSelectionTint provides colors.primary
    ) {
        MaterialExpressiveTheme(
            colorScheme = colors,
            motionScheme = motionScheme,
            shapes = Shapes(),
            typography = Typography()
        ) {
            // The shell paints the Editorial surface behind
            // the NavHost; the fence paints its own
            // full-size background so no floored black can
            // show around a settings page.
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = colors.background
            ) {
                content()
            }
        }
    }
}
