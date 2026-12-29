package app.xreader.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Standard Material 3 window-width size classes matching
 * M3Shell's 840.dp navigation-rail breakpoint. Pure helper
 * functions are unit-tested without Compose/Android.
 */
enum class AdaptiveLayoutTier { COMPACT, MEDIUM, EXPANDED }

fun adaptiveLayoutTierFor(widthDp: Int): AdaptiveLayoutTier = when {
    widthDp < 600 -> AdaptiveLayoutTier.COMPACT
    widthDp < 840 -> AdaptiveLayoutTier.MEDIUM
    else -> AdaptiveLayoutTier.EXPANDED
}

@Composable
fun rememberAdaptiveLayoutTier(): AdaptiveLayoutTier {
    val widthDp = LocalConfiguration.current.screenWidthDp
    return remember(widthDp) { adaptiveLayoutTierFor(widthDp) }
}

/**
 * Centers content and caps reading/settings width on tablets
 * and foldables so rows never stretch awkwardly across wide
 * viewports.
 */
@Composable
fun M3AdaptiveContainer(
    modifier: Modifier = Modifier,
    maxWidth: Dp = 840.dp,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = maxWidth)
        ) {
            content()
        }
    }
}

/**
 * Material 3 Expressive grouped settings card:
 * `surfaceContainerLow`, `24.dp` rounded corners, zero drop
 * shadow, optional section title rendered outside or inside.
 */
@Composable
fun M3SettingsGroupCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 0.dp
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            content = content
        )
    }
}

@Composable
fun M3SettingsGroupDivider(
    modifier: Modifier = Modifier,
    horizontalInset: Dp = 16.dp
) {
    HorizontalDivider(
        modifier = modifier.padding(horizontal = horizontalInset),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    )
}

/**
 * Clean Material 3 slider row with a tonal value pill badge
 * so numeric settings stay scannable on every theme and size.
 */
@Composable
fun M3SliderWithBadge(
    label: String,
    value: Float,
    valueText: String,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (!supportingText.isNullOrBlank()) {
                    Text(
                        text = supportingText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.secondaryContainer
            ) {
                Text(
                    text = valueText,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            steps = steps,
            onValueChangeFinished = onValueChangeFinished,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/**
 * Pure policy for [M3AdaptiveChoicePicker]: compact choices
 * (2–3 options whose labels are all <= 12 chars) stay in a
 * single-row `SingleChoiceSegmentedButtonRow`; wider or longer
 * sets wrap naturally as Material 3 `FilterChip`s so labels
 * never truncate with `...` on phones.
 */
fun useSegmentedChoiceRow(labels: List<String>): Boolean = when (labels.size) {
    2 -> labels.all { it.length <= 11 }
    3 -> labels.all { it.length <= 9 }
    else -> false
}

/**
 * Adaptive single-choice control for Material 3 Expressive:
 * zero label truncation on phones and clean density on tablets.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> M3AdaptiveChoicePicker(
    label: String,
    options: List<Pair<T, String>>,
    selected: T,
    onPick: (T) -> Unit,
    modifier: Modifier = Modifier,
    supportingText: String? = null
) {
    val useSegmented = remember(options) {
        useSegmentedChoiceRow(options.map { it.second })
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (!supportingText.isNullOrBlank()) {
                Text(
                    text = supportingText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (useSegmented) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                options.forEachIndexed { index, (value, text) ->
                    val isSelected = value == selected
                    SegmentedButton(
                        selected = isSelected,
                        onClick = { onPick(value) },
                        modifier = Modifier.weight(1f),
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = options.size
                        ),
                        icon = {
                            SegmentedButtonDefaults.Icon(active = isSelected)
                        },
                        label = {
                            Text(
                                text = text,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                }
            }
        } else {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                options.forEach { (value, text) ->
                    val isSelected = value == selected
                    FilterChip(
                        selected = isSelected,
                        onClick = { onPick(value) },
                        shape = RoundedCornerShape(12.dp),
                        leadingIcon = if (isSelected) {
                            {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(FilterChipDefaults.IconSize)
                                )
                            }
                        } else {
                            null
                        },
                        label = {
                            Text(
                                text = text,
                                style = MaterialTheme.typography.labelLarge,
                                softWrap = true
                            )
                        }
                    )
                }
            }
        }
    }
}
