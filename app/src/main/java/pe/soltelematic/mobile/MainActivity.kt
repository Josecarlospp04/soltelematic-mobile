package pe.soltelematic.mobile

import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import pe.soltelematic.mobile.ui.navigation.SoltelematicNavHost
import pe.soltelematic.mobile.ui.theme.SOLTELEMATICTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        logPushIntentKeys("onCreate", intent) // TEMPORAL (diagnóstico antes de la Etapa 4)
        enableEdgeToEdge()
        setContent {
            SOLTELEMATICTheme {
                SoltelematicNavHost()
            }
        }
    }

    // TEMPORAL (diagnóstico antes de la Etapa 4): qué claves trae el intent al tocar una
    // notificación. Solo NOMBRES de claves, nunca valores. Quitar antes del commit.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        logPushIntentKeys("onNewIntent", intent)
    }

    private fun logPushIntentKeys(origin: String, intent: Intent?) {
        val keys = intent?.extras?.keySet()?.sorted().orEmpty()
        if (keys.isEmpty()) return
        Log.i("SoltelematicPush", "TEMP intent $origin: claves=$keys")
    }
}
