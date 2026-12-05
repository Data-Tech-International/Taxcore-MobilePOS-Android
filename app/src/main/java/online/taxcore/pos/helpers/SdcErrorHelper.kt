package online.taxcore.pos.helpers

import android.content.Context
import androidx.annotation.StringRes
import online.taxcore.pos.R
import online.taxcore.pos.data.models.ErrorResponse
import online.taxcore.pos.data.services.SdcErrorType
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

object SdcErrorHelper {

    // PIN Not OK, Card Locked, Pin Code Required
    private val PIN_ERROR_CODES = setOf("2100", "2110", "1500")

    enum class SignFailure {
        /** The request never reached the SDC, so the invoice was not signed */
        NOT_SENT,

        /** The request may have reached the SDC, the invoice may be signed */
        OUTCOME_UNKNOWN
    }

    /**
     * Only failures that happen before the HTTP request can be written are NOT_SENT
     * (name lookup, TCP connect, TLS handshake).
     * Every timeout counts as unknown: a connect timeout can not be told apart
     * from a read timeout reliably.
     */
    fun classifySignFailure(t: Throwable): SignFailure = when (t) {
        is UnknownHostException,
        is ConnectException,
        is NoRouteToHostException,
        is SSLHandshakeException -> SignFailure.NOT_SENT

        else -> SignFailure.OUTCOME_UNKNOWN
    }

    /** Localized description of a TaxCore status, warning or error code; null when unknown */
    @StringRes
    fun messageFor(code: String): Int? = when (code) {
        "0000" -> R.string.esdc_status_0000
        "0100" -> R.string.esdc_status_0100
        "0210" -> R.string.esdc_status_0210
        "0220" -> R.string.esdc_status_0220
        "1100" -> R.string.esdc_status_1100
        "1300" -> R.string.esdc_status_1300
        "1400" -> R.string.esdc_status_1400
        "1500" -> R.string.esdc_status_1500
        "1999" -> R.string.esdc_status_1999
        "2100" -> R.string.esdc_status_2100
        "2110" -> R.string.esdc_status_2110
        "2210" -> R.string.esdc_status_2210
        "2220" -> R.string.esdc_status_2220
        "2230" -> R.string.esdc_status_2230
        "2310" -> R.string.esdc_status_2310
        "2400" -> R.string.esdc_status_2400
        "2800" -> R.string.esdc_status_2800
        "2801" -> R.string.esdc_status_2801
        "2802" -> R.string.esdc_status_2802
        "2803" -> R.string.esdc_status_2803
        "2804" -> R.string.esdc_status_2804
        "2805" -> R.string.esdc_status_2805
        "2806" -> R.string.esdc_status_2806
        "2807" -> R.string.esdc_status_2807
        "2808" -> R.string.esdc_status_2808
        "2809" -> R.string.esdc_status_2809
        else -> null
    }

    @StringRes
    fun messageForStatus(code: String): Int = messageFor(code) ?: R.string.error_general

    /**
     * One line per modelState entry: "<property>: <description>, <description>",
     * falling back to the server message. Null when the error has neither.
     */
    fun describe(error: ErrorResponse, describeCode: (code: String) -> String): String? {
        val lines = error.modelState
            .filter { it.errors.isNotEmpty() }
            .map { entry ->
                val descriptions = entry.errors.joinToString(", ") { describeCode(it) }
                if (entry.property.isBlank()) descriptions else "${entry.property}: $descriptions"
            }

        if (lines.isNotEmpty()) return lines.joinToString("\n")

        return error.message?.takeIf { it.isNotBlank() }
    }

    /** PAC/PIN credentials are reset only when the SDC rejected them */
    fun isCredentialError(httpCode: Int, errorBody: String?, error: ErrorResponse?): Boolean {
        if (httpCode == 401 || httpCode == 403) return true
        if (isPacError(errorBody)) return true
        return error?.errorCodes.orEmpty().any { it in PIN_ERROR_CODES }
    }

    fun isPacError(errorBody: String?): Boolean = errorBody?.contains("PAC") == true

    /** Localized text for a configuration request failure reported by SdcService */
    fun configErrorMessage(
        context: Context,
        type: SdcErrorType,
        detail: String?,
        isVsdc: Boolean
    ): String = when (type) {
        SdcErrorType.INVALID_ADDRESS -> context.getString(
            if (isVsdc) R.string.error_invalid_vsdc else R.string.toast_esdc_address_invalid
        )

        SdcErrorType.NETWORK -> context.getString(R.string.error_sdc_network)
        SdcErrorType.AUTH -> context.getString(R.string.error_provide_valid_pac)
        SdcErrorType.HTTP -> detail?.toIntOrNull()
            ?.let { context.getString(R.string.error_general_with_code, it) }
            ?: context.getString(R.string.error_general)

        SdcErrorType.STATUS -> context.getString(messageForStatus(detail.orEmpty()))
        SdcErrorType.INVALID_RESPONSE,
        SdcErrorType.STORAGE -> context.getString(R.string.error_general)
    }
}
