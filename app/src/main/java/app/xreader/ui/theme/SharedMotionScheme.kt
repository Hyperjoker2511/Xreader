package app.xreader.ui.theme

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MotionScheme
import app.xreader.core.motion.SpringMotionEngine
import app.xreader.core.motion.axisFadeSpec
import app.xreader.core.motion.fadeTween
import app.xreader.core.motion.progressTween
import app.xreader.core.motion.specFor
import app.xreader.core.motion.toSpec

/**
 * Code 139 (B12(ii)): the Material 3 family's component
 * MotionScheme, built FROM the app's single motion source
 * ([SpringMotionEngine] / MotionSpecs) instead of the stock
 * `MotionScheme.expressive()` / `MotionScheme.standard()`
 * token sets — so a Material 3 component (the rail's and
 * bar's selection indicators, switches, chips, menus…)
 * animates a given event on the SAME spec the rest of the
 * app uses for that event, in both faces. Before this, the
 * M3 face's components ran the library's own springs while
 * everything else in the app ran the engine's — the
 * component half of the motion delta the owner's phone
 * proof felt.
 *
 * The mapping, token by token:
 *  - default spatial → the engine's Spatial profile (nav
 *    travel, list placement, shared-axis travel — the app's
 *    one travel spring);
 *  - fast spatial → Spatial felt at Light mass (small
 *    elements run stiffer, the engine's own mass rule);
 *  - slow spatial → the Sheet profile (the heavy-surface
 *    spring — sheets and drawers already ride it);
 *  - effects → MotionSpecs' own fade tokens: fast =
 *    axisFadeSpec (160 ms), default = fadeTween (240 ms),
 *    slow = progressTween (300 ms, the progress curve).
 *
 * Governance (the owner's M3 motion choice keeps ruling
 * this face — no Nocturne choice is invented): EXPRESSIVE
 * takes the specs at face value; STANDARD takes the
 * default spatial at Heavy mass (softer, more damped —
 * the engine's calm register, k 236 / ζ 0.91, the same
 * numbers the nav indicator travels on). REDUCED (and the
 * Reduce-motion gate) does NOT come here at all — the
 * theme roots keep mapping it to the stock standard
 * scheme, exactly as before this build.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal fun sharedMotionScheme(expressive: Boolean): MotionScheme =
    object : MotionScheme {
        override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> =
            if (expressive) {
                SpringMotionEngine.Spatial.toSpec()
            } else {
                specFor(
                    SpringMotionEngine.Spatial,
                    SpringMotionEngine.MassClass.Heavy
                )
            }

        override fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> =
            specFor(
                SpringMotionEngine.Spatial,
                SpringMotionEngine.MassClass.Light
            )

        override fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> =
            SpringMotionEngine.Sheet.toSpec()

        override fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> =
            fadeTween()

        override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> =
            axisFadeSpec()

        override fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> =
            progressTween()
    }
