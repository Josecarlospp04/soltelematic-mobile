package pe.soltelematic.mobile.core.push

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import pe.soltelematic.mobile.BuildConfig

internal const val PUSH_LOG_TAG = "SoltelematicPush"

/** Los cuatro valores de la app Android registrada en Firebase (local.properties -> BuildConfig). */
data class FirebaseConfig(
    val projectId: String,
    val senderId: String,
    val appId: String,
    val apiKey: String
)

/** null si falta alguno: la app funciona igual, sin push. */
fun firebaseConfigOrNull(projectId: String, senderId: String, appId: String, apiKey: String): FirebaseConfig? {
    if (listOf(projectId, senderId, appId, apiKey).any { it.isBlank() }) return null
    return FirebaseConfig(projectId.trim(), senderId.trim(), appId.trim(), apiKey.trim())
}

/**
 * Inicializa Firebase sin google-services.json ni el plugin google-services (que lo exigiría en el
 * repositorio): con FirebaseOptions armadas desde BuildConfig. Se llama una vez desde
 * SoltelematicApp.onCreate. Devuelve si el push quedó disponible.
 */
object PushSetup {

    fun initialize(context: Context): Boolean {
        if (FirebaseApp.getApps(context).isNotEmpty()) return true
        val config = firebaseConfigOrNull(
            projectId = BuildConfig.FIREBASE_PROJECT_ID,
            senderId = BuildConfig.FIREBASE_SENDER_ID,
            appId = BuildConfig.FIREBASE_APP_ID,
            apiKey = BuildConfig.FIREBASE_API_KEY
        )
        if (config == null) {
            Log.w(PUSH_LOG_TAG, "Push desactivado: faltan claves FIREBASE_* en local.properties")
            return false
        }
        return try {
            val options = FirebaseOptions.Builder()
                .setProjectId(config.projectId)
                .setGcmSenderId(config.senderId)
                .setApplicationId(config.appId)
                .setApiKey(config.apiKey)
                .build()
            FirebaseApp.initializeApp(context, options)
            true
        } catch (e: Exception) {
            // Valores mal copiados (p. ej. un appId con otro formato): sin push, nunca un cierre.
            Log.w(PUSH_LOG_TAG, "Push desactivado: Firebase no se pudo inicializar (${e.javaClass.simpleName})")
            false
        }
    }

    /** project_id del FirebaseApp ya inicializado; null si el push está desactivado. */
    fun projectId(context: Context): String? =
        FirebaseApp.getApps(context).firstOrNull()?.options?.projectId?.takeIf { it.isNotBlank() }
}
