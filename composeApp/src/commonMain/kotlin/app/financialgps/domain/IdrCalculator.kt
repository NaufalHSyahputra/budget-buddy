package app.financialgps.domain

internal enum class IdrOperator(val symbol: String) {
    ADD("+"), SUBTRACT("−"), MULTIPLY("×"), DIVIDE("÷");
}

internal fun evaluateIdr(first: Long, operations: List<Pair<IdrOperator, Long>>): Long? {
    if (first < 0L || operations.any { it.second < 0L }) return null
    return try {
        var total = Fraction(0L)
        var term = Fraction(first)
        var subtract = false
        for ((operator, operand) in operations) {
            when (operator) {
                IdrOperator.ADD, IdrOperator.SUBTRACT -> {
                    total = total.combine(term, subtract)
                    term = Fraction(operand)
                    subtract = operator == IdrOperator.SUBTRACT
                }
                IdrOperator.MULTIPLY -> term = term.multiply(operand)
                IdrOperator.DIVIDE -> {
                    if (operand == 0L) return null
                    term = term.divide(operand)
                }
            }
        }
        total.combine(term, subtract).roundedPositive()
    } catch (_: IllegalStateException) {
        null
    }
}

// Divide exactly until the final result, reducing fractions before multiplication.
private data class Fraction(val numerator: Long, val denominator: Long = 1L) {
    fun combine(term: Fraction, subtract: Boolean): Fraction {
        val shared = gcd(denominator, term.denominator)
        val left = checkedProduct(numerator, term.denominator / shared)
        val right = checkedProduct(term.numerator, denominator / shared)
        val result = if (subtract) subtractIdr(left, right) else addIdr(left, right)
        val reduction = gcd(result, shared)
        return Fraction(result / reduction, checkedProduct(denominator / shared, term.denominator / reduction))
    }

    fun multiply(value: Long): Fraction {
        val shared = gcd(value, denominator)
        return Fraction(checkedProduct(numerator, value / shared), denominator / shared)
    }

    fun divide(value: Long): Fraction {
        val shared = gcd(numerator, value)
        return Fraction(numerator / shared, checkedProduct(denominator, value / shared))
    }

    fun roundedPositive(): Long? {
        if (numerator <= 0L) return null
        val remainder = numerator % denominator
        val whole = numerator / denominator
        return (whole + if (remainder >= denominator - remainder) 1L else 0L).takeIf { it > 0L }
    }
}

private fun gcd(value: Long, positive: Long): Long {
    var first = positive
    var second = kotlin.math.abs(value % positive)
    while (second != 0L) {
        val remainder = first % second
        first = second
        second = remainder
    }
    return first
}

private fun checkedProduct(value: Long, factor: Long): Long {
    if (factor == 0L) return 0L
    check(value in Long.MIN_VALUE / factor..Long.MAX_VALUE / factor)
    return value * factor
}

internal data class IdrKeypad(
    val digits: String = "",
    val expression: List<Pair<Long, IdrOperator>> = emptyList(),
) {
    fun digit(key: String): IdrKeypad {
        val next = (digits + key).trimStart('0').ifEmpty { "0" }
        return if (next.toLongOrNull() != null) copy(digits = next) else this
    }

    fun operator(operator: IdrOperator): IdrKeypad {
        val operand = digits.toLongOrNull()
        if (operand != null) return IdrKeypad(expression = expression + (operand to operator))
        if (expression.isEmpty()) return this
        return copy(expression = expression.dropLast(1) + (expression.last().first to operator))
    }

    fun backspace(): IdrKeypad = when {
        digits.isNotEmpty() -> copy(digits = digits.dropLast(1))
        expression.isNotEmpty() -> IdrKeypad(expression.last().first.toString(), expression.dropLast(1))
        else -> this
    }

    fun amount(): Long? {
        val last = digits.toLongOrNull() ?: return null
        if (expression.isEmpty()) return last.takeIf { it > 0L }
        return evaluateIdr(
            expression.first().first,
            expression.mapIndexed { index, (_, operator) -> operator to (expression.getOrNull(index + 1)?.first ?: last) },
        )
    }
}
