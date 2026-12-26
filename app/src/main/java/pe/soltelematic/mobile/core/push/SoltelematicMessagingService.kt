package pe.soltelematic.mobile.core.push

import android.util.Log
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.time.Instant

/**
 * onNewToken vuelve a registrar el token en GPSWOX. onMessageReceived muestra nuestra propia
 * notificación y avisa a la lista de alertas.
 *
 * Con la app en segundo plano o cerrada, un mensaje con bloque "notification" (GPSWOX siempre lo
 * manda) lo dibuja el propio sistema con el canal, icono y color del Manifest, sin pasar por aquí;
 * onMessageReceived solo se llama con la app en primer plano o para mensajes de solo datos. Por eso
 * no hay notificaciones dobles.
 */
class SoltelematicMessagingService : FirebaseMessagingService(), KoinComponent {

    private val registrar: PushTokenRegistrar by inject()
    private val pushAlertBus: PushAlertBus by inject()

    override fun onNewToken(token: String) {
        registrar.registerInBackground(token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        // TEMPORAL (diagnóstico antes de la Etapa 4): solo NOMBRES de claves. Quitar antes del commit.
        Log.i(
            PUSH_LOG_TAG,
            "TEMP onMessageReceived: notification=${message.notification != null}, claves=${message.data.keys.sorted()}"
        )
        val sentAt = message.sentTime.takeIf { it > 0 }?.let(Instant::ofEpochMilli) ?: Instant.now()
        val alert = parsePushAlert(
            data = message.data,
            notificationTitle = message.notification?.title,
            notificationBody = message.notification?.body,
            sentAt = sentAt
        )
        if (alert == null) {
            Log.w(PUSH_LOG_TAG, "Push sin título ni texto: no se muestra (claves=${message.data.keys.sorted()})")
            return
        }
        val shown = AlertNotifier.show(applicationContext, alert)
        // Sin el contenido de la alerta: solo lo necesario para comprobar que llega y cómo se leyó.
        Log.i(
            PUSH_LOG_TAG,
            "Push recibido: evento=${alert.eventId}, tipo=${alert.type}, hora=${alert.timeSource} " +
                "(time=${message.data["time"]}, created_at=${message.data["created_at"]}), " +
                "notificación=${if (shown) "mostrada" else "no mostrada (notificaciones desactivadas)"}"
        )
        pushAlertBus.notifyArrival()
    }
}
