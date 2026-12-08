package online.taxcore.pos.data.params

import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import online.taxcore.pos.data.models.Item
import online.taxcore.pos.data.models.ItemV4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InvoiceRequestSerializationTest {

    private val gson = GsonBuilder().serializeNulls().create()

    private val v3Fields = setOf(
        "cashier", "buyerId", "buyerCostCenterId", "invoiceType", "transactionType",
        "paymentType", "payment", "invoiceNumber", "referentDocumentNumber",
        "referentDocumentDT", "items", "hash"
    )
    private val v3PaymentFields = setOf("amount", "paymentType")
    private val v3ItemFields = setOf("name", "gtin", "quantity", "labels", "unitPrice", "totalAmount")

    private fun toJson(value: Any): JsonObject = JsonParser.parseString(gson.toJson(value)).asJsonObject

    @Test
    fun v3RequestHasTheFieldsTheServerAccepts() {
        val request = InvoiceRequest().apply {
            payment = listOf(PaymentItem(10.0, "Cash"))
            items = listOf(Item())
        }

        val json = toJson(request)

        assertEquals(v3Fields, json.keySet())
        assertEquals(v3PaymentFields, json.getAsJsonArray("payment")[0].asJsonObject.keySet())
        assertEquals(v3ItemFields, json.getAsJsonArray("items")[0].asJsonObject.keySet())
    }

    @Test
    fun v4RequestHasTheFieldsTheServerAccepts() {
        val request = InvoiceRequestV4().apply {
            payment = listOf(PaymentItemV4(10.0, "Cash"))
            items = listOf(ItemV4())
        }

        val json = toJson(request)

        assertEquals(
            v3Fields + setOf("dateOfSupply", "invoiceCategory", "documentFunction", "invoiceAdditionalFields"),
            json.keySet()
        )
        assertEquals(
            v3PaymentFields + "paymentAdditionalFields",
            json.getAsJsonArray("payment")[0].asJsonObject.keySet()
        )
        assertEquals(
            v3ItemFields + setOf("unitPriceTaxExcluded", "taxableAmount", "itemAdditionalFields"),
            json.getAsJsonArray("items")[0].asJsonObject.keySet()
        )
    }

    @Test
    fun nullsAreWrittenAsJsonNull() {
        val v3 = toJson(InvoiceRequest().apply { items = listOf(Item()) })
        val v4 = toJson(
            InvoiceRequestV4().apply {
                payment = listOf(PaymentItemV4())
                items = listOf(ItemV4())
            }
        )

        listOf("cashier", "buyerId", "buyerCostCenterId", "invoiceNumber",
            "referentDocumentNumber", "referentDocumentDT", "hash").forEach {
            assertTrue(it, v3.get(it).isJsonNull)
            assertTrue(it, v4.get(it).isJsonNull)
        }
        assertTrue(v3.getAsJsonArray("items")[0].asJsonObject.get("gtin").isJsonNull)

        listOf("dateOfSupply", "documentFunction", "invoiceAdditionalFields").forEach {
            assertTrue(it, v4.get(it).isJsonNull)
        }
        assertTrue(v4.getAsJsonArray("payment")[0].asJsonObject.get("paymentAdditionalFields").isJsonNull)
        assertTrue(v4.getAsJsonArray("items")[0].asJsonObject.get("itemAdditionalFields").isJsonNull)
    }
}
