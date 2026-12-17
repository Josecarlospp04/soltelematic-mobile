package pe.soltelematic.mobile.ui.navigation

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import pe.soltelematic.mobile.core.push.NotificationSystem
import pe.soltelematic.mobile.core.push.PushSettingsController
import pe.soltelematic.mobile.ui.components.NotificationPermissionDialog

/**
 * Android 13+, una sola vez por instalación y ya con sesión: explicación breve y el diálogo del
 * sistema de POST_NOTIFICATIONS. Se marca como mostrado tanto si continúa como si dice "Ahora no";
 * si rechaza, no se insiste: queda el interruptor de Cuenta. También aparece a quien actualiza la
 * app con la sesión ya iniciada, que es lo que se busca (nunca se le pidió).
 */
@Composable
fun FirstNotificationPermissionPrompt(pushSettings: PushSettingsController = koinInject()) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var visible by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        scope.launch { pushSettings.onPermissionResult(granted) }
    }

    LaunchedEffect(Unit) {
        visible = pushSettings.shouldShowFirstPrompt(NotificationSystem.read(context))
    }

    if (visible) {
        NotificationPermissionDialog(
            onContinue = {
                visible = false
                scope.launch { pushSettings.markFirstPromptShown() }
                launcher.launch(NotificationSystem.POST_NOTIFICATIONS_PERMISSION)
            },
            onDismiss = {
                visible = false
                scope.launch { pushSettings.markFirstPromptShown() }
            }
        )
    }
}
