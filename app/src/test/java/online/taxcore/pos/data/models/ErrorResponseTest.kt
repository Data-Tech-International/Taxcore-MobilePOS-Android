package online.taxcore.pos.data.models

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ErrorResponseTest {

    @Test
    fun parsesCamelCaseBody() {
        val body = """
            { "message": "The request is invalid.",
              "modelState": [
                { "property": "invoiceType", "errors": ["2805"] },
                { "property": "items[0].gtin", "errors": ["2803", "2801"] }
              ] }
        """.trimIndent()

        val error = ErrorResponse.parse(body)

        assertNotNull(error)
        assertEquals("The request is invalid.", error!!.message)
        assertEquals(2, error.modelState.size)
        assertEquals("invoiceType", error.modelState[0].property)
        assertEquals(listOf("2805"), error.modelState[0].errors)
        assertEquals("items[0].gtin", error.modelState[1].property)
        assertEquals(listOf("2803", "2801"), error.modelState[1].errors)
        assertEquals(listOf("2805", "2803", "2801"), error.errorCodes)
    }

    @Test
    fun parsesServerValidationBodies() {
        listOf(
            "items[0].labels[0]" to "2310",
            "items" to "2807",
            "invoiceType" to "2805",
            "referentDocumentNumber" to "2800",
            "buyerId" to "2800",
            "invoiceCategory" to "2805",
            "documentFunction" to "2805",
            "requestId" to "2804"
        ).forEach { (property, code) ->
            val body = """{"message":"Bad Request","modelState":[{"property":"$property","errors":["$code"]}]}"""

            val error = ErrorResponse.parse(body)

            assertNotNull(body, error)
            assertEquals(body, "Bad Request", error!!.message)
            assertEquals(body, property, error.modelState.single().property)
            assertEquals(body, listOf(code), error.errorCodes)
        }
    }

    @Test
    fun parsesPascalCaseBody() {
        val body = """
            { "Message": "The request is invalid.",
              "ModelState": [ { "Property": "buyerId", "Errors": ["2800"] } ] }
        """.trimIndent()

        val error = ErrorResponse.parse(body)

        assertNotNull(error)
        assertEquals("The request is invalid.", error!!.message)
        assertEquals("buyerId", error.modelState.single().property)
        assertEquals(listOf("2800"), error.modelState.single().errors)
    }

    @Test
    fun parsesMessageOnlyBody() {
        val error = ErrorResponse.parse("""{ "message": "Authorization has been denied." }""")

        assertNotNull(error)
        assertEquals("Authorization has been denied.", error!!.message)
        assertTrue(error.modelState.isEmpty())
    }

    @Test
    fun htmlBodyIsNotParsed() {
        val body = "<!DOCTYPE html><html><body><h3>Service unavailable</h3></body></html>"

        assertNull(ErrorResponse.parse(body))
    }

    @Test
    fun emptyAndNullBodyAreNotParsed() {
        assertNull(ErrorResponse.parse(null))
        assertNull(ErrorResponse.parse(""))
        assertNull(ErrorResponse.parse("   "))
    }

    @Test
    fun nonObjectJsonIsNotParsed() {
        assertNull(ErrorResponse.parse("\"2100\""))
        assertNull(ErrorResponse.parse("[1, 2]"))
        assertNull(ErrorResponse.parse("null"))
    }

    @Test
    fun malformedModelStateIsIgnored() {
        val body = """{ "message": "Bad", "modelState": [ "oops", { "errors": "2805" } ] }"""

        val error = ErrorResponse.parse(body)

        assertNotNull(error)
        assertEquals("Bad", error!!.message)
        assertEquals(1, error.modelState.size)
        assertEquals("", error.modelState[0].property)
        assertTrue(error.modelState[0].errors.isEmpty())
    }
}
