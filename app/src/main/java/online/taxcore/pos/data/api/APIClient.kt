package online.taxcore.pos.data.api

import com.google.gson.GsonBuilder
import okhttp3.ResponseBody
import online.taxcore.pos.data.api.handleCertificates.ClientAuthority
import online.taxcore.pos.data.api.handleCertificates.TrustAuthority
import online.taxcore.pos.data.models.InvoiceResponse
import online.taxcore.pos.utils.TCUtil
import retrofit2.Converter
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.lang.reflect.Type

class APIClient {
    companion object {

        private val gsonConverterFactory =
            GsonConverterFactory.create(GsonBuilder().serializeNulls().create())

        /**
         * Get Last Signed Invoice answers "not found" with a 2xx and an empty body or JSON null.
         * Gson throws EOFException on an empty body, so map it to a null body
         * for InvoiceResponse; JSON null already converts to null.
         */
        private val emptyInvoiceConverterFactory = object : Converter.Factory() {
            override fun responseBodyConverter(
                type: Type,
                annotations: Array<out Annotation>,
                retrofit: Retrofit
            ): Converter<ResponseBody, *>? {
                if (type != InvoiceResponse::class.java) return null

                val delegate =
                    retrofit.nextResponseBodyConverter<InvoiceResponse>(this, type, annotations)
                return Converter<ResponseBody, InvoiceResponse?> { body ->
                    if (body.source().exhausted()) null else delegate.convert(body)
                }
            }
        }

        fun vsdc(clientAuthority: ClientAuthority?): ApiService? {
            val (_, cert) = clientAuthority!!
            val vsdcEndpoint = TCUtil.getVSDCEndpoint(cert)
            val retrofit: Retrofit?
            return try {
                retrofit = Retrofit.Builder().apply {
                    addConverterFactory(emptyInvoiceConverterFactory)
                    addConverterFactory(gsonConverterFactory)
                    baseUrl(vsdcEndpoint)
                    client(TrustAuthority.vsdcOkHttpClient(clientAuthority) ?: return null)
                }.build()
                retrofit.create(ApiService::class.java)
            } catch (e: IllegalArgumentException) {
                throw e
            }
        }

        fun esdc(url: String): ApiServiceESDC? {
            val retrofit: Retrofit?
            return try {
                retrofit = Retrofit.Builder()
                    .baseUrl(url)
                    .addConverterFactory(emptyInvoiceConverterFactory)
                    .addConverterFactory(gsonConverterFactory)
                    .client(TrustAuthority.esdcOkHttpClient())
                    .build()
                retrofit.create(ApiServiceESDC::class.java)
            } catch (e: IllegalArgumentException) {
                null
            }
        }

        fun core(baseUrl: String): ApiFileService? {

            val requestUrl = when {
                baseUrl.trim().endsWith("/") -> baseUrl
                else -> baseUrl.trim().plus("/")
            }

            val retrofit: Retrofit?
            return try {
                retrofit = Retrofit.Builder()
                    .baseUrl(requestUrl)
                    .addConverterFactory(gsonConverterFactory)
                    .client(TrustAuthority.esdcOkHttpClient())
                    .build()
                retrofit.create(ApiFileService::class.java)
            } catch (e: IllegalArgumentException) {
                null
            }
        }
    }
}
