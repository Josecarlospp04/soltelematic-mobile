package pe.soltelematic.mobile.ui.map.engine.google

import kotlin.math.hypot
import kotlin.math.sqrt

/** Tamaño de fuente y estrechado horizontal (Paint.textScaleX) de la cifra de un grupo. */
internal data class ClusterLabelFit(val textSize: Float, val scaleX: Float)

private const val SHORT_WIDTH_OF_INNER = 0.70f
private const val SHORT_MIN_HEIGHT_OF_DIAMETER = 0.50f
private const val MAX_HEIGHT_OF_DIAMETER = 0.60f // una sola cifra al 70 % de ancho no cabría

/**
 * [inkWidth] e [inkHeight] son la tinta de [label] medida a [refSize] (Paint.getTextBounds): el
 * tamaño de fuente no es el alto de los dígitos, que miden solo ~70 % de él.
 *
 * Con 1 o 2 cifras: el 70 % del ancho interior, con los dígitos entre el 50 % y el 60 % del diámetro
 * (el mínimo manda sobre el ancho); si así no cabe, se estrecha. Las etiquetas largas, lo más grande
 * que quepa en el círculo.
 */
internal fun fitClusterLabel(
    label: String,
    refSize: Float,
    inkWidth: Float,
    inkHeight: Float,
    diameter: Float,
    border: Float
): ClusterLabelFit {
    val radius = diameter / 2f - border
    val maxScale = MAX_HEIGHT_OF_DIAMETER * diameter / inkHeight
    if (label.length > 2) {
        val scale = minOf(maxScale, 2f * radius / hypot(inkWidth, inkHeight))
        return ClusterLabelFit(refSize * scale, scaleX = 1f)
    }
    val minScale = SHORT_MIN_HEIGHT_OF_DIAMETER * diameter / inkHeight
    val scale = (SHORT_WIDTH_OF_INNER * 2f * radius / inkWidth).coerceIn(minScale, maxScale)
    val halfHeight = inkHeight * scale / 2f
    val chord = 2f * sqrt(radius * radius - halfHeight * halfHeight)
    return ClusterLabelFit(refSize * scale, scaleX = minOf(1f, chord / (inkWidth * scale)))
}
