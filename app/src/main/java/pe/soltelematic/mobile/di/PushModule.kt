package pe.soltelematic.mobile.di

import android.util.Log
import androidx.core.app.NotificationManagerCompat
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.suspendCancellableCoroutine
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.binds
import org.koin.dsl.module
import pe.soltelematic.mobile.core.navigation.PushTapBus
import pe.soltelematic.mobile.core.push.PUSH_LOG_TAG
import pe.soltelematic.mobile.core.push.NotificationSystem
import pe.soltelematic.mobile.core.push.PushAlertBus
import pe.soltelematic.mobile.core.push.PushAlertsCleanup
import pe.soltelematic.mobile.core.session.AlertsCleanup
import pe.soltelematic.mobile.core.push.PushSettingsController
import pe.soltelematic.mobile.core.push.PushSettingsDataStore
import pe.soltelematic.mobile.core.push.PushSettingsStore
import pe.soltelematic.mobile.core.push.PushTokenRegistration
import pe.soltelematic.mobile.core.session.PushSessionCleanup
import pe.soltelematic.mobile.core.push.PushSetup
import pe.soltelematic.mobile.core.push.PushTokenRegistrar
import pe.soltelematic.mobile.core.storage.TokenStorage
import kotlin.coroutines.resume

val pushModule = module {
    single { PushAlertBus() }
    single { PushTapBus(hasSession = { get<TokenStorage>().hasTokens() }) }
    single<AlertsCleanup> {
        val context = androidContext()
        PushAlertsCleanup({ NotificationManagerCompat.from(context).cancelAll() }, get(), get())
    }
    single<PushSettingsStore> { PushSettingsDataStore(androidContext()) }
    single { PushSettingsController(get(), get()) }
    // Koin no resuelve una interfaz por la clase que la implementa: sin binds, pedir
    // PushTokenRegistration (PushSettingsController) o PushSessionCleanup fallaba al arrancar con
    // NoDefinitionFoundException (cierre de la app, Etapa 3). Lo vigila KoinModulesTest.
    single {
        val context = androidContext()
        PushTokenRegistrar(
            pushApi = get(),
            apiCallExecutor = get(),
            settings = get(),
            hasSession = { get<TokenStorage>().hasTokens() },
            userId = { get<TokenStorage>().getUserId() },
            projectId = { PushSetup.projectId(context) },
            hasNotificationPermission = { NotificationSystem.hasPermission(context) },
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
            deleteDeviceToken = {
                if (FirebaseApp.getApps(context).isEmpty()) {
                    false
                } else {
                    suspendCancellableCoroutine { continuation ->
                        FirebaseMessaging.getInstance().deleteToken().addOnCompleteListener { task ->
                            continuation.resume(task.isSuccessful)
                        }
                    }
                }
            },
            // De la app: el registro no se corta al salir de Login ni al cerrar una pantalla.
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
            log = { Log.i(PUSH_LOG_TAG, it) }
        )
    } binds arrayOf(PushTokenRegistration::class, PushSessionCleanup::class)
}
