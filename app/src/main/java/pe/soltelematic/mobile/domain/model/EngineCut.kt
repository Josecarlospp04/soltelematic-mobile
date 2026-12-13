package pe.soltelematic.mobile.domain.model

import java.text.Normalizer
import pe.soltelematic.mobile.core.format.normalizeSpeedUnit
import java.util.Locale
import kotlin.math.floor

/**
 * Apagado de motor: comandos que cortan el motor o activan una salida de bloqueo. Port de iOS
 * (Domain/Model/EngineCut.swift): llevan DOBLE confirmación y NUNCA se impide su envío. En caso de
 * robo el cliente debe poder cortar el motor aunque la unidad se mueva (decisión de SOLTELEMATIC,
 * no la de GPSWOX); el aviso solo informa.
 *
 * Ante la duda se considera corte: una confirmación de más molesta, una de menos puede causar un
 * accidente.
 */

/** Mira lo que de verdad se va a enviar (values), también si se escribió a mano en un texto libre. */
fun DeviceCommand.cutsEngine(values: Map<String, String>): Boolean {
    // 1. Tipo propio del protocolo: no depende del título ni del idioma.
    when (type.lowercase(Locale.ROOT)) {
        "enginestop" -> return true
        "engineresume" -> return false
        "outputcontrol" -> {
            val data = (values["data"] ?: "1").trim().lowercase(Locale.ROOT)
            return data !in setOf("", "0", "off", "false")
        }
    }
    // 2. Contenido, se llame como se llame la plantilla.
    if (attributes.any { EngineCut.activatesOutput(values[it.name].orEmpty()) }) return true
    // 3. Título, por si el contenido usa una orden que no conocemos. En el texto libre no dice nada.
    return !isRawCommand && EngineCut.titleMeansCut(title)
}

/** "Comando personalizado: setdigout 1": título y valores no vacíos, como en iOS (Confirmation.summary). */
fun DeviceCommand.summary(values: Map<String, String>): String {
    val texts = attributes.mapNotNull { values[it.name] }.filter { it.isNotEmpty() }
    return if (texts.isEmpty()) title else "$title: ${texts.joinToString(", ")}"
}

object EngineCut {

    // Teltonika: "setdigout 1", "setdigout ?1", "setdigout 10 60"... Solo es inofensivo si todo lo que
    // sigue es 0 (apagar) o ? (no tocar).
    private val SETDIGOUT = Regex("setdigout([^;\\r\\n]*)", RegexOption.IGNORE_CASE)
    // Concox/Jimi: RELAY,1# y DYD# (su reanudar es RELAY,0# y HFYD#).
    private val RELAY_ON = Regex("\\brelay\\s*,\\s*1", RegexOption.IGNORE_CASE)
    private val DYD = Regex("\\bdyd\\b", RegexOption.IGNORE_CASE)

    fun activatesOutput(text: String): Boolean {
        val setdigoutOn = SETDIGOUT.findAll(text).any { match -> !match.groupValues[1].all { it in "0?, \t" } }
        return setdigoutOn || RELAY_ON.containsMatchIn(text) || DYD.containsMatchIn(text)
    }

    fun titleMeansCut(title: String): Boolean {
        val text = Normalizer.normalize(title, Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .lowercase(Locale.ROOT)
        fun has(words: List<String>) = words.any { it in text }
        if (has(listOf("reanud", "desbloq", "restaur", "restablec", "resume", "unblock", "puerta"))) return false
        if (has(listOf("bloque", "inmovil", "immobil"))) return true
        return has(listOf("apag", "cort", "deten", "parar", "paro", "stop", "cut", "kill")) &&
            has(listOf("motor", "engine", "ignicion", "encendido", "combustible", "corriente", "fuel"))
    }
}

/** En ruta según el servidor, o con velocidad en su último dato. */
val Asset.isMoving: Boolean get() = status.type == AssetStatusType.ONLINE || (speedKph ?: 0.0) >= 0.5

/** Aviso del apagado de motor. Solo informa: nunca impide enviar. */
sealed class EngineCutWarning {
    /** No reporta: su velocidad es vieja, o 0 aunque esté en marcha. */
    data object Offline : EngineCutWarning()

    /** En movimiento. speed: "45 km/h", o null si no hay velocidad útil (en ruta sin velocidad). */
    data class Moving(val speed: String?) : EngineCutWarning()
}

/** En movimiento o sin reportar; null en el resto (y si no hay dato de la unidad). Como iOS (engineCutWarning). */
fun engineCutWarning(asset: Asset?): EngineCutWarning? {
    asset ?: return null
    // Antes que la velocidad: la de una unidad sin reportar es vieja, o 0 aunque esté en marcha.
    if (asset.status.type == AssetStatusType.OFFLINE) return EngineCutWarning.Offline
    if (!asset.isMoving) return null
    val speed = asset.speedKph?.takeIf { it >= 0.5 } ?: return EngineCutWarning.Moving(null)
    val rounded = floor(speed + 0.5).toLong()
    return EngineCutWarning.Moving("$rounded ${normalizeSpeedUnit(asset.speedUnit).lowercase(Locale.ROOT)}")
}

/**
 * Apagado de motor esperando sus dos confirmaciones. accepted = ya se aceptó la primera. Lo que se
 * envía solo depende de haber pasado los dos pasos: el aviso (movimiento, sin reporte) no interviene.
 */
data class EngineCutRequest(
    val command: DeviceCommand,
    val values: Map<String, String>,
    val accepted: Boolean = false
) {
    fun accept(): EngineCutRequest = copy(accepted = true)

    /** Valores a enviar al confirmar el segundo paso; null si aún no se aceptó el primero. */
    fun valuesToSend(): Map<String, String>? = if (accepted) values else null
}
