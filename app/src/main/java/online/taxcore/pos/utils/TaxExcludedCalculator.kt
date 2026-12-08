package online.taxcore.pos.utils

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

object TaxExcludedCalculator {

    const val TAX_ON_NET = "0"
    const val TAX_ON_TOTAL = "1"
    const val AMOUNT_PER_QUANTITY = "2"

    class LabelRate(val rate: Double, val categoryType: String)

    class Result(val unitPriceTaxExcluded: Double, val taxableAmount: Double)

    fun calculate(totalAmount: Double, quantity: Double, rates: List<LabelRate>): Result {
        val hundred = BigDecimal(100)
        val qty = BigDecimal.valueOf(quantity)

        fun sumOf(categoryType: String): BigDecimal = rates
            .filter { it.categoryType == categoryType }
            .fold(BigDecimal.ZERO) { sum, it -> sum + BigDecimal.valueOf(it.rate) }

        val withoutAmountPerQuantity =
            BigDecimal.valueOf(totalAmount) - sumOf(AMOUNT_PER_QUANTITY) * qty
        val withoutTaxOnTotal = (withoutAmountPerQuantity * hundred)
            .divide(hundred + sumOf(TAX_ON_TOTAL), MathContext.DECIMAL128)
        val net = (withoutTaxOnTotal * hundred)
            .divide(hundred + sumOf(TAX_ON_NET), MathContext.DECIMAL128)

        val unitPriceTaxExcluded = net.divide(qty, MathContext.DECIMAL128)
            .setScale(4, RoundingMode.HALF_UP)

        return Result(
            unitPriceTaxExcluded = unitPriceTaxExcluded.toDouble(),
            taxableAmount = (unitPriceTaxExcluded * qty).setScale(4, RoundingMode.HALF_UP).toDouble()
        )
    }
}
