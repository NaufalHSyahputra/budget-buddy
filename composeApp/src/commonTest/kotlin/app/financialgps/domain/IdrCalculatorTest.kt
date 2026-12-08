package app.financialgps.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class IdrCalculatorTest {
    @Test
    fun respectsOperatorPrecedenceAndRoundsOnlyTheFinalRupiahAmount() {
        assertEquals(14L, evaluateIdr(2L, listOf(IdrOperator.ADD to 3L, IdrOperator.MULTIPLY to 4L)))
        assertEquals(25_001L, evaluateIdr(25_001L, listOf(IdrOperator.DIVIDE to 2L, IdrOperator.MULTIPLY to 2L)))
        assertEquals(3L, evaluateIdr(5L, listOf(IdrOperator.DIVIDE to 2L)))
        assertEquals(1L, evaluateIdr(1L, listOf(IdrOperator.DIVIDE to 3L, IdrOperator.ADD to 1L, IdrOperator.DIVIDE to 3L)))
    }

    @Test
    fun rejectsOverflowDivisionByZeroAndNonPositiveResults() {
        assertNull(evaluateIdr(Long.MAX_VALUE, listOf(IdrOperator.ADD to 1L)))
        assertNull(evaluateIdr(Long.MAX_VALUE, listOf(IdrOperator.MULTIPLY to 2L)))
        assertNull(evaluateIdr(5L, listOf(IdrOperator.DIVIDE to 0L)))
        assertNull(evaluateIdr(5L, listOf(IdrOperator.SUBTRACT to 6L)))
        assertNull(evaluateIdr(5L, listOf(IdrOperator.SUBTRACT to 5L)))
        assertNull(evaluateIdr(1L, listOf(IdrOperator.DIVIDE to 3L)))
        assertEquals(Long.MAX_VALUE, evaluateIdr(Long.MAX_VALUE, listOf(IdrOperator.DIVIDE to 2L, IdrOperator.MULTIPLY to 2L)))
    }

    @Test
    fun supportsThousandShortcutBackspaceAndCorrectingAnOperator() {
        val keypad = IdrKeypad().digit("0").digit("2").digit("5").digit("000")
        assertEquals(25_000L, keypad.amount())
        assertEquals(2_500L, keypad.backspace().amount())
        val pending = keypad.operator(IdrOperator.ADD)
        assertNull(pending.amount())
        assertEquals(25_000L, pending.backspace().amount())
        assertEquals(50_000L, pending.operator(IdrOperator.MULTIPLY).digit("2").amount())
        assertEquals(Long.MAX_VALUE, IdrKeypad(Long.MAX_VALUE.toString()).digit("000").amount())
    }
}
