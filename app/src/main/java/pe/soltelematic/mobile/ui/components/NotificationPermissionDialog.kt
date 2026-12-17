package pe.soltelematic.mobile.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import pe.soltelematic.mobile.R
import pe.soltelematic.mobile.core.push.NotificationSystem

/**
 * Explicación breve antes del diálogo del sistema de POST_NOTIFICATIONS (Android 13+). La usan
 * Cuenta (al activar el interruptor) y la primera vez tras iniciar sesión (SoltelematicNavHost).
 */
@Composable
fun NotificationPermissionDialog(onContinue: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.push_permission_title)) },
        text = { Text(stringResource(R.string.push_permission_message)) },
        confirmButton = { TextButton(onClick = onContinue) { Text(stringResource(R.string.push_permission_continue)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.push_permission_not_now)) } }
    )
}

/** shouldShowRequestPermissionRationale de POST_NOTIFICATIONS; false fuera de una Activity o antes de Android 13. */
fun Context.shouldShowNotificationRationale(): Boolean {
    if (!NotificationSystem.permissionRequired) return false
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current.shouldShowRequestPermissionRationale(NotificationSystem.POST_NOTIFICATIONS_PERMISSION)
        current = current.baseContext
    }
    return false
}
