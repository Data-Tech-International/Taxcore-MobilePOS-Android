package online.taxcore.pos.data.api

import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import online.taxcore.pos.data.models.ErrorResponse
import online.taxcore.pos.data.models.Item
import online.taxcore.pos.data.models.ItemV4
import online.taxcore.pos.data.params.InvoiceRequest
import online.taxcore.pos.data.params.InvoiceRequestV4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ApiServiceESDCTest {

    private val versions = listOf("v3", "v4")
    private val requestId = "0123456789abcdef0123456789abcdef"

    private lateinit var server: MockWebServer
    private lateinit var service: ApiServiceESDC

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        service = APIClient.esdc(server.url("/").toString())!!
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun fixture(name: String): String =
        javaClass.classLoader!!.getResource("esdc/$name")!!.readText()

    private fun enqueue(body: String, code: Int = 200) {
        server.enqueue(MockResponse.Builder().code(code).body(body).build())
    }

    private fun takeRequest(): RecordedRequest = server.takeRequest()

    @Test
    fun createInvoiceV3SendsRequestIdAndJson() {
        versions.forEach { version ->
            enqueue(fixture("invoice_v3.json"))

            val res = service.createInvoice(
                version,
                requestId,
                InvoiceRequest().apply { items = listOf(Item().apply { name = "Test item" }) }
            ).execute()

            val request = takeRequest()
            assertEquals("POST", request.method)
            assertEquals("/api/$version/invoices", request.url.encodedPath)
            assertEquals(requestId, request.headers["RequestId"])
            assertTrue(request.headers["Content-Type"]!!.startsWith("application/json"))
            assertTrue(request.body!!.utf8().contains("\"items\":[{\"name\":\"Test item\""))
            assertTrue(res.isSuccessful)
            assertEquals("ZPW5JAR7-ZPW5JAR7-134", res.body()!!.invoiceNumber)
        }
    }

    @Test
    fun createInvoiceV4SendsRequestIdAndJson() {
        versions.forEach { version ->
            enqueue(fixture("invoice_v4.json"))

            val res = service.createInvoiceV4(
                version,
                requestId,
                InvoiceRequestV4().apply {
                    invoiceCategory = "B2C"
                    items = listOf(ItemV4().apply { name = "Test item" })
                }
            ).execute()

            val request = takeRequest()
            assertEquals("POST", request.method)
            assertEquals("/api/$version/invoices", request.url.encodedPath)
            assertEquals(requestId, request.headers["RequestId"])
            assertTrue(request.headers["Content-Type"]!!.startsWith("application/json"))
            assertTrue(request.body!!.utf8().contains("\"invoiceCategory\":\"B2C\""))
            assertTrue(res.isSuccessful)
            assertEquals("ZPW5JAR7-ZPW5JAR7-136", res.body()!!.invoiceNumber)
        }
    }

    @Test
    fun verifyPinSendsJsonStringAndParsesStatus() {
        versions.forEach { version ->
            enqueue("\"0100\"")
            enqueue("\"2100\"")

            val ok = service.verifyPin(version, "4457").execute()
            val okRequest = takeRequest()
            val wrong = service.verifyPin(version, "1111").execute()
            takeRequest()

            assertEquals("POST", okRequest.method)
            assertEquals("/api/$version/pin", okRequest.url.encodedPath)
            assertEquals("\"4457\"", okRequest.body!!.utf8())
            assertTrue(okRequest.headers["Content-Type"]!!.startsWith("application/json"))
            assertEquals("0100", ok.body())
            assertEquals("2100", wrong.body())
        }
    }

    @Test
    fun getInvoiceLooksUpTheRequestId() {
        versions.forEach { version ->
            enqueue(fixture("invoice_lookup_v3.json"))

            val res = service.getInvoice(version, requestId).execute()

            val request = takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/api/$version/invoices/$requestId", request.url.encodedPath)
            assertTrue(res.isSuccessful)
            assertEquals("ZPW5JAR7-ZPW5JAR7-134", res.body()!!.invoiceNumber)
            assertEquals("2026-12-05T03:35:13", res.body()!!.sdcDateTime)
        }
    }

    @Test
    fun getInvoiceNotFoundIsANullBody() {
        enqueue("null")
        enqueue("")

        val jsonNull = service.getInvoice("v4", requestId).execute()
        val empty = service.getInvoice("v4", requestId).execute()

        assertTrue(jsonNull.isSuccessful)
        assertNull(jsonNull.body())
        assertTrue(empty.isSuccessful)
        assertNull(empty.body())
    }

    @Test
    fun fetchStatusEnvParamsAndAttention() {
        versions.forEach { version ->
            enqueue(fixture("status.json"))
            enqueue(fixture("environment-parameters.json"))
            enqueue("", code = 200)

            val status = service.fetchStatus(version).execute()
            val statusRequest = takeRequest()
            val env = service.fetchEnvParams(version).execute()
            val envRequest = takeRequest()
            val attention = service.attention(version).execute()
            val attentionRequest = takeRequest()

            assertEquals("GET", statusRequest.method)
            assertEquals("/api/$version/status", statusRequest.url.encodedPath)
            assertEquals("ZPW5JAR7", status.body()!!.uid)

            assertEquals("GET", envRequest.method)
            assertEquals("/api/$version/environment-parameters", envRequest.url.encodedPath)
            assertEquals("RS", env.body()!!.country)

            assertEquals("GET", attentionRequest.method)
            assertEquals("/api/$version/attention", attentionRequest.url.encodedPath)
            assertTrue(attention.isSuccessful)
        }
    }

    @Test
    fun validationErrorIsNotSuccessfulAndParses() {
        enqueue(
            """{"message":"Bad Request","modelState":[{"property":"requestId","errors":["2804"]}]}""",
            code = 400
        )

        val res = service.createInvoice("v3", "$requestId-123", InvoiceRequest()).execute()
        takeRequest()

        assertFalse(res.isSuccessful)
        assertEquals(400, res.code())
        val error = ErrorResponse.parse(res.errorBody()!!.string())
        assertNotNull(error)
        assertEquals("Bad Request", error!!.message)
        assertEquals("requestId", error.modelState.single().property)
        assertEquals(listOf("2804"), error.errorCodes)
    }
}
