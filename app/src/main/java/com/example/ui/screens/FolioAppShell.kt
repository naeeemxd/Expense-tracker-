package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.data.model.CurrencyOption
import com.example.data.model.Expense
import com.example.data.model.TodoItem
import com.example.data.model.UserProfile
import com.example.data.remote.ExpenseRepository
import com.example.ui.auth.signOut
import com.example.ui.components.BudgetSettingsSheet
import com.example.ui.components.ExpenseEditorSheet
import com.example.ui.components.TodoEditorSheet
import com.example.ui.viewmodel.ExpenseViewModel
import com.example.ui.viewmodel.FolioDashboardData
import com.example.ui.viewmodel.UiState
import com.google.firebase.firestore.FirebaseFirestore

enum class FolioTab(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    OVERVIEW(R.string.nav_overview, Icons.Rounded.Home, Icons.Outlined.Home, "nav_overview"),
    LEDGER(R.string.nav_ledger, Icons.Rounded.ReceiptLong, Icons.Outlined.ReceiptLong, "nav_ledger"),
    TODO(R.string.nav_todo, Icons.Rounded.CheckCircle, Icons.Outlined.CheckCircle, "nav_todo"),
    INSIGHTS(R.string.nav_insights, Icons.Rounded.PieChart, Icons.Outlined.PieChart, "nav_insights")
}

