package pe.soltelematic.mobile.ui.map.engine.google

import kotlin.math.sqrt

/** Líneas base de la cifra y del rótulo, con las dos líneas centradas en [center] como un bloque. */
internal fun clusterBadgeBaselines(
    center: Float,
    countHeight: Float,
    captionHeight: Float,
    gap: Float
): Pair<Float, Float> {
    val count = center - (countHeight + gap + captionHeight) / 2f + countHeight
    return count to count + gap + captionHeight
}

/**
 * [textSize] reducido lo justo para que [textWidth] quepa en la cuerda del círculo de radio [radius]
 * a [offset] del centro (el borde del texto más alejado, donde el círculo es más angosto).
 */
internal fun fittedTextSize(textSize: Float, textWidth: Float, offset: Float, radius: Float): Float {
    val chord = 2f * sqrt((radius * radius - offset * offset).coerceAtLeast(0f))
    return if (textWidth <= chord) textSize else textSize * chord / textWidth
}
