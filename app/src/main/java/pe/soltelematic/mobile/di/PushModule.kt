package pe.soltelematic.mobile.di

import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.suspendCancellableCoroutine
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module
import pe.soltelematic.mobile.core.push.PUSH_LOG_TAG
import pe.soltelematic.mobile.core.push.PushAlertBus
import pe.soltelematic.mobile.core.push.PushSetup
import pe.soltelematic.mobile.core.push.PushTokenRegistrar
import pe.soltelematic.mobile.core.storage.TokenStorage
import kotlin.coroutines.resume

val pushModule = module {
    single { PushAlertBus() }
    single {
        val context = androidContext()
        PushTokenRegistrar(
            pushApi = get(),
            apiCallExecutor = get(),
            hasSession = { get<TokenStorage>().hasTokens() },
            projectId = { PushSetup.projectId(context) },
            currentToken = {
                if (FirebaseApp.getApps(context).isEmpty()) {
                    null
                } else {
                    suspendCancellableCoroutine { continuation ->
                        FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
                            continuation.resume(if (task.isSuccessful) task.result else null)
                        }
                    }
                }
            },
            // De la app: el registro no se corta al salir de Login ni al cerrar una pantalla.
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
            log = { Log.i(PUSH_LOG_TAG, it) }
        )
    }
}
