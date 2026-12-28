package com.droidspaces.app.ui.component

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.droidspaces.app.R

/**
 * Asks for [permission] and, when the user says no, explains why. Allow asks again while Android
 * still shows the prompt. After "don't ask again" the prompt returns denied without appearing, so
 * Allow opens [settingsIntent] instead. Call the returned function with a callback that gets the
 * outcome: true once granted, false when the user walks away or is sent to Settings.
 */
@Composable
fun rememberPermissionRequest(
    permission: String,
    title: String,
    rationale: String,
    settingsIntent: Intent,
    @StringRes dismissLabel: Int = R.string.not_now,
): ((Boolean) -> Unit) -> Unit {
    val context = LocalContext.current
    val activity = context as? Activity
    var showRationale by remember { mutableStateOf(false) }
    var onResult by remember { mutableStateOf<(Boolean) -> Unit>({}) }
    // Android answers a second request with "no" at once while its prompt for the first is on the
    // way, so a double tap would put the reason over a page that the first answer already opened
    var asking by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        asking = false
        // A page built anew under the prompt asks again and hears "no" at once, before the real answer
        showRationale = !granted
        if (granted) onResult(true)
    }

    if (showRationale) {
        val dismiss = {
            showRationale = false
            onResult(false)
        }
        DsDialog(
            onDismiss = dismiss,
            footer = {
                DialogFooterRow(
                    dismissLabel = context.getString(dismissLabel),
                    confirmLabel = context.getString(R.string.allow),
                    onDismiss = dismiss,
                    onConfirm = {
                        showRationale = false
                        if (activity?.shouldShowRequestPermissionRationale(permission) == true) {
                            asking = true
                            launcher.launch(permission)
                        } else {
                            context.startActivity(settingsIntent)
                            onResult(false)
                        }
                    }
                )
            }
        ) {
            Text(text = title, style = MaterialTheme.typography.titleLarge)
            Text(
                text = rationale,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    return request@{ callback ->
        if (asking) return@request
        onResult = callback
        when {
            ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED -> callback(true)
            activity?.shouldShowRequestPermissionRationale(permission) == true -> showRationale = true
            else -> {
                asking = true
                launcher.launch(permission)
            }
        }
    }
}

/**
 * Asks for the notification a terminal's or a console's session needs, before that session starts.
 * Samsung's SecFgsManagerController suppresses the notification of an app without the permission,
 * then kills TerminalSessionService, and its binder cycles between null and not null in a crash
 * loop. So there is no session without it: the callback gets false after Cancel and on the way
 * through Settings, and the page closes.
 */
@Composable
fun rememberSessionNotificationRequest(): ((Boolean) -> Unit) -> Unit =
    rememberNotificationRequest(R.string.notification_permission_rationale)

/**
 * Asks for the notification a long operation needs, at the first step on the way to it: before a
 * save dialog, a size, or the page that starts it. Samsung ends the operation's service when the
 * app may not show one, the wake lock goes with it, and the work stops halfway with the screen off.
 * So there is no going on without it: call the returned function with what comes next, and that
 * runs only once the permission is there. Cancel leaves everything as it was, and so does the way
 * through Settings, after which the user taps again.
 */
@Composable
fun rememberOperationNotificationGate(): (() -> Unit) -> Unit {
    val request = rememberNotificationRequest(R.string.operation_notification_rationale)
    return { next -> request { granted -> if (granted) next() } }
}

@Composable
private fun rememberNotificationRequest(@StringRes rationale: Int): ((Boolean) -> Unit) -> Unit {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return { it(true) }
    val context = LocalContext.current
    return rememberPermissionRequest(
        permission = android.Manifest.permission.POST_NOTIFICATIONS,
        title = context.getString(R.string.notification_permission_title),
        rationale = context.getString(rationale),
        settingsIntent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
        dismissLabel = R.string.cancel
    )
}
