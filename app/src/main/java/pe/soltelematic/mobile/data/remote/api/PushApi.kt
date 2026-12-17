package pe.soltelematic.mobile.data.remote.api

import retrofit2.http.Field
import retrofit2.http.FormUrlEncoded
import retrofit2.http.POST

/**
 * Token FCM de este teléfono en GPSWOX (parche 13 del servidor, ver server-patches/README.md).
 * Autenticado con el Bearer como el resto (AuthInterceptor). project_id debe existir en las
 * configuraciones FCM del panel; si no, el servidor responde 422 y el token no se guarda.
 */
interface PushApi {

    @FormUrlEncoded
    @POST("user/fcm_token")
    suspend fun registerFcmToken(
        @Field("token") token: String,
        @Field("project_id") projectId: String
    )
}
