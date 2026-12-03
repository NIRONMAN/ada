package dev.ada.mobile

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties

private val Suggestions = listOf(
    "Flashlight" to "Turn on the flashlight.",
    "Timer" to "Set a timer for 5 minutes.",
    "Alarm" to "Set an alarm for 7 AM tomorrow.",
    "Reminder" to "Help me set a reminder.",
    "Camera" to "Open the camera.",
    "Ada alert" to "Turn on Ada notifications.",
)

private val PillSpacing = 8.dp
private val PanelBottom = 12.dp

private object AboveActionButton : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val x = if (layoutDirection == LayoutDirection.Ltr) anchorBounds.left
            else anchorBounds.right - popupContentSize.width
        return IntOffset(
            x.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)),
            (anchorBounds.top - popupContentSize.height).coerceAtLeast(0),
        )
    }
}

@Composable
internal fun ActionSuggestions(
    enabled: Boolean,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val visibility = remember { MutableTransitionState(false) }
    val transition = rememberTransition(visibility, label = "Action suggestions")
    val rotation by transition.animateFloat(
        transitionSpec = { tween(190) },
        label = "Action button rotation",
    ) { if (it) 45f else 0f }
    val expanded = visibility.targetState
    var anchorTop by remember { mutableFloatStateOf(0f) }
    val density = LocalDensity.current
    val availableHeight = with(density) { anchorTop.coerceAtLeast(0f).toDp() }
    val pillHeight = with(density) { maxOf(36.dp, 20.sp.toDp() + 8.dp) }
    val rowHeight = pillHeight + 4.dp

    Box(modifier.onGloballyPositioned { anchorTop = it.positionInWindow().y }) {
        FilledTonalIconButton(
            onClick = { visibility.targetState = !expanded },
            enabled = enabled,
            modifier = Modifier.semantics {
                stateDescription = if (expanded) "Expanded" else "Collapsed"
            },
        ) {
            Icon(
                painterResource(R.drawable.ic_add),
                contentDescription = if (expanded) "Hide action suggestions" else "Show action suggestions",
                modifier = Modifier.rotate(rotation),
            )
        }

        if (expanded || visibility.currentState || !visibility.isIdle) {
            Popup(
                popupPositionProvider = AboveActionButton,
                onDismissRequest = { visibility.targetState = false },
                properties = PopupProperties(focusable = expanded),
            ) {
                Column(
                    modifier = Modifier.heightIn(max = availableHeight).verticalScroll(rememberScrollState())
                        .pointerInput(Unit) { detectTapGestures { visibility.targetState = false } }
                        .padding(start = 4.dp, end = 12.dp, bottom = PanelBottom),
                    verticalArrangement = Arrangement.spacedBy(PillSpacing),
                ) {
                    Suggestions.forEachIndexed { index, (label, prompt) ->
                        val progress by transition.animateFloat(
                            transitionSpec = {
                                if (targetState) {
                                    tween(320, delayMillis = index * 42, easing = LinearEasing)
                                } else {
                                    tween(255, delayMillis = (Suggestions.lastIndex - index) * 27, easing = LinearEasing)
                                }
                            },
                            label = label,
                        ) { if (it) 1f else 0f }
                        val rise = (rowHeight + PillSpacing) * (Suggestions.lastIndex - index) +
                            rowHeight / 2 + PanelBottom
                        SuggestionPill(
                            label = label,
                            progress = progress,
                            rise = rise,
                            height = pillHeight,
                            enabled = enabled && expanded && progress > 0.74f,
                        ) {
                            visibility.targetState = false
                            onSelect(prompt)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SuggestionPill(
    label: String,
    progress: Float,
    rise: Dp,
    height: Dp,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val travel = FastOutSlowInEasing.transform((progress / 0.66f).coerceIn(0f, 1f))
    val reveal = ((progress - 0.52f) / 0.48f).coerceIn(0f, 1f)
    val origin = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 0f else 1f

    Box(Modifier.height(height + 4.dp), contentAlignment = Alignment.CenterStart) {
        Box(
            Modifier.padding(start = 14.dp).size(12.dp)
                .graphicsLayer {
                    translationY = (1f - travel) * rise.toPx()
                    alpha = (progress * 9f).coerceIn(0f, 1f) * (1f - reveal)
                }
                .background(MaterialTheme.colorScheme.primary, CircleShape),
        )
        Surface(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier.height(height).graphicsLayer {
                alpha = reveal
                transformOrigin = TransformOrigin(origin, 0.5f)
                scaleX = 0.18f + 0.82f * reveal
                scaleY = 0.32f + 0.68f * reveal
            },
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.primary,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Box(Modifier.padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                Text(label, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
