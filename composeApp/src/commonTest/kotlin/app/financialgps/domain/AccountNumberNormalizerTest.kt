package app.financialgps.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

class AccountNumberNormalizerTest {
    @Test
    fun separatorsAndIndonesianCountryCodeUseTheSameLookupKey() {
        assertEquals("081234567890", AccountNumberNormalizer.normalizeForMatch("+62 (812)-3456.7890"))
        assertEquals("081234567890", AccountNumberNormalizer.normalizeForMatch("62 812 3456 7890"))
        assertEquals("081234567890", AccountNumberNormalizer.normalizeForMatch("0812-3456-7890"))
        assertEquals("621234", AccountNumberNormalizer.normalizeForMatch("621234"))
        assertEquals("•••• 7890", AccountNumberNormalizer.masked("0812-3456-7890"))
        assertEquals("••••", AccountNumberNormalizer.masked("123"))
    }

    @Test
    fun matchesOnlyActiveAccountsAndResolvesMaskedTiesByHolder() {
        val first = account(1, "000123-7890", "Naufal Hakim")
        val second = account(2, "0812-3456-7890", "Naufal Karim")
        val records = listOf(first, second)
        assertEquals(second, AccountMatcher.match("+6281234567890", null, records))
        assertEquals(first, AccountMatcher.match("••••7890", "Hakim", records))
        assertEquals(second, AccountMatcher.match("0812XXXX7890", "Naufal Karim", records))
        assertNull(AccountMatcher.match("****7890", "Naufal", records))
        assertNull(AccountMatcher.match("****789", null, records))
        assertNull(AccountMatcher.match("7890", null, records))
        assertEquals(second, AccountMatcher.match("****7890", null, listOf(first.copy(isArchived = true), second)))
    }

    private fun account(id: Long, number: String, holder: String) =
        Account(id, AccountDetails("Account $id", AccountGroup.BANK, accountNumber = number, accountHolderName = holder),
            0, id, Instant.fromEpochMilliseconds(0))
}
