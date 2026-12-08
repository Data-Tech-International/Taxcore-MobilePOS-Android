package online.taxcore.pos.data.params

import online.taxcore.pos.data.models.ItemV4

class InvoiceRequestV4 {
    var dateOfSupply: String? = null
    var cashier: String? = null
    var buyerId: String? = null
    var buyerCostCenterId: String? = null
    var invoiceType: String = ""
    var invoiceCategory: String = ""
    var documentFunction: String? = null
    var transactionType: String? = ""
    var paymentType: String = ""
    var payment: List<PaymentItemV4> = arrayListOf()
    var invoiceNumber: String? = null
    var referentDocumentNumber: String? = null
    var referentDocumentDT: String? = null
    var items: List<ItemV4> = listOf()
    var invoiceAdditionalFields: Map<String, String>? = null
    var hash: String? = null
}

class PaymentItemV4(
    var amount: Double = 0.0,
    var paymentType: String = "",
    var paymentAdditionalFields: Map<String, String>? = null
)
