package pe.soltelematic.mobile.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import pe.soltelematic.mobile.core.time.LastSeenFreshness
import pe.soltelematic.mobile.domain.model.AssetStatusType

/**
 * Texto y fondo de las etiquetas de estado (hoja del mapa, lista de Unidades y ficha) y color de la
 * fecha de "Últimos datos recibidos". Port de iOS (Core/DesignSystem/StatusLabelColors.swift): el tono
 * y el fondo son los de antes; el TEXTO se ajusta lo justo hasta 4,5:1 sobre su fondo, en claro y en
 * oscuro. El amarillo, al oscurecerse, pasa al tono ámbar de la app (si no, se ve verde oliva), y
 * "Sin reportar" lleva un fondo del 28 % (gris sobre gris no se distinguía).
 *
 * Solo para estas etiquetas: los tokens del tema (statusMoving/Idle/...) y los colores de los
 * marcadores del mapa no cambian.
 *
 * Matemática en Kotlin puro (StatusRgb/StatusColorMath), sin ColorUtils de Android: se prueba en JUnit.
 */
data class StatusLabelColors(val text: StatusRgb, val background: StatusRgb) {

    companion object {
        /** Lista y ficha: los 4 colores fijos de la app. */
        fun app(type: AssetStatusType, dark: Boolean): StatusLabelColors {
            var alpha = if (dark) 0.16 else 0.12
            val base = when (type) {
                AssetStatusType.ONLINE -> if (dark) StatusPalette.movingDark else StatusPalette.movingLight
                AssetStatusType.ENGINE, AssetStatusType.ACK -> if (dark) StatusPalette.idleDark else StatusPalette.idleLight
                AssetStatusType.BLOCKED -> if (dark) StatusPalette.alertDark else StatusPalette.alertLight
                AssetStatusType.OFFLINE, AssetStatusType.UNKNOWN -> {
                    // Gris sobre la fila gris: con el 12/16 % el fondo casi no se distingue.
                    alpha = 0.28
                    if (dark) StatusPalette.offlineDark else StatusPalette.offlineLight
                }
            }
            return make(base, alpha, dark)
        }

        /** Hoja del mapa: color del servidor (gris si falta o no es válido) al 15 %. */
        fun server(hex: String?, dark: Boolean): StatusLabelColors =
            make(hex?.let(StatusRgb::fromHexOrNull) ?: StatusRgb.fromArgb(0x888888), 0.15, dark)

        private fun make(base: StatusRgb, alpha: Double, dark: Boolean): StatusLabelColors {
            val surface = if (dark) StatusPalette.surfaceDark else StatusPalette.surfaceLight
            val background = StatusColorMath.washOver(base, alpha, surface).quantized()
            return StatusLabelColors(StatusColorMath.readableText(base, background), background)
        }
    }
}

/**
 * Fecha de "Últimos datos recibidos" sobre la tarjeta de la ficha (surface): verde, ámbar o rojo de
 * estado con la misma regla de contraste.
 */
fun LastSeenFreshness.textColor(dark: Boolean): StatusRgb {
    val base = when (this) {
        LastSeenFreshness.RECENT -> if (dark) StatusPalette.movingDark else StatusPalette.movingLight
        LastSeenFreshness.STALE -> if (dark) StatusPalette.idleDark else StatusPalette.idleLight
        LastSeenFreshness.VERY_STALE -> if (dark) StatusPalette.alertDark else StatusPalette.alertLight
    }
    return StatusColorMath.readableText(base, if (dark) StatusPalette.surfaceDark else StatusPalette.surfaceLight)
}

/** Si el tema en uso es oscuro (mismo criterio en las tres pantallas). */
@Composable
@ReadOnlyComposable
fun isDarkSurface(): Boolean = MaterialTheme.colorScheme.surface.luminance() < 0.5f

/** Mismos hex que Color.kt (tokens de estado y superficies). */
object StatusPalette {
    val surfaceLight = StatusRgb.fromArgb(0xFFFFFF)
    val surfaceDark = StatusRgb.fromArgb(0x1C1B19)
    val movingLight = StatusRgb.fromArgb(0x1F9D57)
    val movingDark = StatusRgb.fromArgb(0x3ABE74)
    val idleLight = StatusRgb.fromArgb(0xDDA00A)
    val idleDark = StatusRgb.fromArgb(0xEFB728)
    val alertLight = StatusRgb.fromArgb(0xD8382A)
    val alertDark = StatusRgb.fromArgb(0xF0574A)
    val offlineLight = StatusRgb.fromArgb(0x77736C)
    val offlineDark = StatusRgb.fromArgb(0x8A8781)
}

/** Color sRGB opaco con componentes 0..1. */
data class StatusRgb(val red: Double, val green: Double, val blue: Double) {

