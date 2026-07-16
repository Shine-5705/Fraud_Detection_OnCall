package com.calltranscribe.app.network

import com.calltranscribe.app.BuildConfig
import com.google.gson.annotations.SerializedName
import okhttp3.Interceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Headers
import retrofit2.http.POST
import retrofit2.http.Path
import java.io.File

data class RegisterRequest(@SerializedName("deviceId") val deviceId: String)

data class RegisterResponse(
    @SerializedName("token") val token: String,
    @SerializedName("userId") val userId: String,
    @SerializedName("identity") val identity: String,
    @SerializedName("warning") val warning: String?,
)

data class CallInitRequest(
    @SerializedName("remoteNumber") val remoteNumber: String,
    @SerializedName("direction") val direction: String = "inbound",
    @SerializedName("consentMode") val consentMode: String,
)

data class CallInitResponse(@SerializedName("callId") val callId: String)

data class TranscriptSegmentDto(
    @SerializedName("id") val id: String,
    @SerializedName("speaker") val speaker: String,
    @SerializedName("text") val text: String,
    @SerializedName("is_final") val isFinal: Boolean,
    @SerializedName("timestamp_ms") val timestampMs: Long,
)

data class TranscriptResponse(@SerializedName("segments") val segments: List<TranscriptSegmentDto>)

interface ApiService {
    @POST("auth/register")
    suspend fun register(@Body request: RegisterRequest): RegisterResponse

    @POST("calls/init")
    suspend fun initCall(
        @Header("Authorization") auth: String,
        @Body request: CallInitRequest,
    ): CallInitResponse

    @GET("auth/calls/{callId}/transcript")
    suspend fun getTranscript(
        @Header("Authorization") auth: String,
        @Path("callId") callId: String,
    ): TranscriptResponse

    @POST("calls/{callId}/transcribe-recording")
    @Headers("Content-Type: audio/wav")
    suspend fun transcribeRecording(
        @Header("Authorization") auth: String,
        @Path("callId") callId: String,
        @Body body: RequestBody,
    ): TranscriptResponse

    @DELETE("auth/data")
    suspend fun deleteAllData(@Header("Authorization") auth: String)
}

object ApiClient {
    private var tokenProvider: (() -> String?)? = null

    fun setTokenProvider(provider: () -> String?) {
        tokenProvider = provider
    }

    private val authInterceptor = Interceptor { chain ->
        val token = tokenProvider?.invoke()
        val request = if (token != null) {
            chain.request().newBuilder()
                .addHeader("Authorization", "Bearer $token")
                .build()
        } else {
            chain.request()
        }
        chain.proceed(request)
    }

    val service: ApiService = Retrofit.Builder()
        .baseUrl(ensureTrailingSlash(BuildConfig.BACKEND_BASE_URL))
        .client(NetworkClient.okHttp.newBuilder().addInterceptor(authInterceptor).build())
        .addConverterFactory(GsonConverterFactory.create())
        .build()
        .create(ApiService::class.java)

    fun wsTranscriptUrl(callId: String, token: String): String {
        val base = BuildConfig.BACKEND_BASE_URL
            .replace("https://", "wss://")
            .replace("http://", "ws://")
        return "${ensureTrailingSlash(base)}transcript?token=$token&callId=$callId"
    }

    private fun ensureTrailingSlash(url: String): String =
        if (url.endsWith("/")) url else "$url/"

    fun wavRequestBody(file: File): RequestBody =
        file.asRequestBody("audio/wav".toMediaType())
}
