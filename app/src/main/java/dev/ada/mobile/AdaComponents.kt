package dev.ada.mobile

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal val AdaEaseOut = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)
internal val AdaEaseEnter = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

internal enum class AdaStatusTone { NEUTRAL, POSITIVE, WARNING, ERROR }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AdaSectionCard(
    title: String,
    modifier: Modifier = Modifier,
    badge: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = title,
                    modifier = Modifier.align(Alignment.CenterVertically).semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall,
                )
                if (badge != null) Box(Modifier.align(Alignment.CenterVertically)) { badge() }
            }
            content()
        }
    }
}

@Composable
internal fun AdaStatusPill(
    label: String,
    tone: AdaStatusTone,
    modifier: Modifier = Modifier,
) {
    val targetContainer = when (tone) {
        AdaStatusTone.NEUTRAL -> MaterialTheme.colorScheme.surfaceContainerHigh
        AdaStatusTone.POSITIVE -> MaterialTheme.colorScheme.tertiaryContainer
        AdaStatusTone.WARNING -> MaterialTheme.colorScheme.secondaryContainer
        AdaStatusTone.ERROR -> MaterialTheme.colorScheme.errorContainer
    }
    val targetContent = when (tone) {
        AdaStatusTone.NEUTRAL -> MaterialTheme.colorScheme.onSurfaceVariant
        AdaStatusTone.POSITIVE -> MaterialTheme.colorScheme.onTertiaryContainer
        AdaStatusTone.WARNING -> MaterialTheme.colorScheme.primary
        AdaStatusTone.ERROR -> MaterialTheme.colorScheme.onErrorContainer
    }
    val targetDot = when (tone) {
        AdaStatusTone.NEUTRAL -> MaterialTheme.colorScheme.onSurfaceVariant
        AdaStatusTone.POSITIVE -> MaterialTheme.colorScheme.tertiary
        AdaStatusTone.WARNING -> MaterialTheme.colorScheme.primary
        AdaStatusTone.ERROR -> MaterialTheme.colorScheme.error
    }
    val container by animateColorAsState(targetContainer, tween(150, easing = AdaEaseOut), label = "PillContainer")
    val content by animateColorAsState(targetContent, tween(150, easing = AdaEaseOut), label = "PillContent")
    val dot by animateColorAsState(targetDot, tween(150, easing = AdaEaseOut), label = "PillDot")

    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = container,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(7.dp).background(dot, CircleShape))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun AdaPrimaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 48.dp),
        shape = MaterialTheme.shapes.medium,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        content = content,
    )
}

@Composable
internal fun AdaSecondaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 48.dp),
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(
            1.dp,
            if (enabled) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.outlineVariant,
        ),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        content = content,
    )
}
