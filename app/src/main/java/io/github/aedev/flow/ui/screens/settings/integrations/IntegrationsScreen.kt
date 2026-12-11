package io.github.aedev.flow.ui.screens.settings.integrations

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.ThumbDownOffAlt
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.BuildConfig
import io.github.aedev.flow.R
import io.github.aedev.flow.data.auth.GoogleSyncMessage
import io.github.aedev.flow.ui.components.settings.SettingsDestination
import io.github.aedev.flow.ui.components.settings.SettingsPage
import io.github.aedev.flow.ui.components.settings.SettingsTarget
import io.github.aedev.flow.ui.components.settings.nav
import io.github.aedev.flow.ui.components.settings.switch
import io.github.aedev.flow.ui.screens.settings.index.DestinationIndex
import io.github.aedev.flow.ui.screens.settings.index.IntegrationsIndex

/**
 * The outside services Flow can talk to: SponsorBlock, DeArrow, the AiSList channel list, Return
 * YouTube Dislike and, in builds that include it, Discord Rich Presence. Each service's first row
 * is its own switch, and the rows that depend on it wait for it.
 */
@Composable
internal fun IntegrationsScreen(
    onBack: (() -> Unit)?,
    highlight: String?,
    onNavigate: (SettingsTarget) -> Unit,
    viewModel: IntegrationsViewModel = hiltViewModel(),
) {
    val sponsorBlock by viewModel.sponsorBlock.collectAsStateWithLifecycle()
    val submitButton by viewModel.submitButton.collectAsStateWithLifecycle()
    val userId by viewModel.userId.collectAsStateWithLifecycle()
    val segments by viewModel.segments.collectAsStateWithLifecycle()
    val skipButtonStyle by viewModel.skipButtonStyle.collectAsStateWithLifecycle()
    val deArrow by viewModel.deArrow.collectAsStateWithLifecycle()
    val deArrowRandomFrame by viewModel.deArrowRandomFrame.collectAsStateWithLifecycle()
    val deArrowThumbnailsOnly by viewModel.deArrowThumbnailsOnly.collectAsStateWithLifecycle()
    val discordState by viewModel.discordState.collectAsStateWithLifecycle()
    val googleAccount by viewModel.googleAccount.collectAsStateWithLifecycle()
    val aiListBlock by viewModel.aiListBlock.collectAsStateWithLifecycle()
    val aiListWarn by viewModel.aiListWarn.collectAsStateWithLifecycle()
    val aiListStatus by viewModel.aiListStatus.collectAsStateWithLifecycle()
    val aiMusic by viewModel.aiMusic.collectAsStateWithLifecycle()
    val aiListStatusText = aiListStatusText(isOn = aiListBlock || aiListWarn || aiMusic, status = aiListStatus)
    val aiListStatusTitle = stringResource(R.string.ai_list_status_title)
    val aiHidden by viewModel.aiHidden.collectAsStateWithLifecycle()
    val aiHiddenText = aiHiddenText(aiHidden, channelsOn = aiListBlock, musicOn = aiMusic)
    val aiListSource by viewModel.aiListSource.collectAsStateWithLifecycle()
    val aiReport by viewModel.aiReport.collectAsStateWithLifecycle()
    val aiReportName by viewModel.aiReportName.collectAsStateWithLifecycle()
    val aiListSourceInput by viewModel.aiListSourceInput.collectAsStateWithLifecycle()
    val aiListSourceLabel = if (aiListSource.isDefault) stringResource(R.string.ai_list_source_default) else aiListSource.host
    val aiReportNameLabel = aiReportName.ifBlank { stringResource(R.string.ai_report_name_unset) }
    val uriHandler = LocalUriHandler.current
    val appContext = LocalContext.current
    val loginIntent = remember(appContext) {
        android.content.Intent(appContext, io.github.aedev.flow.ui.screens.login.GoogleWebLoginActivity::class.java)
    }
    val snackbarHostState = remember { SnackbarHostState() }
    var dialog by rememberSaveable { mutableStateOf<IntegrationsDialog?>(null) }
    var colourCategory by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(viewModel) {
        viewModel.discordFailures.collect { snackbarHostState.showSnackbar(it) }
    }
    val syncResultFmt = stringResource(R.string.google_account_sync_result)
    val syncNothing = stringResource(R.string.google_account_sync_nothing)
    val syncFresh = stringResource(R.string.google_account_sync_fresh)
    val syncRefused = stringResource(R.string.google_account_sync_refused)
    LaunchedEffect(viewModel, syncResultFmt, syncNothing, syncFresh, syncRefused) {
        viewModel.googleSync.collect { message ->
            snackbarHostState.showSnackbar(
                when (message) {
                    is GoogleSyncMessage.Nothing -> syncNothing
                    is GoogleSyncMessage.SessionRefused -> syncRefused
                    is GoogleSyncMessage.Fresh -> syncFresh.format((message.ageMs / 60_000L).coerceAtLeast(1L))
                    is GoogleSyncMessage.Synced ->
                        syncResultFmt.format(message.channels, message.likedVideos, message.history, message.homeFeed)
                },
            )
        }
    }

    SettingsPage(
        title = stringResource(R.string.settings_integrations_title),
        onBack = onBack,
        highlight = highlight,
        snackbarHostState = snackbarHostState,
    ) {
        sponsorBlockSection(
            viewModel = viewModel,
            enabled = sponsorBlock,
            submitButton = submitButton,
            userId = userId,
            segments = segments,
            skipButtonStyle = skipButtonStyle,
            onPickSkipButtonStyle = { dialog = IntegrationsDialog.SKIP_BUTTON_STYLE },
            onEditUserId = { dialog = IntegrationsDialog.USER_ID },
            onPickColour = { colourCategory = it },
        )
        group(key = "integrations.scrobbling.group", header = R.string.scrobbling_title) {
            nav(
                DestinationIndex.entry(SettingsDestination.SCROBBLING),
                icon = Icons.Outlined.GraphicEq,
                onClick = { onNavigate(SettingsTarget(SettingsDestination.SCROBBLING)) },
            )
        }
        group(key = "integrations.dearrow.group", header = R.string.player_settings_dearrow) {
            switch(IntegrationsIndex.deArrow, viewModel.deArrow, viewModel::setDeArrow, icon = Icons.Outlined.AutoFixHigh)
            // With thumbnails only, a frame is the only fallback left, so the row reads on; the stored value is kept.
            switch(
                IntegrationsIndex.deArrowRandomFrame,
                checked = deArrowRandomFrame || deArrowThumbnailsOnly,
                onCheckedChange = viewModel::setDeArrowRandomFrame,
                enabled = deArrow && !deArrowThumbnailsOnly,
            )
            switch(
                IntegrationsIndex.deArrowThumbnailsOnly,
                viewModel.deArrowThumbnailsOnly,
                viewModel::setDeArrowThumbnailsOnly,
                enabled = deArrow,
            )
            switch(IntegrationsIndex.deArrowBadge, viewModel.deArrowBadge, viewModel::setDeArrowBadge, enabled = deArrow)
        }
        aiListSection(
            viewModel = viewModel,
            statusTitle = aiListStatusTitle,
            statusText = aiListStatusText,
            hiddenText = aiHiddenText,
            musicOn = aiMusic,
            sourceLabel = aiListSourceLabel,
            reportName = aiReportNameLabel,
            reportEnabled = aiReport,
            onOpenSource = { url -> runCatching { uriHandler.openUri(url) } },
            onEditServer = { dialog = IntegrationsDialog.AI_LIST_SOURCE },
            onEditReportName = { dialog = IntegrationsDialog.AI_REPORT_NAME },
            onOpenHidden = { dialog = IntegrationsDialog.AI_HIDDEN },
        )
        group(key = "integrations.dislikes.group", header = R.string.player_settings_rytd_title) {
            switch(IntegrationsIndex.dislikes, viewModel.dislikes, viewModel::setDislikes, icon = Icons.Outlined.ThumbDownOffAlt)
        }
        googleAccountSection(
            state = googleAccount,
            onSignIn = {
                // Primary route is Google's own sign-in page, as ytm-rs does it; the device code
                // stays for anyone who prefers approving on a second device.
                runCatching { appContext.startActivity(loginIntent) }
                    .onFailure { viewModel.signInGoogle() }
            },
            onCancel = viewModel::cancelGoogleSignIn,
            onSignOut = viewModel::signOutGoogle,
            onSwitchAccount = {
                runCatching {
                    appContext.startActivity(
                        android.content.Intent(appContext, io.github.aedev.flow.ui.screens.login.GoogleWebLoginActivity::class.java)
                            .putExtra(io.github.aedev.flow.ui.screens.login.GoogleWebLoginActivity.EXTRA_SWITCH, true),
                    )
                }
            },
            // Tapping the row is an explicit ask, so it always pulls instead of answering with the
            // freshness window: that window is for background syncs, not for the person in front of it.
            onSync = { viewModel.syncGoogleAccount(force = true) },
            onOpenVerification = { url -> runCatching { uriHandler.openUri(url) } },
        )
        if (BuildConfig.UPDATER_ENABLED) {
            discordSection(
                state = discordState,
                onEnabledChange = viewModel::setDiscordEnabled,
                onConnect = { dialog = IntegrationsDialog.DISCORD_RISK },
                onUnlink = viewModel::unlinkDiscord,
                onRetry = viewModel::retryDiscord,
                onCustomize = { onNavigate(SettingsTarget(SettingsDestination.DISCORD_PRESENCE)) },
            )
        }
    }

    IntegrationsDialogs(
        dialog = dialog,
        userId = userId,
        skipButtonStyle = skipButtonStyle,
        aiListSourceInput = aiListSourceInput,
        aiReportName = aiReportName,
        viewModel = viewModel,
        onDismiss = { dialog = null },
    )
    colourCategory?.let { category ->
        SegmentColourDialog(
            category = category,
            current = segments[category]?.colorArgb,
            onSelect = { viewModel.setSegmentColor(category, it) },
            onDismiss = { colourCategory = null },
        )
    }
}
