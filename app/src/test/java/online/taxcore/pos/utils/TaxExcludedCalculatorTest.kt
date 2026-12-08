package online.taxcore.pos.utils

import java.math.BigDecimal
import java.math.RoundingMode
import online.taxcore.pos.utils.TaxExcludedCalculator.AMOUNT_PER_QUANTITY
import online.taxcore.pos.utils.TaxExcludedCalculator.LabelRate
import online.taxcore.pos.utils.TaxExcludedCalculator.TAX_ON_NET
import online.taxcore.pos.utils.TaxExcludedCalculator.TAX_ON_TOTAL
import org.junit.Assert.assertEquals
import org.junit.Test

class TaxExcludedCalculatorTest {

    @Test
    fun taxOnNet() {
        val result = TaxExcludedCalculator.calculate(
            totalAmount = 21.32,
            quantity = 2.0,
            rates = listOf(LabelRate(9.0, TAX_ON_NET))
        )

        assertEquals(19.5596, result.taxableAmount, 0.0)
        assertEquals(9.7798, result.unitPriceTaxExcluded, 0.0)
    }

    @Test
    fun taxOnNetAndTaxOnTotal() {
        val result = TaxExcludedCalculator.calculate(
            totalAmount = 10.0,
            quantity = 1.0,
            rates = listOf(
                LabelRate(5.0, TAX_ON_NET),
                LabelRate(6.0, TAX_ON_NET),
                LabelRate(3.0, TAX_ON_TOTAL),
                LabelRate(4.0, TAX_ON_TOTAL)
            )
        )

        assertEquals(8.4196, result.taxableAmount, 0.0)
        assertEquals(8.4196, result.unitPriceTaxExcluded, 0.0)
    }

    @Test
    fun taxOnNetAndAmountPerQuantity() {
        val result = TaxExcludedCalculator.calculate(
            totalAmount = 10.0,
            quantity = 2.0,
            rates = listOf(
                LabelRate(5.0, TAX_ON_NET),
                LabelRate(0.10, AMOUNT_PER_QUANTITY)
            )
        )

        assertEquals(9.3334, result.taxableAmount, 0.0)
        assertEquals(4.6667, result.unitPriceTaxExcluded, 0.0)
    }

    @Test
    fun matchesServerTaxableAmountForAllCategoryTypes() {
        val result = TaxExcludedCalculator.calculate(
            totalAmount = 100.0,
            quantity = 2.0,
            rates = listOf(
                LabelRate(9.0, TAX_ON_NET),
                LabelRate(0.60, AMOUNT_PER_QUANTITY),
                LabelRate(2.0, TAX_ON_TOTAL)
            )
        )

        assertEquals(88.865, result.taxableAmount, 0.0)
        assertEquals(44.4325, result.unitPriceTaxExcluded, 0.0)
    }

    @Test
    fun matchesServerTaxableAmountForOneLabel() {
        val result = TaxExcludedCalculator.calculate(
            totalAmount = 10.0,
            quantity = 1.0,
            rates = listOf(LabelRate(9.0, TAX_ON_NET))
        )

        assertEquals(9.1743, result.taxableAmount, 0.0)
        assertEquals(9.1743, result.unitPriceTaxExcluded, 0.0)
    }

    @Test
    fun noTaxes() {
        val noLabels = TaxExcludedCalculator.calculate(10.0, 4.0, emptyList())
        assertEquals(10.0, noLabels.taxableAmount, 0.0)
        assertEquals(2.5, noLabels.unitPriceTaxExcluded, 0.0)

        val zeroRate = TaxExcludedCalculator.calculate(10.0, 4.0, listOf(LabelRate(0.0, TAX_ON_NET)))
        assertEquals(10.0, zeroRate.taxableAmount, 0.0)
        assertEquals(2.5, zeroRate.unitPriceTaxExcluded, 0.0)
    }

    @Test
    fun taxableAmountIsRoundedUnitPriceTimesQuantity() {
        val quantity = 3.0
        val result = TaxExcludedCalculator.calculate(10.0, quantity, emptyList())

        assertEquals(3.3333, result.unitPriceTaxExcluded, 0.0)
        assertEquals(9.9999, result.taxableAmount, 0.0)
        assertEquals(round4(result.unitPriceTaxExcluded * quantity), result.taxableAmount, 0.0)
    }

    private fun round4(value: Double): Double =
        BigDecimal.valueOf(value).setScale(4, RoundingMode.HALF_UP).toDouble()
}
