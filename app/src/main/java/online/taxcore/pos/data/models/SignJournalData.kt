package online.taxcore.pos.data.models

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonParser

/**
 * Journal fields of one sign attempt, taken from the form when signing starts.
 * Persisted with the pending sign request id, so an invoice recovered later is
 * stored with the sale it belongs to.
 *
 * [itemsJson] is the selected items serialized like Journal.invoiceItemsData
 * (GsonBuilder().create().toJson(items)), so it is stored in the journal as is.
 */
class SignJournalData(
    val buyerId: String,
    val paymentType: String,
    val transactionType: String,
    val invoiceType: String,
    val buyerCostCenter: String,
    val itemsJson: String
) {

    fun toJson(): String = Gson().toJson(this)

    /**
     * Same sale when buyer, cost center, invoice/transaction/payment type and the items
     * (name, barcode, quantity, price, tax labels, in order) are equal.
     * Item uuid, favorite and selection flags are ignored.
     */
    fun isSameSale(other: SignJournalData): Boolean {
        if (buyerId != other.buyerId) return false
        if (buyerCostCenter != other.buyerCostCenter) return false
        if (invoiceType != other.invoiceType) return false
        if (transactionType != other.transactionType) return false
        if (paymentType != other.paymentType) return false

        val items = saleItems(itemsJson) ?: return false
        val otherItems = saleItems(other.itemsJson) ?: return false

        return items == otherItems
    }

    private data class SaleItem(
        val name: String?,
        val barcode: String?,
        val quantity: Double?,
        val price: Double?,
        val taxLabels: List<String?>
    )

    companion object {

        /** Used when the persisted data is missing or broken: no metadata, no items */
        val EMPTY = SignJournalData("", "", "", "", "", "[]")

        /** Null when the JSON is missing or not a complete SignJournalData */
        fun fromJson(json: String?): SignJournalData? {
            if (json.isNullOrBlank()) return null

            val data = try {
                Gson().fromJson(json, SignJournalData::class.java)
            } catch (e: RuntimeException) {
                return null
            } ?: return null

            // Gson skips Kotlin null checks, a missing field arrives as null
            @Suppress("SENSELESS_COMPARISON")
            val isComplete = data.buyerId != null && data.paymentType != null &&
                    data.transactionType != null && data.invoiceType != null &&
                    data.buyerCostCenter != null && data.itemsJson != null

            return if (isComplete && saleItems(data.itemsJson) != null) data else null
        }

        private fun saleItems(itemsJson: String): List<SaleItem>? {
            val items = try {
                JsonParser.parseString(itemsJson)
            } catch (e: RuntimeException) {
                return null
            }

            if (!items.isJsonArray) return null

            return items.asJsonArray.map { element ->
                if (!element.isJsonObject) return null
                val item = element.asJsonObject

                SaleItem(
                    name = item.get("name").stringOrNull(),
                    barcode = item.get("barcode").stringOrNull(),
                    quantity = item.get("quantity").doubleOrNull(),
                    price = item.get("price").doubleOrNull(),
                    taxLabels = (item.get("tax") as? JsonArray)
                        ?.map { tax -> if (tax.isJsonObject) tax.asJsonObject.get("code").stringOrNull() else null }
                        .orEmpty()
                )
            }
        }

        private fun JsonElement?.stringOrNull(): String? =
            if (this != null && isJsonPrimitive) asString else null

        private fun JsonElement?.doubleOrNull(): Double? =
            if (this != null && isJsonPrimitive && asJsonPrimitive.isNumber) asDouble else null
    }
}
