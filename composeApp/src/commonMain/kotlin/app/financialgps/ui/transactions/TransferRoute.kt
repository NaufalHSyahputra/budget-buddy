package app.financialgps.ui.transactions

internal data class TransferRoute(val from: Long?, val to: Long?) {
    fun selectFrom(wallet: Long): TransferRoute = if (wallet == to) swap() else copy(from = wallet)
    fun selectTo(wallet: Long): TransferRoute = if (wallet == from) swap() else copy(to = wallet)
    fun swap() = TransferRoute(to, from)

    fun isComplete(walletIds: List<Long>): Boolean =
        from != to && from in walletIds && to in walletIds

    companion object {
        fun withDefaults(
            walletIds: List<Long>,
            preferredFrom: Long? = null,
            preferredTo: Long? = null,
        ): TransferRoute {
            val destination = preferredTo?.takeIf { it in walletIds }
            val source = preferredFrom?.takeIf { it in walletIds && it != destination }
                ?: walletIds.firstOrNull { it != destination }
            return TransferRoute(source, destination ?: walletIds.firstOrNull { it != source })
        }
    }
}
