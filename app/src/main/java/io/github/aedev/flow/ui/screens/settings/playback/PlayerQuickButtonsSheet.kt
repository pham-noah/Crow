package io.github.aedev.flow.ui.screens.settings.playback

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.outlined.Hd
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.R
import io.github.aedev.flow.ui.components.shared.FlowReorderButtons
import io.github.aedev.flow.ui.components.shared.FlowSheetHeader
import io.github.aedev.flow.ui.components.shared.FlowSwitch
import io.github.aedev.flow.ui.components.shared.LocalDpadNavigation
import io.github.aedev.flow.ui.components.shared.ReorderHandle
import io.github.aedev.flow.ui.components.shared.rememberFlowSheetState
import io.github.aedev.flow.ui.theme.PlayerScrim
import io.github.aedev.flow.ui.theme.PlayerScrimAffordance
import io.github.aedev.flow.ui.theme.PlayerScrimContent
import io.github.aedev.flow.ui.components.videoplayer.controls.PlayerPillIconButton
import io.github.aedev.flow.ui.components.videoplayer.controls.PlayerQuickButton
import io.github.aedev.flow.ui.components.videoplayer.controls.PlayerQuickButtonOrder
import sh.calvin.reorderable.ReorderableColumn

private val RowPadding = 24.dp
private val RowVerticalPadding = 16.dp
private val IconSpacing = 16.dp
private val SheetBottomSpacing = 16.dp

/**
 * The pills in the player's quick row, in the order they appear there. Rows drag by their handle,
 * TalkBack users get Move up and Move down instead, and each pill can be switched off.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerQuickButtonsSheet(
    viewModel: PlaybackSettingsViewModel,
    onDismiss: () -> Unit,
) {
    val persisted by viewModel.quickButtons.collectAsStateWithLifecycle()
    var buttons by remember(persisted) { mutableStateOf(persisted) }
    val haptic = LocalHapticFeedback.current
    val moveUp = stringResource(R.string.move_up)
    val moveDown = stringResource(R.string.move_down)
    val isDefault =
        buttons.all { it.visible } && buttons.map { it.button } == PlayerQuickButtonOrder.DEFAULT

    fun move(
        from: Int,
        to: Int,
    ) {
        if (from == to || to !in buttons.indices) return
        buttons = buttons.toMutableList().apply { add(to, removeAt(from)) }
        viewModel.setQuickButtonOrder(buttons.map { it.button })
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberFlowSheetState(),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        FlowSheetHeader(
            title = stringResource(R.string.player_quick_buttons_title),
            subtitle = stringResource(R.string.player_quick_buttons_summary),
            onClose = onDismiss,
            showDragHandle = false,
            actions = {
                TextButton(onClick = viewModel::resetQuickButtons, enabled = !isDefault) {
                    Text(stringResource(R.string.reset))
                }
            },
        )
        QuickRowPreview(buttons = buttons.filter { it.visible }.map { it.button })
        ReorderableColumn(
            list = buttons,
            onSettle = ::move,
            onMove = { haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick) },
            modifier =
                Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(
                        PaddingValues(
                            bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + SheetBottomSpacing,
                        ),
                    ),
        ) { index, item, isDragging ->
            key(item.button.name) {
                ReorderableItem {
                    Surface(color = if (isDragging) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent) {
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = RowPadding)
                                    .semantics {
                                        customActions =
                                            buildList {
                                                if (index > 0) {
                                                    add(
                                                        CustomAccessibilityAction(moveUp) {
                                                            move(index, index - 1)
                                                            true
                                                        },
                                                    )
                                                }
                                                if (index < buttons.lastIndex) {
                                                    add(
                                                        CustomAccessibilityAction(moveDown) {
                                                            move(index, index + 1)
                                                            true
                                                        },
                                                    )
                                                }
                                            }
                                    },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (LocalDpadNavigation.current) {
                                FlowReorderButtons(
                                    onMoveUp = if (index > 0) ({ move(index, index - 1) }) else null,
                                    onMoveDown = if (index < buttons.lastIndex) ({ move(index, index + 1) }) else null,
                                )
                            } else {
                                Box(
                                    modifier =
                                        Modifier
                                            .size(LocalMinimumInteractiveComponentSize.current)
                                            .draggableHandle(),
                                    contentAlignment = Alignment.Center,
                                ) { ReorderHandle() }
                            }
                            Icon(
                                imageVector = item.button.icon,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = IconSpacing / 2, end = IconSpacing),
                            )
                            Text(
                                text = stringResource(item.button.label),
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f).padding(vertical = RowVerticalPadding),
                            )
                            FlowSwitch(
                                checked = item.visible,
                                onCheckedChange = { viewModel.setQuickButtonVisible(item.button, it) },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** The name a pill goes by in settings, the word its button shows when it carries one. */
