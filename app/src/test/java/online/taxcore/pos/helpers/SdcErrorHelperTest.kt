package online.taxcore.pos.helpers

import com.google.gson.JsonSyntaxException
import online.taxcore.pos.R
import online.taxcore.pos.data.models.ErrorResponse
import online.taxcore.pos.helpers.SdcErrorHelper.SignFailure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.EOFException
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException

class SdcErrorHelperTest {

    @Test
    fun failuresBeforeTheRequestIsWrittenAreNotSent() {
        listOf(
            UnknownHostException("sdc.example"),
            ConnectException("Failed to connect"),
            NoRouteToHostException("No route"),
            SSLHandshakeException("Handshake failed")
        ).forEach {
            assertEquals(it.javaClass.simpleName, SignFailure.NOT_SENT, SdcErrorHelper.classifySignFailure(it))
        }
    }

    @Test
    fun otherFailuresHaveUnknownOutcome() {
        listOf(
            SocketTimeoutException("timeout"),
            SocketException("Connection reset"),
            EOFException("End of input"),
            IOException("unexpected end of stream"),
            JsonSyntaxException("Expected BEGIN_OBJECT"),
            SSLException("Connection closed by peer")
        ).forEach {
            assertEquals(
                it.javaClass.simpleName,
                SignFailure.OUTCOME_UNKNOWN,
                SdcErrorHelper.classifySignFailure(it)
            )
        }
    }

    @Test
    fun subclassOfConnectExceptionIsNotSent() {
        class RefusedException : ConnectException("Connection refused")

        assertEquals(SignFailure.NOT_SENT, SdcErrorHelper.classifySignFailure(RefusedException()))
    }

    @Test
    fun knownCodesMapToTheirDescription() {
        assertEquals(R.string.esdc_status_2100, SdcErrorHelper.messageFor("2100"))
        assertEquals(R.string.esdc_status_2110, SdcErrorHelper.messageFor("2110"))
        assertEquals(R.string.esdc_status_2210, SdcErrorHelper.messageFor("2210"))
        assertEquals(R.string.esdc_status_2220, SdcErrorHelper.messageFor("2220"))
        assertEquals(R.string.esdc_status_2805, SdcErrorHelper.messageFor("2805"))
        assertEquals(R.string.esdc_status_2809, SdcErrorHelper.messageFor("2809"))
        assertEquals(R.string.esdc_status_1300, SdcErrorHelper.messageFor("1300"))
        assertEquals(R.string.esdc_status_1999, SdcErrorHelper.messageFor("1999"))
    }

    @Test
    fun codesSeenOnTheServerHaveADescription() {
        listOf("0100", "0210", "2100", "2310", "2800", "2804", "2805", "2807").forEach {
            assertNotNull(it, SdcErrorHelper.messageFor(it))
        }
    }

    @Test
    fun unknownCodeHasNoDescription() {
        assertNull(SdcErrorHelper.messageFor("9999"))
        assertNull(SdcErrorHelper.messageFor(""))
        assertEquals(R.string.error_general, SdcErrorHelper.messageForStatus("9999"))
    }

    @Test
    fun describeListsEveryModelStateEntry() {
        val error = ErrorResponse.parse(
            """
            { "message": "The request is invalid.",
              "modelState": [
                { "property": "invoiceType", "errors": ["2805"] },
                { "property": "items[0].gtin", "errors": ["2803", "9999"] }
              ] }
            """.trimIndent()
        )!!

        val description = SdcErrorHelper.describe(error) { code ->
            if (code == "9999") code else "desc-$code"
        }

        assertEquals(
            "invoiceType: desc-2805\nitems[0].gtin: desc-2803, 9999",
            description
        )
    }

    @Test
    fun describeFallsBackToTheServerMessage() {
        val error = ErrorResponse.parse("""{ "message": "The request is invalid.", "modelState": [] }""")!!

        assertEquals("The request is invalid.", SdcErrorHelper.describe(error) { it })
    }

    @Test
    fun describeIsNullWithoutDetails() {
        val error = ErrorResponse.parse("""{ "modelState": [ { "property": "x", "errors": [] } ] }""")!!

        assertNull(SdcErrorHelper.describe(error) { it })
    }

    @Test
    fun credentialsAreResetOnlyForRejectedCredentials() {
        val validation = ErrorResponse.parse(
            """{ "modelState": [ { "property": "invoiceType", "errors": ["2805"] } ] }"""
        )
        val pinError = ErrorResponse.parse(
            """{ "modelState": [ { "property": "", "errors": ["2100"] } ] }"""
        )

        assertFalse(SdcErrorHelper.isCredentialError(400, "{}", validation))
        assertFalse(SdcErrorHelper.isCredentialError(500, "<html></html>", null))
        assertTrue(SdcErrorHelper.isCredentialError(401, null, null))
        assertTrue(SdcErrorHelper.isCredentialError(403, null, null))
        assertTrue(SdcErrorHelper.isCredentialError(400, "Invalid PAC", null))
        assertTrue(SdcErrorHelper.isCredentialError(400, "{}", pinError))
    }

    @Test
    fun everyPinErrorCodeIsACredentialError() {
        listOf("1500", "2100", "2110").forEach { code ->
            val error = ErrorResponse.parse(
                """{ "modelState": [ { "property": "", "errors": ["$code"] } ] }"""
            )
            assertTrue(code, SdcErrorHelper.isCredentialError(400, "{}", error))
        }
    }

    @Test
    fun unauthorizedAndForbiddenWithEmptyBodyAreCredentialErrors() {
        assertTrue(SdcErrorHelper.isCredentialError(401, "", null))
        assertTrue(SdcErrorHelper.isCredentialError(403, "", null))
    }
}
