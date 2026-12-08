package online.taxcore.pos.data.services

import okhttp3.ResponseBody
import online.taxcore.pos.AppSession
import online.taxcore.pos.data.api.APIClient
import online.taxcore.pos.data.api.handleCertificates.ClientAuthority
import online.taxcore.pos.data.local.TaxesManager
import online.taxcore.pos.data.models.EnvResponse
import online.taxcore.pos.data.models.StatusResponse
import online.taxcore.pos.enums.ProtocolVersion
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response
import java.io.IOException

enum class SdcErrorType {
    /** The SDC client could not be created from the address or certificate */
    INVALID_ADDRESS,

    /** The request failed before a response was received */
    NETWORK,

    /** HTTP 401/403 or a PAC error */
    AUTH,

    /** Any other non-2xx response, detail is the HTTP status code */
    HTTP,

    /** The SDC status reports an error, detail is the status code */
    STATUS,

    /** A 2xx response without a body */
    INVALID_RESPONSE,

    /** The tax rates could not be saved */
    STORAGE
}

object SdcService {

    fun pingEsdcServer(
        endpoint: String,
        protocolVersion: ProtocolVersion,
        onStart: () -> Unit,
        onSuccess: () -> Unit,
        onError: (message: String?) -> Unit,
        onEnd: () -> Unit
    ) {

        onStart()

        val esdcService = APIClient.esdc(endpoint)
        val pingRequest = esdcService?.attention(protocolVersion.value)

        if (pingRequest == null) {
            onError(null)
            onEnd()
            return
        }

        pingRequest.enqueue(object : Callback<ResponseBody> {
            override fun onFailure(call: Call<ResponseBody>, t: Throwable) {
                onError(null)
                onEnd()
            }

            override fun onResponse(call: Call<ResponseBody>, response: Response<ResponseBody>) {
                if (response.isSuccessful) {
                    onSuccess()
                    return onEnd()
                }

                onError("")
                onEnd()
            }
        })
    }

    fun fetchEsdcConfiguration(
        endpoint: String,
        protocolVersion: ProtocolVersion,
        onStart: () -> Unit,
        onSuccessEnv: (res: EnvResponse) -> Unit,
        onSuccessStatus: (res: StatusResponse) -> Unit,
        onError: (type: SdcErrorType, detail: String?) -> Unit,
        onEnd: () -> Unit
    ) {

        onStart()

        val apiServer = APIClient.esdc(endpoint)

        if (apiServer == null) {
            onError(SdcErrorType.INVALID_ADDRESS, null)
            onEnd()
            return
        }

        val statusCall = apiServer.fetchStatus(protocolVersion.value)
        statusCall.enqueue(object : Callback<StatusResponse> {
            override fun onFailure(call: Call<StatusResponse>, t: Throwable) {
                onError(SdcErrorType.NETWORK, null)
                onEnd()
            }

            override fun onResponse(
                call: Call<StatusResponse>,
                response: Response<StatusResponse>
            ) {

                if (response.code() != 200) {
                    onError(httpErrorType(response), response.code().toString())
                    return onEnd()
                }

                val statusResponse = response.body()
                if (statusResponse == null) {
                    onError(SdcErrorType.INVALID_RESPONSE, null)
                    return onEnd()
                }

                if (statusResponse.hasErrors()) {
                    val errorCode = statusResponse.gsc.first { it.startsWith("2") }
                    onError(SdcErrorType.STATUS, errorCode)
                    onEnd()
                    return
                }

                val envRequest = apiServer.fetchEnvParams(protocolVersion.value)
                envRequest.enqueue(object : Callback<EnvResponse> {
                    override fun onFailure(call: Call<EnvResponse>, t: Throwable) {
                        onError(SdcErrorType.NETWORK, null)
                        onEnd()
                    }

                    override fun onResponse(
                        call: Call<EnvResponse>,
                        response: Response<EnvResponse>
                    ) {
                        if (response.isSuccessful.not()) {
                            onError(httpErrorType(response), response.code().toString())
                            onEnd()
                            return
                        }

                        val environment = response.body()
                        if (environment == null) {
                            onError(SdcErrorType.INVALID_RESPONSE, null)
                            return onEnd()
                        }

                        val activeTaxItems = statusResponse.getTaxLabels(environment.country)

                        if (TaxesManager.replaceActiveTaxItems(activeTaxItems).not()) {
                            onError(SdcErrorType.STORAGE, null)
                            return onEnd()
                        }

                        AppSession.let {
                            it.isAppConfigured = true
                            it.shouldAskForConfiguration = false
                        }

                        onSuccessStatus(statusResponse)
                        onSuccessEnv(environment)
                        onEnd()
                    }
                })
            }
        })
    }

