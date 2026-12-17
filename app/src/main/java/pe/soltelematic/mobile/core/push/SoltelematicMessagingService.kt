package pe.soltelematic.mobile.core.push

import android.util.Log
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Etapa 1: mínimo. onNewToken vuelve a registrar el token en GPSWOX; onMessageReceived solo deja
 * constancia en el log (el canal y la notificación propia son la Etapa 2).
 *
 * Con la app en segundo plano o cerrada, un mensaje con bloque "notification" lo muestra el propio
 * sistema sin pasar por aquí; onMessageReceived solo se llama con la app en primer plano o para
 * mensajes de solo datos.
 */
class SoltelematicMessagingService : FirebaseMessagingService(), KoinComponent {

    private val registrar: PushTokenRegistrar by inject()

    override fun onNewToken(token: String) {
        registrar.registerInBackground(token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        // Sin el contenido: solo qué trae, para comprobar que llega.
        Log.i(
            PUSH_LOG_TAG,
            "Push recibido: notification=${message.notification != null}, claves de datos=${message.data.keys.sorted()}"
        )
    }
}
