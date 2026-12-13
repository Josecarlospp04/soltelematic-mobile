package pe.soltelematic.mobile.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private fun command(type: String, title: String, vararg attributeNames: String) = DeviceCommand(
    type = type,
    title = title,
    attributes = attributeNames.map {
        CommandAttribute(
            name = it,
            title = it,
            fieldType = CommandFieldType.TEXT,
            defaultValue = null,
            description = null,
            required = true,
            options = emptyList(),
            maxValue = null
        )
    }
)

private fun asset(status: AssetStatusType, speed: Double? = null, unit: String? = "kph") = Asset(
    id = 1,
    groupId = null,
    name = "BYG-805",
    active = true,
    position = null,
    speedKph = speed,
    speedText = null,
    speedUnit = unit,
    ignition = Ignition.NO_SENSOR,
    status = AssetStatus(status, null, null),
    icon = AssetIcon(null, null, null),
    tail = emptyList(),
    tailColorHex = null,
    lastSeenAt = null,
    lastSeenFormatted = null
)

/** Identificación del apagado de motor: mismo criterio que iOS (EngineCut.swift). */
class EngineCutIdentificationTest {

    @Test
    fun `protocol types decide first, whatever the title says`() {
        assertTrue(command("engineStop", "Comando X").cutsEngine(emptyMap()))
        assertTrue(command("ENGINESTOP", "Stop").cutsEngine(emptyMap()))
        assertFalse(command("engineResume", "Apagar motor").cutsEngine(emptyMap()))
    }

    @Test
    fun `output control is a cut unless the output is turned off`() {
        val output = command("outputControl", "Salida", "data")
        assertTrue(output.cutsEngine(mapOf("data" to "1")))
        assertTrue(output.cutsEngine(emptyMap())) // ante la duda, corte
        listOf("0", "off", "FALSE", "", " ").forEach { assertFalse(it, output.cutsEngine(mapOf("data" to it))) }
    }

    @Test
    fun `free text that activates an output is a cut, even in a custom command`() {
        val custom = command("custom", "Comando personalizado", "data")
        assertTrue(custom.cutsEngine(mapOf("data" to "setdigout 1")))
        assertTrue(custom.cutsEngine(mapOf("data" to "SETDIGOUT ?1")))
        assertTrue(custom.cutsEngine(mapOf("data" to "setdigout 10 60")))
        assertTrue(custom.cutsEngine(mapOf("data" to "RELAY,1#")))
        assertTrue(custom.cutsEngine(mapOf("data" to "DYD#")))
        assertFalse(custom.cutsEngine(mapOf("data" to "setdigout 0")))
        assertFalse(custom.cutsEngine(mapOf("data" to "setdigout ?0")))
        assertFalse(custom.cutsEngine(mapOf("data" to "RELAY,0#")))
        assertFalse(custom.cutsEngine(mapOf("data" to "HFYD#")))
        assertFalse(custom.cutsEngine(mapOf("data" to "getinfo")))
    }

    @Test
    fun `template titles in spanish and english, with or without accents`() {
        listOf("Apagar motor", "Corte de motor", "Bloquear unidad", "Inmovilizar", "Cortar combustible",
            "DETENER ENCENDIDO", "Stop engine", "Paro de motor", "Apagado de ignición")
            .forEach { assertTrue(it, command("template_7", it).cutsEngine(emptyMap())) }
        listOf("Reanudar motor", "Desbloquear unidad", "Restablecer corriente", "Abrir puerta", "Pedir posición",
            "Apagar alarma")
            .forEach { assertFalse(it, command("template_7", it).cutsEngine(emptyMap())) }
    }

    @Test
    fun `the title of a custom command says nothing`() {
        assertFalse(command("custom", "Apagar motor", "data").cutsEngine(mapOf("data" to "getinfo")))
    }

    @Test
    fun `summary shows title and the values that will be sent`() {
        val custom = command("custom", "Comando personalizado", "data")
        assertEquals("Comando personalizado: setdigout 1", custom.summary(mapOf("data" to "setdigout 1")))
        assertEquals("Apagar motor", command("engineStop", "Apagar motor").summary(emptyMap()))
    }
}

/** Avisos y envío del apagado de motor (iOS: CommandsViewModel.engineCutWarning y EngineCutSheet). */
class EngineCutWarningTest {

    @Test
    fun `moving unit shows the red warning with its speed`() {
        assertEquals(EngineCutWarning.Moving("45 km/h"), engineCutWarning(asset(AssetStatusType.ONLINE, 44.6)))
        // Con velocidad aunque el estado no diga "en ruta".
        assertEquals(EngineCutWarning.Moving("12 km/h"), engineCutWarning(asset(AssetStatusType.ACK, 12.0)))
        assertEquals(EngineCutWarning.Moving("30 mph"), engineCutWarning(asset(AssetStatusType.ONLINE, 30.0, "mph")))
        // En ruta sin velocidad útil: aviso sin la cifra.
        assertEquals(EngineCutWarning.Moving(null), engineCutWarning(asset(AssetStatusType.ONLINE, 0.0)))
    }

    @Test
    fun `unit not reporting warns that movement is unknown, before looking at the speed`() {
        assertEquals(EngineCutWarning.Offline, engineCutWarning(asset(AssetStatusType.OFFLINE, 80.0)))
        assertEquals(EngineCutWarning.Offline, engineCutWarning(asset(AssetStatusType.OFFLINE)))
    }

    @Test
    fun `stopped unit or unknown unit has no warning`() {
        assertNull(engineCutWarning(asset(AssetStatusType.ACK, 0.0)))
        assertNull(engineCutWarning(asset(AssetStatusType.ENGINE, 0.3)))
        assertNull(engineCutWarning(asset(AssetStatusType.BLOCKED)))
        assertNull(engineCutWarning(null))
    }

    @Test
    fun `sending is never blocked, only the two steps are required`() {
        val request = EngineCutRequest(command("engineStop", "Apagar motor"), emptyMap())
        // Sin aceptar el primer paso no hay nada que enviar.
        assertNull(request.valuesToSend())
        // Aceptado: se envía, sea cual sea el aviso de la unidad (en movimiento, sin reporte o ninguno).
        val accepted = request.accept()
        listOf(asset(AssetStatusType.ONLINE, 90.0), asset(AssetStatusType.OFFLINE), asset(AssetStatusType.ACK), null)
            .forEach { unit ->
                engineCutWarning(unit) // el aviso se calcula aparte y no interviene en el envío
                assertEquals(emptyMap<String, String>(), accepted.valuesToSend())
            }
    }

    @Test
    fun `the values sent are exactly the ones confirmed`() {
        val values = mapOf("data" to "setdigout 1")
        val accepted = EngineCutRequest(command("custom", "Comando personalizado", "data"), values).accept()
        assertEquals(values, accepted.valuesToSend())
    }
}
