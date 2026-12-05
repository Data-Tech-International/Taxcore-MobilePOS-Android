package online.taxcore.pos.data.api

import okhttp3.ResponseBody
import online.taxcore.pos.data.models.EnvResponse
import online.taxcore.pos.data.models.InvoiceResponse
import online.taxcore.pos.data.models.StatusResponse
import online.taxcore.pos.data.params.InvoiceRequest
import online.taxcore.pos.data.params.InvoiceRequestV4
import retrofit2.Call
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Headers
import retrofit2.http.POST
import retrofit2.http.Path

interface ApiServiceESDC {

    @Headers("Content-Type: application/json")
    @POST("api/{version}/invoices")
    fun createInvoice(
        @Path("version") version: String,
        @Header("RequestId") requestId: String,
        @Body payload: InvoiceRequest
    ): Call<InvoiceResponse>

    @Headers("Content-Type: application/json")
    @POST("api/{version}/invoices")
    fun createInvoiceV4(
        @Path("version") version: String,
        @Header("RequestId") requestId: String,
        @Body payload: InvoiceRequestV4
    ): Call<InvoiceResponse>

    @POST("api/{version}/pin")
    fun verifyPin(@Path("version") version: String, @Body pin: String): Call<String>

    /**
     * Get Last Signed Invoice: the invoice signed for the RequestId of a Create Invoice call.
     * Not found is a 2xx with JSON null or an empty body, both converted to a null body.
     */
    @Headers("Content-Type: application/json")
    @GET("api/{version}/invoices/{requestId}")
    fun getInvoice(
        @Path("version") version: String,
        @Path("requestId") requestId: String
    ): Call<InvoiceResponse>

    @Headers("Content-Type: application/json")
    @GET("api/{version}/status")
    fun fetchStatus(@Path("version") version: String): Call<StatusResponse>

    @Headers("Content-Type: application/json")
    @GET("api/{version}/environment-parameters")
    fun fetchEnvParams(@Path("version") version: String): Call<EnvResponse>

    @Headers("Content-Type: application/json")
    @GET("api/{version}/attention")
    fun attention(@Path("version") version: String): Call<ResponseBody>

}