    fun fetchVsdcConfiguration(
        clientAuthority: ClientAuthority,
        pac: String,
        protocolVersion: ProtocolVersion,
        onStart: () -> Unit,
        onSuccessStatus: (StatusResponse: StatusResponse) -> Unit,
        onSuccessEnv: (res: EnvResponse) -> Unit,
        onError: (type: SdcErrorType, detail: String?) -> Unit,
        onEnd: () -> Unit
    ) {
        onStart()

        // Building the client reads the V-SDC address from the certificate and
        // sets up TLS; it throws on a broken certificate or address
        val apiServer = try {
            APIClient.vsdc(clientAuthority)
        } catch (e: Exception) {
            null
        }

        if (apiServer == null) {
            onError(SdcErrorType.INVALID_ADDRESS, null)
            onEnd()
            return
        }

        val call = apiServer.fetchEnvParams(protocolVersion.value, pac)
        call.enqueue(object : Callback<EnvResponse> {
            override fun onFailure(call: Call<EnvResponse>, t: Throwable) {
                onError(SdcErrorType.NETWORK, null)
                onEnd()
            }

            override fun onResponse(call: Call<EnvResponse>, response: Response<EnvResponse>) {
                if (response.isSuccessful.not()) {
                    onError(httpErrorType(response), response.code().toString())
                    onEnd()
                    return
                }

                val environment = response.body()
                if (environment == null) {
                    onError(SdcErrorType.INVALID_RESPONSE, null)
                    return onEnd()
                }

                val statusCall = apiServer.getTaxes(protocolVersion.value, pac)
                statusCall.enqueue(object : Callback<StatusResponse> {
                    override fun onFailure(call: Call<StatusResponse>, t: Throwable) {
                        onError(SdcErrorType.NETWORK, null)
                        onEnd()
                    }

                    override fun onResponse(
                        call: Call<StatusResponse>,
                        response: Response<StatusResponse>
                    ) {
                        if (response.isSuccessful.not()) {
                            onError(httpErrorType(response), response.code().toString())
                            onEnd()
                            return
                        }

                        val statusResponse = response.body()
                        if (statusResponse == null) {
                            onError(SdcErrorType.INVALID_RESPONSE, null)
                            return onEnd()
                        }

                        val taxes =
                            statusResponse.getTaxLabels(environment.country)

                        // Remove previous taxes from DB
                        if (TaxesManager.replaceActiveTaxItems(taxes).not()) {
                            onError(SdcErrorType.STORAGE, null)
                            return onEnd()
                        }

                        AppSession.let {
                            it.shouldAskForConfiguration = false
                            it.isAppConfigured = true
                            it.resetSessionCredentials()
                            it.pacCode = pac
                        }

                        onSuccessEnv(environment)
                        onSuccessStatus(statusResponse)
                        onEnd()
                    }
                })

            }
        })

    }

    private fun httpErrorType(response: Response<*>): SdcErrorType {
        if (response.code() == 401 || response.code() == 403) return SdcErrorType.AUTH

        val errorBody = try {
            response.errorBody()?.string()
        } catch (e: IOException) {
            null
        }

        return if (errorBody?.contains("PAC") == true) SdcErrorType.AUTH else SdcErrorType.HTTP
    }
}