@get:StringRes
internal val PlayerQuickButton.label: Int
    get() =
        when (this) {
            PlayerQuickButton.COMMENTS -> R.string.comments
            PlayerQuickButton.CAPTIONS -> R.string.captions
            PlayerQuickButton.CHAPTER -> R.string.chapters
            PlayerQuickButton.SPEED -> R.string.player_quick_button_speed
            PlayerQuickButton.QUALITY -> R.string.quality
        }

private val PlayerQuickButton.icon: ImageVector
    get() =
        when (this) {
            PlayerQuickButton.COMMENTS -> Icons.Outlined.ChatBubbleOutline
            PlayerQuickButton.CAPTIONS -> Icons.Outlined.ClosedCaption
            PlayerQuickButton.CHAPTER -> Icons.Outlined.ChevronRight
            PlayerQuickButton.SPEED -> Icons.Outlined.Speed
            PlayerQuickButton.QUALITY -> Icons.Outlined.Hd
        }

/**
 * The row as the player will draw it: the clock on the left, the pills in the chosen order on the
 * right, fullscreen on the edge. Hidden pills drop out and drags land here as they happen, so the
 * sheet shows the arrangement instead of describing it.
 */
@Composable
private fun QuickRowPreview(buttons: List<PlayerQuickButton>) {
    Surface(
        color = PlayerScrim,
        shape = RoundedCornerShape(16.dp),
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = RowPadding, vertical = 8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(12.dp),
        ) {
            PreviewLabelPill(text = "1:24 / 8:57")
            Spacer(modifier = Modifier.weight(1f))
            buttons.forEach { button ->
                when (button) {
                    PlayerQuickButton.COMMENTS ->
                        PlayerPillIconButton(
                            onClick = {},
                            icon = Icons.Outlined.ChatBubbleOutline,
                            contentDescription = null,
                            buttonSize = PreviewPillSize,
                            iconSize = PreviewIconSize,
                            contentColor = PlayerScrimContent,
                        )

                    PlayerQuickButton.CAPTIONS ->
                        PlayerPillIconButton(
                            onClick = {},
                            icon = Icons.Outlined.ClosedCaption,
                            contentDescription = null,
                            buttonSize = PreviewPillSize,
                            iconSize = PreviewIconSize,
                            contentColor = PlayerScrimContent,
                        )

                    PlayerQuickButton.CHAPTER -> PreviewLabelPill(text = "Chapter 2")

                    PlayerQuickButton.SPEED -> PreviewLabelPill(text = "1.5x")

                    PlayerQuickButton.QUALITY -> PreviewLabelPill(text = "1080p")
                }
            }
            PlayerPillIconButton(
                onClick = {},
                icon = Icons.Rounded.OpenInFull,
                contentDescription = null,
                buttonSize = PreviewPillSize,
                iconSize = PreviewIconSize,
                contentColor = PlayerScrimContent,
            )
        }
    }
}

@Composable
private fun PreviewLabelPill(text: String) {
    Surface(color = PlayerScrimAffordance, shape = CircleShape, modifier = Modifier.height(PreviewPillSize)) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = PlayerScrimContent,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}

private val PreviewPillSize = 32.dp
private val PreviewIconSize = 18.dp