@Composable
fun FolioMainDestination(
    currentUserId: String,
    userDisplayName: String,
    userEmail: String?,
    userPhotoUrl: String?
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: ExpenseViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                ExpenseViewModel(
                    repository = ExpenseRepository(db),
                    currentUserId = currentUserId,
                    initialDisplayName = userDisplayName
                )
            }
        }
    )

    val dashboardState by viewModel.dashboardState.collectAsStateWithLifecycle()
    val todosState by viewModel.todosState.collectAsStateWithLifecycle()
    val todoFilter by viewModel.todoFilter.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedCategory by viewModel.selectedCategoryFilter.collectAsStateWithLifecycle()
    val recurringOnly by viewModel.recurringOnlyFilter.collectAsStateWithLifecycle()
    val isSaving by viewModel.isSaving.collectAsStateWithLifecycle()
    val feedbackMessage by viewModel.feedbackMessage.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(FolioTab.OVERVIEW) }
    var showExpenseSheet by remember { mutableStateOf(false) }
    var editingExpense by remember { mutableStateOf<Expense?>(null) }
    var prefillTodoForExpense by remember { mutableStateOf<TodoItem?>(null) }
    var showTodoSheet by remember { mutableStateOf(false) }
    var editingTodo by remember { mutableStateOf<TodoItem?>(null) }
    var showSettingsSheet by remember { mutableStateOf(false) }

    val pendingTodoCount = (todosState as? UiState.Success)?.data?.count { !it.completed } ?: 0

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(feedbackMessage) {
        val msg = feedbackMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearFeedback()
        }
    }

    if (currentTab != FolioTab.OVERVIEW) {
        BackHandler {
            currentTab = FolioTab.OVERVIEW
        }
    }

    val activeCurrency: CurrencyOption = (dashboardState as? UiState.Success)?.data?.currency ?: CurrencyOption.USD
    val activeProfile: UserProfile = (dashboardState as? UiState.Success)?.data?.profile
        ?: UserProfile(userId = currentUserId, displayName = userDisplayName)

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 840.dp

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.statusBars,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            floatingActionButton = {
                if (!useRail && dashboardState is UiState.Success) {
                    val isTodoTab = currentTab == FolioTab.TODO
                    ExtendedFloatingActionButton(
                        onClick = {
                            if (isTodoTab) {
                                editingTodo = null
                                showTodoSheet = true
                            } else {
                                editingExpense = null
                                prefillTodoForExpense = null
                                showExpenseSheet = true
                            }
                        },
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = stringResource(
                                    id = if (isTodoTab) R.string.add_todo_cd else R.string.add_expense_cd
                                )
                            )
                        },
                        text = { Text(if (isTodoTab) "Add To-Do" else "Add Expense") },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.testTag(if (isTodoTab) "add_todo_fab" else "add_expense_fab")
                    )
                }
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        FolioTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    TabNavIcon(
                                        tab = tab,
                                        selected = selected,
                                        pendingTodoCount = pendingTodoCount
                                    )
                                },
                                label = { Text(stringResource(id = tab.labelRes)) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    val isTodoTab = currentTab == FolioTab.TODO
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        header = {
                            FloatingActionButton(
                                onClick = {
                                    if (isTodoTab) {
                                        editingTodo = null
                                        showTodoSheet = true
                                    } else {
                                        editingExpense = null
                                        prefillTodoForExpense = null
                                        showExpenseSheet = true
                                    }
                                },
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier
                                    .padding(vertical = 12.dp)
                                    .testTag(if (isTodoTab) "add_todo_fab" else "add_expense_fab")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = stringResource(
                                        id = if (isTodoTab) R.string.add_todo_cd else R.string.add_expense_cd
                                    )
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxHeight()
                            .windowInsetsPadding(WindowInsets.navigationBars)
                    ) {
                        FolioTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    TabNavIcon(
                                        tab = tab,
                                        selected = selected,
                                        pendingTodoCount = pendingTodoCount
                                    )
                                },
                                label = { Text(stringResource(id = tab.labelRes)) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }

                Box(
                    contentAlignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize()
                ) {
                    val contentModifier = Modifier
                        .widthIn(max = if (currentTab == FolioTab.LEDGER) 1100.dp else 720.dp)
                        .fillMaxSize()

                    when (val state = dashboardState) {
                        is UiState.Loading -> {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.fillMaxSize()
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Text(
                                        text = "Opening your ledger…",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        is UiState.Error -> {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(24.dp)
                            ) {
                                Surface(
                                    shape = MaterialTheme.shapes.large,
                                    color = MaterialTheme.colorScheme.errorContainer,
                                    modifier = Modifier.widthIn(max = 420.dp)
                                ) {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.padding(20.dp)
                                    ) {
                                        Text(
                                            text = "Could not sync ledger",
                                            style = MaterialTheme.typography.titleLarge,
                                            color = MaterialTheme.colorScheme.onErrorContainer
                                        )
                                        Text(
                                            text = state.message,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onErrorContainer
                                        )
                                    }
                                }
                            }
                        }

                        is UiState.Success<FolioDashboardData> -> {
                            when (currentTab) {
                                FolioTab.OVERVIEW -> {
                                    OverviewScreen(
                                        data = state.data,
                                        userPhotoUrl = userPhotoUrl,
                                        onPreviousMonth = viewModel::selectPreviousMonth,
                                        onNextMonth = viewModel::selectNextMonth,
                                        onOpenSettings = { showSettingsSheet = true },
                                        onAddExpense = {
                                            editingExpense = null
                                            prefillTodoForExpense = null
                                            showExpenseSheet = true
                                        },
                                        onEditExpense = { expense ->
                                            editingExpense = expense
                                            prefillTodoForExpense = null
                                            showExpenseSheet = true
                                        },
                                        onSeeAllLedger = { currentTab = FolioTab.LEDGER },
                                        onSelectCategoryShortcut = { cat ->
                                            if (selectedCategory != cat) {
                                                viewModel.toggleCategoryFilter(cat)
                                            }
                                            currentTab = FolioTab.LEDGER
                                        },
                                        modifier = contentModifier
                                    )
                                }

                                FolioTab.LEDGER -> {
                                    LedgerScreen(
                                        data = state.data,
                                        searchQuery = searchQuery,
                                        selectedCategory = selectedCategory,
                                        recurringOnly = recurringOnly,
                                        onSearchChange = viewModel::setSearchQuery,
                                        onToggleCategory = viewModel::toggleCategoryFilter,
                                        onToggleRecurring = viewModel::toggleRecurringOnly,
                                        onEditExpense = { expense ->
                                            editingExpense = expense
                                            prefillTodoForExpense = null
                                            showExpenseSheet = true
                                        },
                                        onDeleteExpense = { id ->
                                            viewModel.deleteExpense(id)
                                        },
                                        modifier = contentModifier
                                    )
                                }

                                FolioTab.TODO -> {
                                    TodoScreen(
                                        todosState = todosState,
                                        currency = activeCurrency,
                                        activeFilter = todoFilter,
                                        onSelectFilter = viewModel::setTodoFilter,
                                        onToggleTodo = viewModel::toggleTodo,
                                        onEditTodo = { todo ->
                                            editingTodo = todo
                                            showTodoSheet = true
                                        },
                                        onAddTodo = {
                                            editingTodo = null
                                            showTodoSheet = true
                                        },
                                        onLogAsExpense = { todo ->
                                            editingExpense = null
                                            prefillTodoForExpense = todo
                                            showExpenseSheet = true
                                        },
                                        onClearCompleted = viewModel::clearCompletedTodos,
                                        modifier = contentModifier
                                    )
                                }

                                FolioTab.INSIGHTS -> {
                                    InsightsScreen(
                                        data = state.data,
                                        modifier = contentModifier
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showExpenseSheet) {
        val linkedTodo = prefillTodoForExpense
        ExpenseEditorSheet(
            existingExpense = editingExpense,
            prefillTodo = linkedTodo,
            currency = activeCurrency,
            isSaving = isSaving,
            onDismiss = {
                showExpenseSheet = false
                prefillTodoForExpense = null
            },
            onSave = { title, amountCents, category, paymentMethod, note, incurredAtMillis, recurring ->
                viewModel.saveExpense(
                    existingId = editingExpense?.id,
                    title = title,
                    amountCents = amountCents,
                    category = category,
                    paymentMethod = paymentMethod,
                    note = note,
                    incurredAtMillis = incurredAtMillis,
                    recurring = recurring,
                    onComplete = {
                        if (linkedTodo != null && !linkedTodo.completed) {
                            viewModel.toggleTodo(linkedTodo)
                        }
                        prefillTodoForExpense = null
                        showExpenseSheet = false
                    }
                )
            },
            onDelete = if (editingExpense != null) {
                { expenseId ->
                    viewModel.deleteExpense(expenseId) {
                        showExpenseSheet = false
                    }
                }
            } else {
                null
            }
        )
    }

    if (showTodoSheet) {
        TodoEditorSheet(
            existingTodo = editingTodo,
            currency = activeCurrency,
            isSaving = isSaving,
            onDismiss = { showTodoSheet = false },
            onSave = { title, priority, category, estimatedAmountCents, dueAtMillis, note ->
                viewModel.saveTodo(
                    existing = editingTodo,
                    title = title,
                    priority = priority,
                    category = category,
                    estimatedAmountCents = estimatedAmountCents,
                    dueAtMillis = dueAtMillis,
                    note = note,
                    onComplete = { showTodoSheet = false }
                )
            },
            onDelete = if (editingTodo != null) {
                { todoId ->
                    viewModel.deleteTodo(todoId) {
                        showTodoSheet = false
                    }
                }
            } else {
                null
            }
        )
    }

    if (showSettingsSheet) {
        BudgetSettingsSheet(
            profile = activeProfile,
            userEmail = userEmail,
            isSaving = isSaving,
            onDismiss = { showSettingsSheet = false },
            onSave = { name, budgetCents, currencyCode ->
                viewModel.saveBudgetSettings(
                    displayName = name,
                    monthlyBudgetCents = budgetCents,
                    currencyCode = currencyCode,
                    onComplete = { showSettingsSheet = false }
                )
            },
            onSignOut = {
                showSettingsSheet = false
                signOut(credentialManager = credentialManager, scope = scope)
            }
        )
    }
}

@Composable
private fun TabNavIcon(
    tab: FolioTab,
    selected: Boolean,
    pendingTodoCount: Int
) {
    val icon = if (selected) tab.selectedIcon else tab.unselectedIcon
    val label = stringResource(id = tab.labelRes)
    if (tab == FolioTab.TODO && pendingTodoCount > 0) {
        BadgedBox(
            badge = {
                Badge(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary
                ) {
                    Text(if (pendingTodoCount > 99) "99+" else pendingTodoCount.toString())
                }
            }
        ) {
            Icon(imageVector = icon, contentDescription = label)
        }
    } else {
        Icon(imageVector = icon, contentDescription = label)
    }
}
