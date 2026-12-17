package pe.soltelematic.mobile.core.push

import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pe.soltelematic.mobile.core.network.ApiCallExecutor
import pe.soltelematic.mobile.core.result.ApiError
import pe.soltelematic.mobile.data.remote.api.PushApi
import retrofit2.Retrofit

/** Etapa 1 del push: cuándo se registra el token, qué cuerpo lleva y qué pasa si el servidor lo rechaza. */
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
        logs: MutableList<String> = mutableListOf()
    ): PushTokenRegistrar {
        val retrofit = Retrofit.Builder()
            .baseUrl("http://servidor.test/api/app/clientlite/")
            .client(OkHttpClient.Builder().addInterceptor(server).build())
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
        return PushTokenRegistrar(
            pushApi = retrofit.create(PushApi::class.java),
            apiCallExecutor = ApiCallExecutor(json),
            hasSession = { hasSession },
            projectId = { projectId },
            currentToken = { currentToken },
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
}
