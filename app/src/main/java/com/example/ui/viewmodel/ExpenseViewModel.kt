package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.CurrencyOption
import com.example.data.model.Expense
import com.example.data.model.ExpenseCategory
import com.example.data.model.PaymentMethod
import com.example.data.model.TodoItem
import com.example.data.model.TodoPriority
import com.example.data.model.UserProfile
import com.example.data.remote.ExpenseRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class TodoFilter(val label: String) {
    ALL("All"),
    ACTIVE("To Do"),
    DONE("Completed")
}

data class MonthKey(
    val year: Int,
    val monthZeroBased: Int
) {
    fun previous(): MonthKey {
        return if (monthZeroBased == 0) MonthKey(year - 1, 11)
        else MonthKey(year, monthZeroBased - 1)
    }

    fun next(): MonthKey {
        return if (monthZeroBased == 11) MonthKey(year + 1, 0)
        else MonthKey(year, monthZeroBased + 1)
    }

    fun label(): String {
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthZeroBased)
            set(Calendar.DAY_OF_MONTH, 1)
        }
        return SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(cal.time)
    }

    fun shortLabel(): String {
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthZeroBased)
            set(Calendar.DAY_OF_MONTH, 1)
        }
        return SimpleDateFormat("MMM yyyy", Locale.getDefault()).format(cal.time)
    }

    fun daysInMonth(): Int {
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthZeroBased)
            set(Calendar.DAY_OF_MONTH, 1)
        }
        return cal.getActualMaximum(Calendar.DAY_OF_MONTH)
    }

    fun containsMillis(millis: Long): Boolean {
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        return cal.get(Calendar.YEAR) == year && cal.get(Calendar.MONTH) == monthZeroBased
    }

    companion object {
        fun current(): MonthKey {
            val cal = Calendar.getInstance()
            return MonthKey(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH))
        }
    }
}

data class CategorySpend(
    val category: ExpenseCategory,
    val totalCents: Long,
    val count: Int,
    val percentage: Float
)

data class PaymentMethodSpend(
    val method: PaymentMethod,
    val totalCents: Long,
    val count: Int,
    val percentage: Float
)

data class DailySpendPoint(
    val dayOfMonth: Int,
    val totalCents: Long
)

data class DayExpenseGroup(
    val dayLabel: String,
    val dayTotalCents: Long,
    val items: List<Expense>
)

data class FolioDashboardData(
    val selectedMonth: MonthKey,
    val currency: CurrencyOption,
    val profile: UserProfile,
    val monthExpenses: List<Expense>,
    val filteredExpenses: List<Expense>,
    val groupedLedger: List<DayExpenseGroup>,
    val monthlyTotalCents: Long,
    val previousMonthTotalCents: Long,
    val todayTotalCents: Long,
    val remainingBudgetCents: Long,
    val budgetRatio: Float,
    val dailyAverageCents: Long,
    val safeDailySpendCents: Long,
    val recurringTotalCents: Long,
    val categoryBreakdown: List<CategorySpend>,
    val paymentBreakdown: List<PaymentMethodSpend>,
    val dailySeries: List<DailySpendPoint>
)

