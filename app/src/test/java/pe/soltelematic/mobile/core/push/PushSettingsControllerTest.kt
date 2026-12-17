package pe.soltelematic.mobile.core.push

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pe.soltelematic.mobile.core.push.PushSettingsController.FollowUp

/** Interruptor "Notificaciones de alertas" de Cuenta y permiso de Android 13+. */
class PushSettingsControllerTest {

    private class FakeRegistration(val log: MutableList<String> = mutableListOf()) : PushTokenRegistration {
        override suspend fun register(token: String?): PushTokenRegistrar.Result {
            log += "registrar"
            return PushTokenRegistrar.Result.Registered
        }
        override suspend fun removeFromServer() { log += "borrar en el servidor" }
        override suspend fun removeFromDevice() { log += "borrar en el teléfono" }
    }

    private val android11 = SystemNotificationState(
        pushAvailable = true, permissionRequired = false, permissionGranted = true,
        appNotificationsEnabled = true, channelEnabled = true
    )
    private val android13NoPermission = android11.copy(
        permissionRequired = true, permissionGranted = false, appNotificationsEnabled = false
    )

    private fun controller(settings: FakePushSettingsStore, registration: FakeRegistration) =
        PushSettingsController(settings, registration)

    @Test
    fun `activado por defecto`() = runBlocking {
        val settings = FakePushSettingsStore()
        assertEquals(PushStatus.ON, controller(settings, FakeRegistration()).status(android11, shouldShowRationale = false))
    }

    @Test
    fun `activar con todo en orden - guarda y registra el token`() = runBlocking {
        val settings = FakePushSettingsStore(enabled = false)
        val registration = FakeRegistration()
        val followUp = controller(settings, registration).enable(android11, shouldShowRationale = false)
        assertEquals(FollowUp.NONE, followUp)
        assertTrue(settings.enabled)
        assertEquals(listOf("registrar"), registration.log)
    }

    @Test
    fun `activar en Android 13 sin permiso - pide el permiso y aun no registra`() = runBlocking {
        val settings = FakePushSettingsStore(enabled = false)
        val registration = FakeRegistration()
        val followUp = controller(settings, registration).enable(android13NoPermission, shouldShowRationale = false)
        assertEquals(FollowUp.REQUEST_PERMISSION, followUp)
        assertTrue(settings.enabled)
        assertTrue(registration.log.isEmpty())
    }

    @Test
    fun `permiso concedido - registra el token`() = runBlocking {
        val settings = FakePushSettingsStore()
        val registration = FakeRegistration()
        controller(settings, registration).onPermissionResult(granted = true)
        assertEquals(listOf("registrar"), registration.log)
        assertTrue(settings.permissionRequested)
    }

    @Test
    fun `permiso denegado - no registra`() = runBlocking {
        val registration = FakeRegistration()
        controller(FakePushSettingsStore(), registration).onPermissionResult(granted = false)
        assertTrue(registration.log.isEmpty())
    }

    @Test
    fun `denegado de forma permanente - el interruptor lo explica y lleva a los ajustes de la app`() = runBlocking {
        val settings = FakePushSettingsStore(permissionRequested = true)
        val controller = controller(settings, FakeRegistration())
        assertEquals(PushStatus.PERMISSION_DENIED, controller.status(android13NoPermission, shouldShowRationale = false))
        assertEquals(FollowUp.OPEN_APP_SETTINGS, controller.enable(android13NoPermission, shouldShowRationale = false))
    }

    @Test
    fun `nunca pedido todavia - rationale false no es permanente`() = runBlocking {
        val controller = controller(FakePushSettingsStore(permissionRequested = false), FakeRegistration())
        assertEquals(PushStatus.PERMISSION_NEEDED, controller.status(android13NoPermission, shouldShowRationale = false))
    }

    @Test
    fun `denegado una vez (rationale true) - se puede volver a pedir`() = runBlocking {
        val controller = controller(FakePushSettingsStore(permissionRequested = true), FakeRegistration())
        assertEquals(FollowUp.REQUEST_PERMISSION, controller.enable(android13NoPermission, shouldShowRationale = true))
    }

    @Test
    fun `apagadas en el telefono - activar lleva a los ajustes de notificaciones o del canal`() = runBlocking {
        val controller = controller(FakePushSettingsStore(), FakeRegistration())
        assertEquals(FollowUp.OPEN_NOTIFICATION_SETTINGS, controller.enable(android11.copy(appNotificationsEnabled = false), false))
        assertEquals(FollowUp.OPEN_CHANNEL_SETTINGS, controller.enable(android11.copy(channelEnabled = false), false))
    }

    @Test
    fun `reflejar el telefono - apagadas alli se muestran como tal`() = runBlocking {
        val controller = controller(FakePushSettingsStore(), FakeRegistration())
        assertEquals(PushStatus.BLOCKED_BY_PHONE, controller.status(android11.copy(appNotificationsEnabled = false), false))
        assertEquals(PushStatus.CHANNEL_BLOCKED, controller.status(android11.copy(channelEnabled = false), false))
    }

    @Test
    fun `desactivar - guarda apagado y borra en el servidor y en el telefono, en ese orden`() = runBlocking {
        val settings = FakePushSettingsStore()
        val registration = FakeRegistration()
        controller(settings, registration).disable()
        assertFalse(settings.enabled)
        assertEquals(listOf("borrar en el servidor", "borrar en el teléfono"), registration.log)
    }

    @Test
    fun `al volver a la app - solo registra si de verdad esta encendido`() = runBlocking {
        val registration = FakeRegistration()
        val controller = controller(FakePushSettingsStore(), registration)
        controller.onStatusChecked(PushStatus.BLOCKED_BY_PHONE)
        controller.onStatusChecked(PushStatus.OFF_BY_USER)
        assertTrue(registration.log.isEmpty())
        controller.onStatusChecked(PushStatus.ON)
        assertEquals(listOf("registrar"), registration.log)
    }

    @Test
    fun `primera vez tras iniciar sesion - solo Android 13+ sin permiso, activado y una sola vez`() = runBlocking {
        val settings = FakePushSettingsStore()
        val controller = controller(settings, FakeRegistration())
        assertFalse(controller.shouldShowFirstPrompt(android11))
        assertFalse(controller.shouldShowFirstPrompt(android13NoPermission.copy(permissionGranted = true)))
        assertFalse(controller.shouldShowFirstPrompt(android13NoPermission.copy(pushAvailable = false)))
        assertTrue(controller.shouldShowFirstPrompt(android13NoPermission))

        controller.markFirstPromptShown()
        assertFalse(controller.shouldShowFirstPrompt(android13NoPermission))
    }

    @Test
    fun `primera vez - no se ofrece si el usuario ya apago el interruptor`() = runBlocking {
        val controller = controller(FakePushSettingsStore(enabled = false), FakeRegistration())
        assertFalse(controller.shouldShowFirstPrompt(android13NoPermission))
    }
}
