package pe.soltelematic.mobile.core.push

import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pe.soltelematic.mobile.core.network.ApiCallExecutor
import pe.soltelematic.mobile.core.result.ApiError
import pe.soltelematic.mobile.data.remote.api.PushApi
import retrofit2.Retrofit

/**
 * Etapas 1 y 3 del push: cuándo se registra el token, qué cuerpo lleva, qué pasa si el servidor lo
 * rechaza, el interruptor de Cuenta, el permiso, el envío doble y el borrado.
 */
class PushTokenRegistrarTest {

    private val json = Json { ignoreUnknownKeys = true }

    /** Servidor falso: guarda cada petición y responde [code] con [body]. */
    private class FakeServer(var code: Int = 200, var body: String = """{"status":1}""") : Interceptor {
        val requests = mutableListOf<Request>()
        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            requests += request
            return Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message("test")
                .body(body.toResponseBody("application/json".toMediaType()))
                .build()
        }
    }

    private fun Request.formBody(): String = Buffer().also { body!!.writeTo(it) }.readUtf8()

    private fun registrar(
        server: FakeServer,
        hasSession: Boolean = true,
        projectId: String? = "soltelematic-test",
        currentToken: String? = "token-actual-ABCD",
        logs: MutableList<String> = mutableListOf(),
        settings: FakePushSettingsStore = FakePushSettingsStore(),
        userId: Int? = 7,
        hasPermission: Boolean = true,
        tokenDelay: Long = 0,
        onDeleteDeviceToken: () -> Unit = {}
    ): PushTokenRegistrar {
        val retrofit = Retrofit.Builder()
            .baseUrl("http://servidor.test/api/app/clientlite/")
            .client(OkHttpClient.Builder().addInterceptor(server).build())
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
        return PushTokenRegistrar(
            pushApi = retrofit.create(PushApi::class.java),
            apiCallExecutor = ApiCallExecutor(json),
            settings = settings,
            hasSession = { hasSession },
            userId = { userId },
            projectId = { projectId },
            hasNotificationPermission = { hasPermission },
            currentToken = { if (tokenDelay > 0) delay(tokenDelay); currentToken },
            deleteDeviceToken = { onDeleteDeviceToken(); true },
            scope = CoroutineScope(Dispatchers.Unconfined),
            log = { logs += it }
        )
    }

    @Test
    fun `con sesion envia POST user fcm_token con token y project_id`() = runBlocking {
        val server = FakeServer()
        val result = registrar(server).register()

        assertEquals(PushTokenRegistrar.Result.Registered, result)
        val request = server.requests.single()
        assertEquals("POST", request.method)
        assertEquals("/api/app/clientlite/user/fcm_token", request.url.encodedPath)
        assertEquals("token=token-actual-ABCD&project_id=soltelematic-test", request.formBody())
    }

    @Test
    fun `el token de onNewToken se envia tal cual, sin pedir el actual`() = runBlocking {
        val server = FakeServer()
        registrar(server, currentToken = null).register(token = "token-nuevo-WXYZ")
        assertEquals("token=token-nuevo-WXYZ&project_id=soltelematic-test", server.requests.single().formBody())
    }

    @Test
    fun `sin sesion no se envia nada`() = runBlocking {
        val server = FakeServer()
        assertEquals(PushTokenRegistrar.Result.NoSession, registrar(server, hasSession = false).register("t"))
        assertTrue(server.requests.isEmpty())
    }

    @Test
    fun `sin claves de Firebase no se envia nada`() = runBlocking {
        val server = FakeServer()
        assertEquals(PushTokenRegistrar.Result.PushDisabled, registrar(server, projectId = null).register("t"))
        assertTrue(server.requests.isEmpty())
    }

    @Test
    fun `sin token disponible no se envia nada`() = runBlocking {
        val server = FakeServer()
        assertEquals(PushTokenRegistrar.Result.NoToken, registrar(server, currentToken = null).register())
        assertEquals(PushTokenRegistrar.Result.NoToken, registrar(server, currentToken = " ").register())
        assertTrue(server.requests.isEmpty())
    }

    @Test
    fun `un 422 por project_id no configurado se registra en el log y no se reintenta`() = runBlocking {
        val server = FakeServer(
            code = 422,
            body = """{"status":0,"errors":{"project_id":["The selected project id is invalid."]}}"""
        )
        val logs = mutableListOf<String>()
        val result = registrar(server, logs = logs).register()

        assertTrue((result as PushTokenRegistrar.Result.Failed).error is ApiError.ValidationError)
        assertEquals(1, server.requests.size)
        assertTrue(logs.single().contains("422 [project_id]"))
    }

    @Test
    fun `otros errores del servidor tambien quedan en un solo intento`() = runBlocking {
        val server = FakeServer(code = 500, body = """{"message":"Server Error"}""")
        val logs = mutableListOf<String>()
        val result = registrar(server, logs = logs).register()

        assertEquals(PushTokenRegistrar.Result.Failed(ApiError.Http(500, "Server Error")), result)
        assertEquals(1, server.requests.size)
        assertTrue(logs.single().contains("HTTP 500"))
    }

    @Test
    fun `el log nunca lleva el token entero`() = runBlocking {
        val logs = mutableListOf<String>()
        registrar(FakeServer(), logs = logs).register(token = "secreto-largo-1234")
        assertTrue(logs.single().endsWith("(…1234)"))
        assertTrue(logs.none { it.contains("secreto-largo") })
    }

    @Test
    fun `sin alguna de las cuatro claves Firebase queda desactivado`() {
        assertNull(firebaseConfigOrNull("", "1", "1:1:android:a", "k"))
        assertNull(firebaseConfigOrNull("p", " ", "1:1:android:a", "k"))
        assertNull(firebaseConfigOrNull("p", "1", "", "k"))
        assertNull(firebaseConfigOrNull("p", "1", "1:1:android:a", ""))
        assertEquals(FirebaseConfig("p", "1", "1:1:android:a", "k"), firebaseConfigOrNull(" p ", "1", "1:1:android:a", "k"))
    }

    // --- Etapa 3 ---

    @Test
    fun `con el interruptor de Cuenta apagado no se envia nada`() = runBlocking {
        val server = FakeServer()
        val result = registrar(server, settings = FakePushSettingsStore(enabled = false)).register("t")
        assertEquals(PushTokenRegistrar.Result.DisabledByUser, result)
        assertTrue(server.requests.isEmpty())
    }

    @Test
    fun `sin permiso de notificaciones (Android 13+) no se envia nada`() = runBlocking {
        val server = FakeServer()
        assertEquals(PushTokenRegistrar.Result.NoPermission, registrar(server, hasPermission = false).register("t"))
        assertTrue(server.requests.isEmpty())
    }

    @Test
    fun `sin envio doble - el mismo token del mismo usuario se manda una sola vez`() = runBlocking {
        val server = FakeServer()
        val settings = FakePushSettingsStore()
        val registrar = registrar(server, settings = settings)

        assertEquals(PushTokenRegistrar.Result.Registered, registrar.register())
        assertEquals(PushTokenRegistrar.Result.AlreadyRegistered, registrar.register())
        assertEquals(PushTokenRegistrar.Result.AlreadyRegistered, registrar.register("token-actual-ABCD"))
        assertEquals(1, server.requests.size)
    }

    @Test
    fun `la huella guardada no contiene el token`() = runBlocking {
        val settings = FakePushSettingsStore()
        registrar(FakeServer(), settings = settings).register("secreto-largo-1234")
        val fingerprint = assertNotNullAndGet(settings.fingerprint)
        assertFalse(fingerprint.contains("secreto"))
        assertEquals(registrationFingerprint(7, "secreto-largo-1234"), fingerprint)
    }

    @Test
    fun `token nuevo u otro usuario - se vuelve a mandar`() = runBlocking {
        val server = FakeServer()
        val settings = FakePushSettingsStore()
        registrar(server, settings = settings, userId = 7).register("token-A")
        registrar(server, settings = settings, userId = 7).register("token-B")
        registrar(server, settings = settings, userId = 8).register("token-B")
        assertEquals(3, server.requests.size)
    }

    @Test
    fun `si el servidor falla no se guarda la huella y el siguiente disparador reintenta`() = runBlocking {
        val server = FakeServer(code = 500, body = """{"message":"Server Error"}""")
        val settings = FakePushSettingsStore()
        val registrar = registrar(server, settings = settings)
        registrar.register()
        assertNull(settings.fingerprint)
        server.code = 200
        server.body = """{"status":1}"""
        assertEquals(PushTokenRegistrar.Result.Registered, registrar.register())
        assertEquals(2, server.requests.size)
    }

    @Test
    fun `dos disparadores a la vez (onNewToken y abrir la app) - una sola peticion`() = runBlocking {
        val server = FakeServer()
        val registrar = registrar(server, tokenDelay = 50)
        val results = listOf(
            async(Dispatchers.Default) { registrar.register() },
            async(Dispatchers.Default) { registrar.register("token-actual-ABCD") }
        ).awaitAll()
        assertEquals(1, server.requests.size)
        assertTrue(results.contains(PushTokenRegistrar.Result.Registered))
        assertTrue(results.contains(PushTokenRegistrar.Result.AlreadyRegistered))
    }

    @Test
    fun `borrar en el servidor - POST user fcm_token delete con el token y olvida la huella`() = runBlocking {
        val server = FakeServer()
        val settings = FakePushSettingsStore(fingerprint = "huella")
        registrar(server, settings = settings).removeFromServer()

        val request = server.requests.single()
        assertEquals("POST", request.method)
        assertEquals("/api/app/clientlite/user/fcm_token/delete", request.url.encodedPath)
        assertEquals("token=token-actual-ABCD", request.formBody())
        assertNull(settings.fingerprint)
    }

    @Test
    fun `borrar en el servidor sin sesion - ninguna peticion, pero se olvida la huella`() = runBlocking {
        val server = FakeServer()
        val settings = FakePushSettingsStore(fingerprint = "huella")
        registrar(server, hasSession = false, settings = settings).removeFromServer()
        assertTrue(server.requests.isEmpty())
        assertNull(settings.fingerprint)
    }

    @Test
    fun `borrar en el servidor que falla no lanza y queda en el log`() = runBlocking {
        val logs = mutableListOf<String>()
        registrar(FakeServer(code = 500, body = "{}"), logs = logs).removeFromServer()
        assertTrue(logs.single().contains("falló"))
    }

    @Test
    fun `borrar en el telefono - llama a deleteToken y olvida la huella`() = runBlocking {
        var deleted = 0
        val settings = FakePushSettingsStore(fingerprint = "huella")
        registrar(FakeServer(), settings = settings, onDeleteDeviceToken = { deleted++ }).removeFromDevice()
        assertEquals(1, deleted)
        assertNull(settings.fingerprint)
    }

    @Test
    fun `tras borrar, el siguiente registro vuelve a mandar el token`() = runBlocking {
        val server = FakeServer()
        val settings = FakePushSettingsStore()
        val registrar = registrar(server, settings = settings)
        registrar.register()
        registrar.removeFromServer()
        registrar.register()
        assertEquals(
            listOf("/api/app/clientlite/user/fcm_token", "/api/app/clientlite/user/fcm_token/delete", "/api/app/clientlite/user/fcm_token"),
            server.requests.map { it.url.encodedPath }
        )
    }

    @Test
    fun `ya registrado - lo dice en el log con solo los 4 ultimos caracteres`() = runBlocking {
        val logs = mutableListOf<String>()
        val registrar = registrar(FakeServer(), logs = logs)
        registrar.register("secreto-largo-1234")
        registrar.register("secreto-largo-1234")
        assertEquals("Token FCM ya registrado (…1234), no se reenvía", logs.last())
        assertTrue(logs.none { it.contains("secreto-largo") })
    }

    private fun <T : Any> assertNotNullAndGet(value: T?): T {
        assertNotNull(value)
        return value!!
    }
}
