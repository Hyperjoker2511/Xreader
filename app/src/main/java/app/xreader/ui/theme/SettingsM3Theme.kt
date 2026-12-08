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
 * Fraunces), the true M3 scheme and the M3 shape scale —
 * while the rest of the face (Me, Profile, Library, …)
 * keeps the Editorial design exactly as it is, and
 * Nocturne keeps its own settings design untouched.
 *
 * Code 136 (2026-12-01): the AMOLED floor. 134 left the
 * floor out of the fence on purpose; the owner overruled
 * it the same morning — "All my app have AMOLED but
 * settings have another colors" and "All should change
 * if I try to change." The wrapper now builds its dark
 * scheme in the root's exact two steps, so the Design
 * door's AMOLED-dark toggle rules Settings exactly as it
 * rules the rest of the app: with it on, Settings pages
 * sit on the same pure black; with it off, they change
 * together with everything else.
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
 * `editorialSeedArgb`), and the dark scheme takes the
 * same `withAmoledFloor()` under the same condition
 * (`design.m3AmoledDark`) — the fence's schemes are the
 * root's schemes, so `LocalAppScheme` readers inside
 * Settings resolve exactly as the rest of the face does.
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
    // The Editorial root's own resolution: the same seed,
    // the same recipe, light and dark — and the same
    // two-step dark construction, floor included (code
    // 136: the owner's AMOLED ruling — see the KDoc).
    val seed = remember(context, design.colourSource, design.seedArgb) {
        editorialSeedArgb(context, design)
    }
    val resolvedDark = remember(seed, design.colourStyle) {
        editorialSchemeFor(seed, dark = true, design.colourStyle)
    }
    val darkColors = remember(resolvedDark, design.m3AmoledDark) {
        if (design.m3AmoledDark) {
            resolvedDark.withAmoledFloor()
        } else {
            resolvedDark
        }
    }
    val lightColors = remember(seed, design.colourStyle) {
        editorialSchemeFor(seed, dark = false, design.colourStyle)
    }
    val colors = if (dark) darkColors else lightColors
    // The root's exact motion rule (code 139, B12(ii)):
    // the shared-specs scheme under the Expressive pick
    // (face value) and the Standard pick (Heavy mass);
    // the stock standard scheme under the Reduced pick or
    // the Reduce-motion gate — EditorialThemeRoot's rule,
    // kept identical here so the fence never animates
    // differently from the face around it.
    val motionScheme = if (
        design.motionChoice == M3MotionChoice.REDUCED ||
        reduceMotion
    ) {
        MotionScheme.standard()
    } else {
        sharedMotionScheme(
            expressive = design.motionChoice ==
                M3MotionChoice.EXPRESSIVE
        )
    }
    // Re-provided from THIS wrapper's own pair, exactly
    // as EditorialThemeRoot provides it from its pair —
    // otherwise a settings screen reading LocalAppScheme
    // would still resolve text variants from the root's
    // schemes instead of the fence's. LocalDesignState is deliberately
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
            // full-size background — the same floored black
            // under AMOLED, so a settings page sits on
            // exactly the app's own ground.
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = colors.background
            ) {
                content()
            }
        }
    }
}