class ExpenseViewModel(
    private val repository: ExpenseRepository,
    private val currentUserId: String,
    private val initialDisplayName: String
) : ViewModel() {

    private val _selectedMonth = MutableStateFlow(MonthKey.current())
    val selectedMonth: StateFlow<MonthKey> = _selectedMonth.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedCategoryFilter = MutableStateFlow<ExpenseCategory?>(null)
    val selectedCategoryFilter: StateFlow<ExpenseCategory?> = _selectedCategoryFilter.asStateFlow()

    private val _recurringOnlyFilter = MutableStateFlow(false)
    val recurringOnlyFilter: StateFlow<Boolean> = _recurringOnlyFilter.asStateFlow()

    private val _todoFilter = MutableStateFlow(TodoFilter.ALL)
    val todoFilter: StateFlow<TodoFilter> = _todoFilter.asStateFlow()

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    private val _feedbackMessage = MutableStateFlow<String?>(null)
    val feedbackMessage: StateFlow<String?> = _feedbackMessage.asStateFlow()

    private val expensesFlow: StateFlow<UiState<List<Expense>>> =
        repository.observeExpenses(currentUserId)
            .map<List<Expense>, UiState<List<Expense>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing expenses", rootError)
                emit(UiState.Error(rootError.localizedMessage ?: "Unable to sync expenses"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading
            )

    val todosState: StateFlow<UiState<List<TodoItem>>> =
        repository.observeTodos(currentUserId)
            .map<List<TodoItem>, UiState<List<TodoItem>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing todos", rootError)
                emit(UiState.Error(rootError.localizedMessage ?: "Unable to sync to-do list"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading
            )

    private val profileFlow: StateFlow<UserProfile> =
        repository.observeUserProfile(currentUserId)
            .map { profile ->
                profile ?: UserProfile(
                    userId = currentUserId,
                    displayName = initialDisplayName.ifBlank { "Folio Member" },
                    monthlyBudgetCents = UserProfile.DEFAULT_BUDGET_CENTS,
                    currencyCode = CurrencyOption.USD.code
                )
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                Log.w(TAG, "Error observing profile", firestoreError ?: error)
                emit(
                    UserProfile(
                        userId = currentUserId,
                        displayName = initialDisplayName.ifBlank { "Folio Member" }
                    )
                )
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UserProfile(
                    userId = currentUserId,
                    displayName = initialDisplayName.ifBlank { "Folio Member" }
                )
            )

    val dashboardState: StateFlow<UiState<FolioDashboardData>> = combine(
        expensesFlow,
        profileFlow,
        _selectedMonth,
        _searchQuery,
        _selectedCategoryFilter,
        _recurringOnlyFilter
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val expState = values[0] as UiState<List<Expense>>
        val profile = values[1] as UserProfile
        val month = values[2] as MonthKey
        val query = values[3] as String
        val catFilter = values[4] as ExpenseCategory?
        val recurringOnly = values[5] as Boolean

        when (expState) {
            is UiState.Loading -> UiState.Loading
            is UiState.Error -> UiState.Error(expState.message)
            is UiState.Success -> {
                UiState.Success(
                    buildDashboardData(
                        allExpenses = expState.data,
                        profile = profile,
                        selectedMonth = month,
                        searchQuery = query,
                        categoryFilter = catFilter,
                        recurringOnly = recurringOnly
                    )
                )
            }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = UiState.Loading
    )

    init {
        viewModelScope.launch {
            repository.ensureUserProfile(currentUserId, initialDisplayName)
        }
    }

    fun selectPreviousMonth() {
        _selectedMonth.value = _selectedMonth.value.previous()
    }

    fun selectNextMonth() {
        _selectedMonth.value = _selectedMonth.value.next()
    }

    fun selectCurrentMonth() {
        _selectedMonth.value = MonthKey.current()
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun toggleCategoryFilter(category: ExpenseCategory?) {
        _selectedCategoryFilter.value = if (_selectedCategoryFilter.value == category) null else category
    }

    fun toggleRecurringOnly() {
        _recurringOnlyFilter.value = !_recurringOnlyFilter.value
    }

    fun clearFeedback() {
        _feedbackMessage.value = null
    }

    fun saveExpense(
        existingId: String?,
        title: String,
        amountCents: Long,
        category: ExpenseCategory,
        paymentMethod: PaymentMethod,
        note: String?,
        incurredAtMillis: Long,
        recurring: Boolean,
        onComplete: () -> Unit
    ) {
        viewModelScope.launch {
            _isSaving.value = true
            val result = if (existingId.isNullOrBlank()) {
                repository.addExpense(
                    userId = currentUserId,
                    title = title,
                    amountCents = amountCents,
                    category = category,
                    paymentMethod = paymentMethod,
                    note = note,
                    incurredAtMillis = incurredAtMillis,
                    recurring = recurring
                )
            } else {
                repository.updateExpense(
                    userId = currentUserId,
                    expenseId = existingId,
                    title = title,
                    amountCents = amountCents,
                    category = category,
                    paymentMethod = paymentMethod,
                    note = note,
                    incurredAtMillis = incurredAtMillis,
                    recurring = recurring
                )
            }
            _isSaving.value = false
            result.fold(
                onSuccess = {
                    _feedbackMessage.value = if (existingId.isNullOrBlank()) "Expense added" else "Expense updated"
                    onComplete()
                },
                onFailure = { error ->
                    _feedbackMessage.value = error.localizedMessage ?: "Failed to save expense"
                }
            )
        }
    }

    fun deleteExpense(expenseId: String, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.deleteExpense(currentUserId, expenseId)
            _isSaving.value = false
            result.fold(
                onSuccess = {
                    _feedbackMessage.value = "Expense removed"
                    onComplete()
                },
                onFailure = { error ->
                    _feedbackMessage.value = error.localizedMessage ?: "Failed to delete expense"
                }
            )
        }
    }

    fun saveBudgetSettings(
        displayName: String,
        monthlyBudgetCents: Long,
        currencyCode: String,
        onComplete: () -> Unit
    ) {
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.updateBudgetSettings(
                userId = currentUserId,
                displayName = displayName,
                monthlyBudgetCents = monthlyBudgetCents,
                currencyCode = currencyCode
            )
            _isSaving.value = false
            result.fold(
                onSuccess = {
                    _feedbackMessage.value = "Preferences saved"
                    onComplete()
                },
                onFailure = { error ->
                    _feedbackMessage.value = error.localizedMessage ?: "Failed to update settings"
                }
            )
        }
    }

    fun setTodoFilter(filter: TodoFilter) {
        _todoFilter.value = filter
    }

    fun saveTodo(
        existing: TodoItem?,
        title: String,
        priority: TodoPriority,
        category: ExpenseCategory,
        estimatedAmountCents: Long?,
        dueAtMillis: Long?,
        note: String?,
        onComplete: () -> Unit
    ) {
        viewModelScope.launch {
            _isSaving.value = true
            val result = if (existing == null || existing.id.isBlank()) {
                repository.addTodo(
                    userId = currentUserId,
                    title = title,
                    priority = priority,
                    category = category,
                    estimatedAmountCents = estimatedAmountCents,
                    dueAtMillis = dueAtMillis,
                    note = note
                )
            } else {
                repository.updateTodo(
                    userId = currentUserId,
                    todoId = existing.id,
                    title = title,
                    completed = existing.completed,
                    priority = priority,
                    category = category,
                    estimatedAmountCents = estimatedAmountCents,
                    dueAtMillis = dueAtMillis,
                    note = note
                )
            }
            _isSaving.value = false
            result.fold(
                onSuccess = {
                    _feedbackMessage.value = if (existing == null) "To-do added" else "To-do updated"
                    onComplete()
                },
                onFailure = { error ->
                    _feedbackMessage.value = error.localizedMessage ?: "Failed to save to-do"
                }
            )
        }
    }

    fun toggleTodo(todo: TodoItem) {
        viewModelScope.launch {
            val result = repository.toggleTodoCompleted(
                userId = currentUserId,
                todoId = todo.id,
                completed = !todo.completed
            )
            result.onFailure { error ->
                _feedbackMessage.value = error.localizedMessage ?: "Failed to update to-do"
            }
        }
    }

    fun deleteTodo(todoId: String, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.deleteTodo(currentUserId, todoId)
            _isSaving.value = false
            result.fold(
                onSuccess = {
                    _feedbackMessage.value = "To-do removed"
                    onComplete()
                },
                onFailure = { error ->
                    _feedbackMessage.value = error.localizedMessage ?: "Failed to delete to-do"
                }
            )
        }
    }

    fun clearCompletedTodos(completedIds: List<String>) {
        if (completedIds.isEmpty()) return
        viewModelScope.launch {
            val result = repository.clearCompletedTodos(currentUserId, completedIds)
            result.fold(
                onSuccess = {
                    _feedbackMessage.value = "Cleared completed tasks"
                },
                onFailure = { error ->
                    _feedbackMessage.value = error.localizedMessage ?: "Failed to clear tasks"
                }
            )
        }
    }

    private fun buildDashboardData(
        allExpenses: List<Expense>,
        profile: UserProfile,
        selectedMonth: MonthKey,
        searchQuery: String,
        categoryFilter: ExpenseCategory?,
        recurringOnly: Boolean
    ): FolioDashboardData {
        val monthExpenses = allExpenses.filter { selectedMonth.containsMillis(it.incurredAtMillis) }
        val prevMonth = selectedMonth.previous()
        val prevMonthTotal = allExpenses
            .filter { prevMonth.containsMillis(it.incurredAtMillis) }
            .sumOf { it.amountCents }

        val monthlyTotal = monthExpenses.sumOf { it.amountCents }

        val nowCal = Calendar.getInstance()
        val todayYear = nowCal.get(Calendar.YEAR)
        val todayDayOfYear = nowCal.get(Calendar.DAY_OF_YEAR)
        val todayTotal = monthExpenses
            .filter { exp ->
                val c = Calendar.getInstance().apply { timeInMillis = exp.incurredAtMillis }
                c.get(Calendar.YEAR) == todayYear && c.get(Calendar.DAY_OF_YEAR) == todayDayOfYear
            }
            .sumOf { it.amountCents }

        val budgetCents = profile.monthlyBudgetCents
        val remainingBudget = budgetCents - monthlyTotal
        val budgetRatio = if (budgetCents > 0L) {
            (monthlyTotal.toFloat() / budgetCents.toFloat()).coerceAtLeast(0f)
        } else {
            0f
        }

        val currentMonthKey = MonthKey.current()
        val elapsedDays = when {
            selectedMonth == currentMonthKey -> nowCal.get(Calendar.DAY_OF_MONTH).coerceAtLeast(1)
            else -> selectedMonth.daysInMonth()
        }
        val dailyAvg = if (monthlyTotal > 0L) monthlyTotal / elapsedDays else 0L

        val daysRemaining = if (selectedMonth == currentMonthKey) {
            (selectedMonth.daysInMonth() - nowCal.get(Calendar.DAY_OF_MONTH) + 1).coerceAtLeast(1)
        } else {
            1
        }
        val safeDailySpend = if (remainingBudget > 0L) remainingBudget / daysRemaining else 0L

        val recurringTotal = monthExpenses.filter { it.recurring }.sumOf { it.amountCents }

        val categoryBreakdown = monthExpenses
            .groupBy { it.categoryEnum }
            .map { (cat, list) ->
                val sum = list.sumOf { it.amountCents }
                CategorySpend(
                    category = cat,
                    totalCents = sum,
                    count = list.size,
                    percentage = if (monthlyTotal > 0L) sum.toFloat() / monthlyTotal.toFloat() else 0f
                )
            }
            .sortedByDescending { it.totalCents }

        val paymentBreakdown = monthExpenses
            .groupBy { it.paymentMethodEnum }
            .map { (method, list) ->
                val sum = list.sumOf { it.amountCents }
                PaymentMethodSpend(
                    method = method,
                    totalCents = sum,
                    count = list.size,
                    percentage = if (monthlyTotal > 0L) sum.toFloat() / monthlyTotal.toFloat() else 0f
                )
            }
            .sortedByDescending { it.totalCents }

        val dayBuckets = LongArray(selectedMonth.daysInMonth() + 1)
        monthExpenses.forEach { exp ->
            val cal = Calendar.getInstance().apply { timeInMillis = exp.incurredAtMillis }
            val day = cal.get(Calendar.DAY_OF_MONTH)
            if (day in 1..selectedMonth.daysInMonth()) {
                dayBuckets[day] += exp.amountCents
            }
        }
        val dailySeries = (1..selectedMonth.daysInMonth()).map { day ->
            DailySpendPoint(dayOfMonth = day, totalCents = dayBuckets[day])
        }

        val trimmedQuery = searchQuery.trim().lowercase(Locale.getDefault())
        val filteredExpenses = monthExpenses.filter { exp ->
            val matchesQuery = trimmedQuery.isEmpty() ||
                exp.title.lowercase(Locale.getDefault()).contains(trimmedQuery) ||
                (exp.note?.lowercase(Locale.getDefault())?.contains(trimmedQuery) == true) ||
                exp.categoryEnum.label.lowercase(Locale.getDefault()).contains(trimmedQuery)
            val matchesCat = categoryFilter == null || exp.categoryEnum == categoryFilter
            val matchesRec = !recurringOnly || exp.recurring
            matchesQuery && matchesCat && matchesRec
        }

        val dayFormat = SimpleDateFormat("EEE, MMM d", Locale.getDefault())
        val groupedLedger = filteredExpenses
            .groupBy { exp ->
                val c = Calendar.getInstance().apply {
                    timeInMillis = exp.incurredAtMillis
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                c.timeInMillis
            }
            .entries
            .sortedByDescending { it.key }
            .map { (dayStartMillis, items) ->
                val c = Calendar.getInstance().apply { timeInMillis = dayStartMillis }
                val label = when {
                    c.get(Calendar.YEAR) == todayYear && c.get(Calendar.DAY_OF_YEAR) == todayDayOfYear -> "Today"
                    c.get(Calendar.YEAR) == todayYear && c.get(Calendar.DAY_OF_YEAR) == todayDayOfYear - 1 -> "Yesterday"
                    else -> dayFormat.format(Date(dayStartMillis))
                }
                DayExpenseGroup(
                    dayLabel = label,
                    dayTotalCents = items.sumOf { it.amountCents },
                    items = items
                )
            }

        return FolioDashboardData(
            selectedMonth = selectedMonth,
            currency = profile.currency,
            profile = profile,
            monthExpenses = monthExpenses,
            filteredExpenses = filteredExpenses,
            groupedLedger = groupedLedger,
            monthlyTotalCents = monthlyTotal,
            previousMonthTotalCents = prevMonthTotal,
            todayTotalCents = todayTotal,
            remainingBudgetCents = remainingBudget,
            budgetRatio = budgetRatio,
            dailyAverageCents = dailyAvg,
            safeDailySpendCents = safeDailySpend,
            recurringTotalCents = recurringTotal,
            categoryBreakdown = categoryBreakdown,
            paymentBreakdown = paymentBreakdown,
            dailySeries = dailySeries
        )
    }

    private companion object {
        const val TAG = "ExpenseVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
