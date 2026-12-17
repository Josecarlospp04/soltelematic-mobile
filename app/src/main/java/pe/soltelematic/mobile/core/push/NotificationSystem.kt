package pe.soltelematic.mobile.core.push

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/** Lectura del estado de las notificaciones en el teléfono y accesos directos a sus ajustes. */
object NotificationSystem {

    const val POST_NOTIFICATIONS_PERMISSION = Manifest.permission.POST_NOTIFICATIONS

    val permissionRequired: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    fun hasPermission(context: Context): Boolean =
        !permissionRequired ||
            ContextCompat.checkSelfPermission(context, POST_NOTIFICATIONS_PERMISSION) == PackageManager.PERMISSION_GRANTED

    fun read(context: Context): SystemNotificationState {
        val channel = context.getSystemService(NotificationManager::class.java).getNotificationChannel(ALERTS_CHANNEL_ID)
        return SystemNotificationState(
            pushAvailable = PushSetup.projectId(context) != null,
            permissionRequired = permissionRequired,
            permissionGranted = hasPermission(context),
            appNotificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled(),
            channelEnabled = channel == null || channel.importance != NotificationManager.IMPORTANCE_NONE
        )
    }

    /** Ajustes de notificaciones de la app (el interruptor general y la lista de canales). */
    fun appNotificationSettingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

    /** Ajustes del canal "Alertas de unidades": sonido, vibración, importancia. Crea el canal si falta. */
    fun channelSettingsIntent(context: Context): Intent {
        AlertNotifier.ensureChannel(context)
        return Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            .putExtra(Settings.EXTRA_CHANNEL_ID, ALERTS_CHANNEL_ID)
    }

    /** Ficha de la app en Ajustes: único camino cuando el permiso está denegado de forma permanente. */
    fun appDetailsSettingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
}
