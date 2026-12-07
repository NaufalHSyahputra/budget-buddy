package app.financialgps.domain

/** Compute value * multiplier / divisor without rounding rupiah through floating point. */
internal fun scaleReportAmount(value: Long, multiplier: Int, divisor: Int): Long {
    require(value >= 0 && multiplier >= 0 && divisor > 0)
    if (multiplier == 0) return 0
    val whole = value / divisor
    check(whole <= Long.MAX_VALUE / multiplier) { "Rupiah total exceeds Long range" }
    return addIdr(whole * multiplier, (value % divisor) * multiplier / divisor)
}

/** Whole percentage magnitude, saturated only when the resulting percentage exceeds Long. */
internal fun reportPercent(value: ULong, reference: ULong): Long {
    require(reference != 0uL)
    val whole = value / reference
    if (whole > Long.MAX_VALUE.toULong() / 100uL) return Long.MAX_VALUE
    val remainder = value % reference
    var carry = 0uL
    var fraction = 0L
    repeat(100) {
        if (carry >= reference - remainder) {
            carry -= reference - remainder
            fraction++
        } else {
            carry += remainder
        }
    }
    return minOf(whole * 100uL + fraction.toULong(), Long.MAX_VALUE.toULong()).toLong()
}

internal fun Long.reportMagnitude(): ULong = if (this < 0) 0uL - toULong() else toULong()

internal fun compareReportProducts(left: Long, leftFactor: Int, right: Long, rightFactor: Int): Int {
    fun product(value: Long, factor: Int): Pair<ULong, ULong> {
        val unsigned = value.toULong()
        val lower = (unsigned and 0xffffffffuL) * factor.toULong()
        val upper = (unsigned shr 32) * factor.toULong() + (lower shr 32)
        return (upper shr 32) to ((upper shl 32) or (lower and 0xffffffffuL))
    }
    val a = product(left, leftFactor)
    val b = product(right, rightFactor)
    val high = a.first.compareTo(b.first)
    return if (high == 0) a.second.compareTo(b.second) else high
}
