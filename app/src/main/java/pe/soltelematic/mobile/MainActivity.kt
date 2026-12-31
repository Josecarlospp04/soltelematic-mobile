package pe.soltelematic.mobile

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import org.koin.android.ext.android.inject
import pe.soltelematic.mobile.core.navigation.PushTapBus
import pe.soltelematic.mobile.core.push.isNewPushIntent
import pe.soltelematic.mobile.core.push.parsePushTap
import pe.soltelematic.mobile.ui.navigation.SoltelematicNavHost
import pe.soltelematic.mobile.ui.theme.SOLTELEMATICTheme
import java.time.Instant

class MainActivity : ComponentActivity() {

    private val pushTapBus: PushTapBus by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        readPushTap(intent, restored = savedInstanceState != null)
        enableEdgeToEdge()
        setContent {
            SOLTELEMATICTheme {
                SoltelematicNavHost()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readPushTap(intent, restored = false)
    }

    private fun readPushTap(intent: Intent, restored: Boolean) {
        if (!isNewPushIntent(restored, intent.flags)) return
        val bundle = intent.extras ?: return
        // Firebase mezcla tipos (google.sent_time es Long): todo a texto, como el bloque "data".
        @Suppress("DEPRECATION")
        val extras = bundle.keySet()
            .mapNotNull { key -> bundle.get(key)?.let { key to it.toString() } }
            .toMap()
        parsePushTap(extras, Instant.now())?.let(pushTapBus::post)
    }
}
