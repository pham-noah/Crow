package io.github.aedev.flow.ui.screens.settings.integrations

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.SwitchAccount
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import io.github.aedev.flow.R
import io.github.aedev.flow.data.auth.GoogleAccountState
import io.github.aedev.flow.ui.components.settings.SettingsListScope
import io.github.aedev.flow.ui.components.settings.notice
import io.github.aedev.flow.ui.components.shared.FlowLoadingIndicator
import io.github.aedev.flow.ui.components.shared.FlowNavRow

/**
 * Google account sign-in: the fork's own addition, so it sits apart from the services upstream
 * talks to. One row carries the whole state machine — signed out asks Google for a code, pending
 * shows the code and the URL to type it at, signed in shows the channel and offers to sign out.
 */
internal fun SettingsListScope.googleAccountSection(
    state: GoogleAccountState,
    onSignIn: () -> Unit,
    onCancel: () -> Unit,
    onSignOut: () -> Unit,
    onSwitchAccount: () -> Unit,
    onSync: () -> Unit,
    onOpenVerification: (String) -> Unit,
) {
    group(
        key = "integrations.googleAccount.group",
        header = R.string.google_account_title,
        footer = R.string.google_account_description,
    ) {
        row("integrations.googleAccount.status") { shape ->
            GoogleAccountRow(state = state, shape = shape, onSignIn = onSignIn, onCancel = onCancel, onSignOut = onSignOut)
        }
        if (state is GoogleAccountState.SignedIn) {
            // Signing in again is the only way to be a different person on Google's side, so the row
            // opens the account chooser: another account without signing this one out first.
            row("integrations.googleAccount.switch") { shape ->
                FlowNavRow(
                    title = stringResource(R.string.google_account_switch),
                    supportingText = stringResource(R.string.google_account_switch_body),
                    leadingIcon = Icons.Outlined.SwitchAccount,
                    showChevron = true,
                    onClick = onSwitchAccount,
                    shape = shape,
                )
            }
            row("integrations.googleAccount.sync") { shape ->
                FlowNavRow(
                    title = stringResource(R.string.google_account_sync_now),
                    supportingText = stringResource(R.string.google_account_sync_now_body),
                    leadingIcon = Icons.Outlined.Sync,
                    showChevron = true,
                    onClick = onSync,
                    shape = shape,
                )
            }
        }
        val pending = state as? GoogleAccountState.Pending
        if (pending != null) {
            row("integrations.googleAccount.open") { shape ->
                FlowNavRow(
                    title = stringResource(R.string.google_account_open_device_page, pending.code.verificationUrl.substringAfter("://")),
                    supportingText = stringResource(R.string.google_account_code_hint),
                    leadingIcon = Icons.Outlined.OpenInNew,
                    showChevron = true,
                    onClick = { onOpenVerification(pending.code.verificationUrl) },
                    shape = shape,
                )
            }
        }
    }
    notice(
        key = "integrations.googleAccount.privacy",
        title = { stringResource(R.string.google_account_privacy_title) },
        text = { stringResource(R.string.google_account_privacy_body) },
        icon = Icons.Outlined.Security,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun GoogleAccountRow(
    state: GoogleAccountState,
    shape: Shape,
    onSignIn: () -> Unit,
    onCancel: () -> Unit,
    onSignOut: () -> Unit,
) {
    SegmentedListItem(
        verticalAlignment = Alignment.CenterVertically,
        shapes = ListItemDefaults.shapes(shape = shape),
        colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        leadingContent = { Icon(Icons.Outlined.AccountCircle, contentDescription = null) },
        supportingContent = { Text(googleAccountStatusText(state)) },
        trailingContent = {
            when (state) {
                is GoogleAccountState.SignedIn -> TextButton(onClick = onSignOut) { Text(stringResource(R.string.google_account_sign_out)) }
                is GoogleAccountState.Pending -> TextButton(onClick = onCancel) { Text(stringResource(R.string.google_account_cancel)) }
                is GoogleAccountState.Failed, GoogleAccountState.SignedOut ->
                    TextButton(onClick = onSignIn) { Text(stringResource(R.string.google_account_sign_in)) }
            }
        },
    ) {
        Text(
            when {
                state is GoogleAccountState.Pending -> state.code.userCode
                state is GoogleAccountState.SignedIn && state.label != null -> state.label
                else -> stringResource(R.string.google_account_row)
            },
        )
    }
}

@Composable
private fun googleAccountStatusText(state: GoogleAccountState): String =
    when (state) {
        GoogleAccountState.SignedOut -> stringResource(R.string.google_account_signed_out)
        is GoogleAccountState.Pending -> stringResource(R.string.google_account_pending)
        is GoogleAccountState.SignedIn -> stringResource(R.string.google_account_signed_in)
        is GoogleAccountState.Failed -> stringResource(R.string.google_account_failed)
    }
