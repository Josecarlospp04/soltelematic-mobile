package pe.soltelematic.mobile.core.push

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import pe.soltelematic.mobile.MainActivity
import pe.soltelematic.mobile.R
import java.time.Instant

/**
 * Id del canal "Alertas de unidades". El mismo valor va en el Manifest como
 * default_notification_channel_id: con la app en segundo plano o cerrada el mensaje lo dibuja el
 * sistema (el servidor siempre manda bloque "notification") y usa este canal, salvo que el servidor
 * mande otro channel_id que exista en la app (FCM_CHANNEL_ID en el .env de GPSWOX). Si manda uno que
 * no existe, Firebase cae también en este. No cambiar: el usuario pierde sus ajustes del canal.
 */
const val ALERTS_CHANNEL_ID = "alertas_unidades"

private const val ALERTS_GROUP_KEY = "pe.soltelematic.mobile.ALERTAS"
private const val SUMMARY_NOTIFICATION_ID = 0
private const val ALERT_TAG = "alerta"

/** Extras del intent al tocar la notificación (los usa la Etapa 4 para abrir la alerta en el mapa). */
const val EXTRA_PUSH_EVENT_ID = "pe.soltelematic.mobile.push.EVENT_ID"
const val EXTRA_PUSH_DEVICE_ID = "pe.soltelematic.mobile.push.DEVICE_ID"

object AlertNotifier {

    /** Idempotente: crear un canal que ya existe solo actualiza nombre y descripción. */
    fun ensureChannel(context: Context) {
        val channel = NotificationChannel(
            ALERTS_CHANNEL_ID,
            context.getString(R.string.push_channel_alerts_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.push_channel_alerts_description)
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            enableVibration(true)
            enableLights(true)
            lightColor = ContextCompat.getColor(context, R.color.brand_accent)
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    /**
     * Notificación propia (app en primer plano o mensaje solo de datos). Devuelve false si no se
     * pudo mostrar (notificaciones desactivadas o, en Android 13+, sin el permiso: eso es la Etapa 3).
     */
    fun show(context: Context, alert: PushAlert, now: Instant = Instant.now()): Boolean {
        val manager = NotificationManagerCompat.from(context)
        if (!canPost(context, manager)) return false
        ensureChannel(context)

        val id = alert.notificationId()
        val color = ContextCompat.getColor(context, R.color.brand_accent)
        val notification = NotificationCompat.Builder(context, ALERTS_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_alert)
            .setColor(color)
            .setContentTitle(alert.title)
            .setContentText(alert.body.lineSequence().firstOrNull().orEmpty())
            .setStyle(NotificationCompat.BigTextStyle().bigText(alert.body))
            // Día y hora del evento siempre a la vista (el "when" del sistema solo da la hora hoy).
            .setSubText(pushAlertWhenText(alert.occurredAt, now))
            .setWhen(alert.occurredAt.toEpochMilli())
            .setShowWhen(true)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setPriority(NotificationCompat.PRIORITY_HIGH) // Android 7 y anteriores no usan canales.
            .setAutoCancel(true)
            .setGroup(ALERTS_GROUP_KEY)
            .setContentIntent(openAppIntent(context, alert, id))
            .build()

        try {
            manager.notify(ALERT_TAG, id, notification)
            val activeAlerts = manager.activeNotifications.count {
                it.tag == ALERT_TAG && it.notification.group == ALERTS_GROUP_KEY
            }
            if (shouldPostGroupSummary(activeAlerts)) postSummary(context, manager, color, activeAlerts)
        } catch (e: SecurityException) {
            // Permiso retirado entre la comprobación y el notify.
            return false
        }
        return true
    }

    private fun postSummary(context: Context, manager: NotificationManagerCompat, color: Int, count: Int) {
        val text = context.resources.getQuantityString(R.plurals.push_alerts_summary, count, count)
        val summary = NotificationCompat.Builder(context, ALERTS_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_alert)
            .setColor(color)
            .setContentTitle(text)
            .setStyle(NotificationCompat.InboxStyle().setSummaryText(text))
            .setGroup(ALERTS_GROUP_KEY)
            .setGroupSummary(true)
            // Solo suena la alerta nueva, no el resumen cada vez que se actualiza.
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent(context, alert = null, requestCode = SUMMARY_NOTIFICATION_ID))
            .build()
        try {
            manager.notify(ALERT_TAG, SUMMARY_NOTIFICATION_ID, summary)
        } catch (_: SecurityException) {
        }
    }

    private fun canPost(context: Context, manager: NotificationManagerCompat): Boolean {
        if (!manager.areNotificationsEnabled()) return false
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }

    /** Abre la app (o la trae al frente). Abrir la alerta en el mapa es la Etapa 4. */
    private fun openAppIntent(context: Context, alert: PushAlert?, requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            alert?.eventId?.let { putExtra(EXTRA_PUSH_EVENT_ID, it) }
            alert?.deviceId?.let { putExtra(EXTRA_PUSH_DEVICE_ID, it) }
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
