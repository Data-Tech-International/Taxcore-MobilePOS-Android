package online.taxcore.pos.enums

enum class DocumentFunction(val value: String) {
    DEBIT_NOTE("DebitNote"),
    CREDIT_NOTE("CreditNote"),
    CANCELLATION_INVOICE("CancellationInvoice"),
    REPLACEMENT_INVOICE("ReplacementInvoice")
}
