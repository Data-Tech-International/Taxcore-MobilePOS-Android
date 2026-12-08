package online.taxcore.pos.data.models

class ItemV4 {
    var name: String = ""
    var gtin: String? = null
    var quantity: Double = 0.000
    var labels: List<String> = arrayListOf()
    var unitPrice: Double = 0.00
    var totalAmount: Double = 0.00
    var unitPriceTaxExcluded: Double = 0.0000
    var taxableAmount: Double = 0.0000
    var itemAdditionalFields: Map<String, String>? = null
}
