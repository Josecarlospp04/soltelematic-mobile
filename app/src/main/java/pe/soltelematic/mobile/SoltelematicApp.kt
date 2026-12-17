package pe.soltelematic.mobile

import android.app.Application
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.core.context.startKoin
import pe.soltelematic.mobile.core.push.AlertNotifier
import pe.soltelematic.mobile.core.push.PushSetup
import pe.soltelematic.mobile.core.push.PushTokenRegistrar
import pe.soltelematic.mobile.di.databaseModule
import pe.soltelematic.mobile.di.debugModule
import pe.soltelematic.mobile.di.mapModule
import pe.soltelematic.mobile.di.networkModule
import pe.soltelematic.mobile.di.pushModule
import pe.soltelematic.mobile.di.realtimeModule
import pe.soltelematic.mobile.di.repositoryModule
import pe.soltelematic.mobile.di.viewModelModule

class SoltelematicApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Antes de Koin: el registrador del token consulta el FirebaseApp ya inicializado. Sin las
        // claves FIREBASE_* la app sigue igual, solo sin push (ver core/push/FirebaseConfig.kt).
        val pushEnabled = PushSetup.initialize(this)
        // El canal debe existir antes de que llegue la primera alerta con la app cerrada (la dibuja
        // el sistema en ese canal, ver AndroidManifest default_notification_channel_id).
        if (pushEnabled) AlertNotifier.ensureChannel(this)
        val koinApplication = startKoin {
            if (BuildConfig.DEBUG) androidLogger()
            androidContext(this@SoltelematicApp)
            // debugModule sin condicional a propósito: no es un módulo que se salte en release,
            // es un módulo DISTINTO por variant (src/debug vs src/release, ver DebugModule.kt) --
            // en release resuelve al módulo vacío, no hay nada que gatear en tiempo de ejecución.
            modules(
                networkModule,
                databaseModule,
                mapModule,
                repositoryModule,
                viewModelModule,
                debugModule,
                realtimeModule,
                pushModule
            )
        }
        // Abrir la app con la sesión ya iniciada: vuelve a registrar el token (el registrador
        // comprueba la sesión). Al iniciar sesión lo hace LoginViewModel.
        if (pushEnabled) koinApplication.koin.get<PushTokenRegistrar>().registerInBackground()
    }
}
