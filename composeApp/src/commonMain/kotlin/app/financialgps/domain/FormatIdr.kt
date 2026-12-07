package app.financialgps.domain

fun Long.formatIdr(showPlus: Boolean = false): String {
    val digits = toString().removePrefix("-")
    return buildString {
        if (this@formatIdr < 0) append('-')
        if (this@formatIdr > 0 && showPlus) append('+')
        append("Rp ")
        digits.forEachIndexed { index, digit ->
            if (index > 0 && (digits.length - index) % 3 == 0) append('.')
            append(digit)
        }
    }
}

const val MaskedIdr = "Rp ••••••"
