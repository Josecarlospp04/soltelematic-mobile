package pe.soltelematic.mobile.core.push

import org.junit.Assert.assertEquals
import org.junit.Test

class PushStatusTest {

    private fun system(
        pushAvailable: Boolean = true,
        permissionRequired: Boolean = false,
        permissionGranted: Boolean = true,
        appEnabled: Boolean = true,
        channelEnabled: Boolean = true
    ) = SystemNotificationState(pushAvailable, permissionRequired, permissionGranted, appEnabled, channelEnabled)

    private fun status(enabled: Boolean = true, system: SystemNotificationState = system(), permanentlyDenied: Boolean = false) =
        resolvePushStatus(enabled, system, permanentlyDenied)

    @Test
    fun `todo en orden - encendido`() = assertEquals(PushStatus.ON, status())

    @Test
    fun `apagado en Cuenta - apagado aunque el telefono tambien lo este`() {
        assertEquals(PushStatus.OFF_BY_USER, status(enabled = false))
        assertEquals(PushStatus.OFF_BY_USER, status(enabled = false, system = system(appEnabled = false)))
    }

    @Test
    fun `notificaciones de la app apagadas en el telefono`() =
        assertEquals(PushStatus.BLOCKED_BY_PHONE, status(system = system(appEnabled = false)))

    @Test
    fun `canal apagado en el telefono`() =
        assertEquals(PushStatus.CHANNEL_BLOCKED, status(system = system(channelEnabled = false)))

    @Test
    fun `Android 13 sin permiso - se puede pedir, o solo abrir ajustes si es permanente`() {
        // Sin el permiso el sistema también da areNotificationsEnabled = false: manda el del permiso.
        val noPermission = system(permissionRequired = true, permissionGranted = false, appEnabled = false)
        assertEquals(PushStatus.PERMISSION_NEEDED, status(system = noPermission))
        assertEquals(PushStatus.PERMISSION_DENIED, status(system = noPermission, permanentlyDenied = true))
    }

    @Test
    fun `Android 13 con permiso - igual que antes`() =
        assertEquals(PushStatus.ON, status(system = system(permissionRequired = true, permissionGranted = true)))

    @Test
    fun `antes de Android 13 el permiso no cuenta`() =
        assertEquals(PushStatus.ON, status(system = system(permissionRequired = false, permissionGranted = false)))

    @Test
    fun `sin Firebase en el build - no disponible`() =
        assertEquals(PushStatus.UNAVAILABLE, status(system = system(pushAvailable = false)))
}