    /** Redondea cada canal a 8 bits, como un ARGB entero. */
    fun quantized() = StatusRgb((red * 255).roundToInt() / 255.0, (green * 255).roundToInt() / 255.0, (blue * 255).roundToInt() / 255.0)

    fun toColor(): Color = Color(red.toFloat(), green.toFloat(), blue.toFloat())

    fun hex(): String = "#%02X%02X%02X".format((red * 255).roundToInt(), (green * 255).roundToInt(), (blue * 255).roundToInt())

    companion object {
        fun fromArgb(rgb: Int) = StatusRgb(((rgb shr 16) and 0xFF) / 255.0, ((rgb shr 8) and 0xFF) / 255.0, (rgb and 0xFF) / 255.0)

        /** "#RRGGBB" o "RRGGBB" (status.color del servidor). null si no es válido. */
        fun fromHexOrNull(hex: String): StatusRgb? {
            val raw = hex.trim().removePrefix("#")
            if (raw.length != 6) return null
            return raw.toIntOrNull(16)?.let(::fromArgb)
        }
    }
}

object StatusColorMath {
    const val MIN_TEXT_CONTRAST = 4.5

    /** Luminancia relativa WCAG. */
    fun luminance(c: StatusRgb): Double {
        fun channel(v: Double) = if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        return 0.2126 * channel(c.red) + 0.7152 * channel(c.green) + 0.0722 * channel(c.blue)
    }

    fun contrastRatio(a: StatusRgb, b: StatusRgb): Double {
        val l1 = luminance(a) + 0.05
        val l2 = luminance(b) + 0.05
        return max(l1, l2) / min(l1, l2)
    }

    /** Aplica alpha y aplana sobre surface (igual que Color.washOver). */
    fun washOver(color: StatusRgb, alpha: Double, surface: StatusRgb) = StatusRgb(
        color.red * alpha + surface.red * (1 - alpha),
        color.green * alpha + surface.green * (1 - alpha),
        color.blue * alpha + surface.blue * (1 - alpha)
    )

    /**
     * color tal cual si ya contrasta con background; si no, oscurecido (fondo claro) o aclarado (fondo
     * oscuro) lo justo, conservando el tono. Excepción: un amarillo oscurecido se ve verde oliva, así
     * que pasa al tono ámbar de la app.
     */
    fun readableText(color: StatusRgb, background: StatusRgb): StatusRgb {
        var candidate = color
        val hsl = Hsl.of(color)
        val darken = luminance(background) > 0.18
        if (darken && hsl.hue in 45.0..70.0 && contrastRatio(color, background) < MIN_TEXT_CONTRAST) {
            hsl.hue = Hsl.of(StatusPalette.idleLight).hue
        }
        while (contrastRatio(candidate, background) < MIN_TEXT_CONTRAST &&
            (if (darken) hsl.lightness > 0 else hsl.lightness < 1)
        ) {
            hsl.lightness = (hsl.lightness + if (darken) -0.01 else 0.01).coerceIn(0.0, 1.0)
            candidate = hsl.rgb().quantized()
        }
        return candidate
    }

    /** HSL con la misma convención que ColorUtils.colorToHSL / HSLToColor. */
    class Hsl(var hue: Double, var saturation: Double, var lightness: Double) {
        fun rgb(): StatusRgb {
            val c = (1 - abs(2 * lightness - 1)) * saturation
            val m = lightness - 0.5 * c
            val x = c * (1 - abs((hue / 60) % 2 - 1))
            val (r, g, b) = when ((hue / 60).toInt()) {
                0 -> Triple(c, x, 0.0)
                1 -> Triple(x, c, 0.0)
                2 -> Triple(0.0, c, x)
                3 -> Triple(0.0, x, c)
                4 -> Triple(x, 0.0, c)
                else -> Triple(c, 0.0, x)
            }
            return StatusRgb((r + m).coerceIn(0.0, 1.0), (g + m).coerceIn(0.0, 1.0), (b + m).coerceIn(0.0, 1.0))
        }

        companion object {
            fun of(c: StatusRgb): Hsl {
                val maxV = max(c.red, max(c.green, c.blue))
                val minV = min(c.red, min(c.green, c.blue))
                val delta = maxV - minV
                val lightness = (maxV + minV) / 2
                var hue: Double
                val saturation: Double
                if (maxV == minV) {
                    hue = 0.0
                    saturation = 0.0
                } else {
                    hue = when (maxV) {
                        c.red -> ((c.green - c.blue) / delta) % 6
                        c.green -> (c.blue - c.red) / delta + 2
                        else -> (c.red - c.green) / delta + 4
                    }
                    saturation = delta / (1 - abs(2 * lightness - 1))
                }
                hue = (hue * 60) % 360
                if (hue < 0) hue += 360
                return Hsl(hue, saturation, lightness)
            }
        }
    }
}
