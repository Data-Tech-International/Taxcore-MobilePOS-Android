package online.taxcore.pos.data.models

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EsdcResponseParsingTest {

    private val gson = Gson()

    private fun fixture(name: String): String =
        javaClass.classLoader!!.getResource("esdc/$name")!!.readText()

    @Test
    fun parsesStatus() {
        val status = gson.fromJson(fixture("status.json"), StatusResponse::class.java)

        assertEquals("ZPW5JAR7", status.uid)
        assertEquals(listOf("0100", "0210"), status.gsc)
        assertFalse(status.hasErrors())

        status.gsc = listOf("0210", "2400")
        assertTrue(status.hasErrors())
    }

    @Test
    fun mapsCurrentTaxRatesToLabels() {
        val status = gson.fromJson(fixture("status.json"), StatusResponse::class.java)

        val labels = status.getTaxLabels("RS")

        assertEquals(
            listOf(
                TaxItem("F", 10.0, "ECAL", "%", "0"),
                TaxItem("N", 0.0, "N-TAX", "%", "0"),
                TaxItem("P", 0.6, "PBL", "RSD", "2"),
                TaxItem("E", 6.0, "STT", "%", "0"),
                TaxItem("T", 2.0, "TOTL", "%", "1"),
                TaxItem("A", 9.0, "VAT", "%", "0"),
                TaxItem("B", 0.0, "VAT", "%", "0"),
                TaxItem("D", 15.0, "VAT", "%", "0"),
                TaxItem("C", 0.0, "VAT-EXCL", "%", "0")
            ),
            labels
        )
    }

    @Test
    fun parsesEnvironmentParameters() {
        val env = gson.fromJson(fixture("environment-parameters.json"), EnvResponse::class.java)

        assertEquals("RS", env.country)
        assertEquals("https://tap.sandbox.taxcore.online:443/", env.endpoints.taxpayerAdminPortal)
        assertEquals("https://api.sandbox.taxcore.online:443/", env.endpoints.taxCoreApi)
        assertEquals("https://vsdc.sandbox.taxcore.online:443/", env.endpoints.vsdc)
        assertEquals("https://sandbox.taxcore.online:443/v/?vl=", env.endpoints.root)
    }

    @Test
    fun parsesSignedInvoices() {
        listOf(
            Triple("invoice_v3.json", "ZPW5JAR7-ZPW5JAR7-134", "111/134NS" to 134),
            Triple("invoice_v4.json", "ZPW5JAR7-ZPW5JAR7-136", "113/136NS" to 136)
        ).forEach { (file, invoiceNumber, counters) ->
            val invoice = gson.fromJson(fixture(file), InvoiceResponse::class.java)

            assertEquals(file, invoiceNumber, invoice.invoiceNumber)
            assertEquals(file, counters.first, invoice.invoiceCounter)
            assertEquals(file, counters.second, invoice.totalCounter)
            assertEquals(file, 10.0, invoice.totalAmount, 0.0)
            assertNotNull(file, invoice.journal)
            assertNotNull(file, invoice.verificationQRCode)

            // taxableAmountPerLabel in the v4 tax item is not mapped and is ignored
            val taxItem = invoice.taxItems.single()
            assertEquals(file, "A", taxItem.label)
            assertEquals(file, 9.0, taxItem.rate, 0.0)
            assertEquals(file, "0", taxItem.categoryType)
        }
    }
}
