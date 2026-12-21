package app.financialgps.data

import app.financialgps.domain.DashboardPreferences
import app.financialgps.domain.DashboardWidget
import app.financialgps.domain.DashboardWidgetConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal interface DashboardWidgetRepository {
    fun load(): DashboardPreferences
    fun save(preferences: DashboardPreferences)
    fun reset()
}

internal class SQLiteDashboardWidgetRepository(private val store: FinanceStore) : DashboardWidgetRepository {
    override fun load(): DashboardPreferences = store.read {
        val overrides = dashboardWidgetPrefs().executeAsList().associateBy { it.widget_id }
        val savingsRate = showHeroSavingsRate().executeAsOneOrNull()
        if (overrides.isEmpty() && savingsRate == null) return@read DashboardPreferences()
        DashboardPreferences(
            DashboardWidget.entries.map { widget ->
                val row = overrides[widget.key]
                DashboardWidgetConfig(widget, row?.is_enabled?.let { it != 0L } ?: widget.defaultEnabled,
                    row?.sort_order?.toInt() ?: widget.defaultOrder)
            }.sortedWith(compareBy({ it.sortOrder }, { it.widget.defaultOrder })),
            savingsRate != 0L,
            hasSavedLayout = true,
        )
    }

    override fun save(preferences: DashboardPreferences): Unit = store.write {
        for (config in preferences.widgets) {
            putDashboardWidgetPref(config.widget.key, config.isEnabled.toSqlFlag(), config.sortOrder.toLong())
        }
        setHeroSavingsRate(preferences.showHeroSavingsRate.toSqlFlag())
        Unit
    }

    override fun reset(): Unit = store.write {
        clearDashboardWidgetPrefs()
        clearDashboardSettings()
        Unit
    }
}

internal class DashboardWidgetManager(private val repository: DashboardWidgetRepository) {
    private val currentPreferences = MutableStateFlow(repository.load())
    val preferences = currentPreferences.asStateFlow()

    fun toggleWidget(widget: DashboardWidget, enabled: Boolean) = update { current ->
        current.copy(widgets = current.widgets.map { if (it.widget == widget) it.copy(isEnabled = enabled) else it })
    }

    fun moveWidgetUp(widget: DashboardWidget) = move(widget, -1)
    fun moveWidgetDown(widget: DashboardWidget) = move(widget, 1)

    fun toggleHeroSavingsRate(enabled: Boolean) = update { it.copy(showHeroSavingsRate = enabled) }

    fun resetToDefaults() = withDatabaseLock {
        repository.reset()
        reload()
    }

    internal fun reload() = withDatabaseLock { currentPreferences.value = repository.load() }

    private fun move(widget: DashboardWidget, direction: Int) = update { current ->
        val index = current.widgets.indexOfFirst { it.widget == widget }
        val destination = index + direction
        if (index < 0 || destination !in current.widgets.indices) current else {
            val reordered = current.widgets.toMutableList().apply { add(destination, removeAt(index)) }
            current.copy(widgets = reordered.mapIndexed { order, config -> config.copy(sortOrder = order) })
        }
    }

    private fun update(transform: (DashboardPreferences) -> DashboardPreferences) = withDatabaseLock {
        val current = repository.load()
        val updated = transform(current)
        if (updated != current) {
            val saved = updated.copy(hasSavedLayout = true)
            repository.save(saved)
            currentPreferences.value = saved
        } else currentPreferences.value = current
    }
}
