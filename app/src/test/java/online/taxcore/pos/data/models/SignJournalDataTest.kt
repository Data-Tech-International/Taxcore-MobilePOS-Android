package online.taxcore.pos.data.models

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SignJournalDataTest {

    // Shape of GsonBuilder().create().toJson(List<data.realm.Item>)
    private fun itemJson(
        uuid: String = "u1",
        name: String = "Bread",
        quantity: Double = 2.0,
        price: Double = 1.5,
        taxes: List<String> = listOf("A"),
        isFavorite: Boolean = false
    ): String {
        val tax = taxes.joinToString(",") {
            """{"name":"VAT","code":"$it","isChecked":false,"rate":0.0,"value":""}"""
        }
        return """{"uuid":"$uuid","name":"$name","tax":[$tax],"barcode":"12345678",""" +
                """"price":$price,"quantity":$quantity,"type":"Catalog",""" +
                """"isSelected":false,"isFavorite":$isFavorite}"""
    }

    private fun data(
        items: List<String> = listOf(itemJson()),
        buyerId: String = "",
        paymentType: String = "cash",
        invoiceType: String = "normal",
        transactionType: String = "sale",
        buyerCostCenter: String = ""
    ) = SignJournalData(
        buyerId = buyerId,
        paymentType = paymentType,
        transactionType = transactionType,
        invoiceType = invoiceType,
        buyerCostCenter = buyerCostCenter,
        itemsJson = items.joinToString(",", "[", "]")
    )

    @Test
    fun jsonRoundTrip() {
        val original = data(buyerId = "123456789", buyerCostCenter = "CC1")

        val restored = SignJournalData.fromJson(original.toJson())

        assertNotNull(restored)
        assertEquals("123456789", restored!!.buyerId)
        assertEquals("CC1", restored.buyerCostCenter)
        assertEquals("cash", restored.paymentType)
        assertEquals("sale", restored.transactionType)
        assertEquals("normal", restored.invoiceType)
        assertEquals(original.itemsJson, restored.itemsJson)
        assertTrue(restored.isSameSale(original))
    }

    @Test
    fun missingOrBrokenJsonIsNull() {
        assertNull(SignJournalData.fromJson(null))
        assertNull(SignJournalData.fromJson(""))
        assertNull(SignJournalData.fromJson("not json"))
        assertNull(SignJournalData.fromJson("[]"))
        // fields missing
        assertNull(SignJournalData.fromJson("""{"buyerId":"1"}"""))
        // items not a list
        assertNull(
            SignJournalData.fromJson(
                """{"buyerId":"","paymentType":"cash","transactionType":"sale",""" +
                        """"invoiceType":"normal","buyerCostCenter":"","itemsJson":"oops"}"""
            )
        )
    }

    @Test
    fun sameSaleIgnoresItemIdentityAndFlags() {
        val persisted = data(items = listOf(itemJson(uuid = "u1", isFavorite = false)))
        val current = data(items = listOf(itemJson(uuid = "u2", isFavorite = true)))

        assertTrue(persisted.isSameSale(current))
    }

    @Test
    fun differentItemsAreDifferentSales() {
        val persisted = data()

        assertFalse(persisted.isSameSale(data(items = listOf(itemJson(quantity = 3.0)))))
        assertFalse(persisted.isSameSale(data(items = listOf(itemJson(price = 1.6)))))
        assertFalse(persisted.isSameSale(data(items = listOf(itemJson(name = "Milk")))))
        assertFalse(persisted.isSameSale(data(items = listOf(itemJson(taxes = listOf("B"))))))
        assertFalse(persisted.isSameSale(data(items = listOf(itemJson(), itemJson(uuid = "u3")))))
        assertFalse(persisted.isSameSale(data(items = emptyList())))
    }

    @Test
    fun differentHeaderFieldsAreDifferentSales() {
        val persisted = data()

        assertFalse(persisted.isSameSale(data(buyerId = "123456789")))
        assertFalse(persisted.isSameSale(data(buyerCostCenter = "CC1")))
        assertFalse(persisted.isSameSale(data(paymentType = "card")))
        assertFalse(persisted.isSameSale(data(invoiceType = "training")))
        assertFalse(persisted.isSameSale(data(transactionType = "refund")))
    }

    @Test
    fun itemOrderMatters() {
        val bread = itemJson(name = "Bread")
        val milk = itemJson(name = "Milk")

        assertFalse(data(items = listOf(bread, milk)).isSameSale(data(items = listOf(milk, bread))))
    }

    @Test
    fun wholeNumberQuantityEqualsItsDecimalForm() {
        val decimal = data(items = listOf(itemJson(quantity = 1.0)))
        val whole = data(items = listOf(itemJson(quantity = 1.0).replace("\"quantity\":1.0", "\"quantity\":1")))

        assertTrue(decimal.isSameSale(whole))
    }

    @Test
    fun itemWithoutTaxReadsAsEmptyLabels() {
        val withoutTax = data(items = listOf("""{"name":"Bread","barcode":"12345678","price":1.5,"quantity":2.0}"""))
        val emptyTax = data(items = listOf(itemJson(taxes = emptyList())))

        assertTrue(withoutTax.isSameSale(emptyTax))
        assertFalse(withoutTax.isSameSale(data()))
    }

    @Test
    fun emptyDataIsNeverTheSameSaleAsAFilledForm() {
        assertFalse(SignJournalData.EMPTY.isSameSale(data()))
    }
}
