package online.taxcore.pos.enums

enum class InvoiceCategory(val value: String, val requiresBuyerId: Boolean) {
    B2C("B2C", false),
    B2B("B2B", true),
    B2G("B2G", true),
    G2C("G2C", false),
    G2B("G2B", true),
    G2G("G2G", true)
}
