package pe.soltelematic.mobile.ui.map.engine.google

private const val DIGIT_HEIGHT_OF_BADGE = 0.36f

/**
 * Tamaño de fuente para que los dígitos midan el 36 % de [height]. [refDigitHeight] es el alto de
 * la tinta de un dígito medido a [refSize]: el tamaño de fuente no es el alto de los dígitos.
 */
internal fun clusterTextSize(height: Float, refSize: Float, refDigitHeight: Float): Float =
    refSize * DIGIT_HEIGHT_OF_BADGE * height / refDigitHeight

/** Círculo hasta 2 caracteres; las etiquetas largas se alargan en píldora sin encoger la cifra. */
internal fun clusterBadgeWidth(label: String, textWidth: Float, height: Float, sidePadding: Float): Float =
    if (label.length <= 2) height else maxOf(height, textWidth + 2f * sidePadding)
