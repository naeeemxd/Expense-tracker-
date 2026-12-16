package com.example.data.model

import androidx.annotation.Keep
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.PhoneIphone
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.ui.theme.CatDining
import com.example.ui.theme.CatEntertainment
import com.example.ui.theme.CatGroceries
import com.example.ui.theme.CatHealth
import com.example.ui.theme.CatHome
import com.example.ui.theme.CatOther
import com.example.ui.theme.CatShopping
import com.example.ui.theme.CatTransport
import com.example.ui.theme.CatTravel
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale
import kotlin.math.abs

enum class ExpenseCategory(
    val label: String,
    val icon: ImageVector,
    val color: Color
) {
    DINING("Dining", Icons.Rounded.Restaurant, CatDining),
    GROCERIES("Groceries", Icons.Rounded.ShoppingCart, CatGroceries),
    TRANSPORT("Transport", Icons.Rounded.DirectionsCar, CatTransport),
    SHOPPING("Shopping", Icons.Rounded.ShoppingBag, CatShopping),
    HOME("Home", Icons.Rounded.Home, CatHome),
    HEALTH("Health", Icons.Rounded.Favorite, CatHealth),
    ENTERTAINMENT("Leisure", Icons.Rounded.Movie, CatEntertainment),
    TRAVEL("Travel", Icons.Rounded.Flight, CatTravel),
    OTHER("Other", Icons.Rounded.Category, CatOther);

    companion object {
        fun fromWire(raw: String?): ExpenseCategory =
            entries.firstOrNull { it.name == raw } ?: OTHER
    }
}

enum class PaymentMethod(
    val label: String,
    val icon: ImageVector
) {
    CARD("Card", Icons.Rounded.CreditCard),
    DIGITAL("Digital", Icons.Rounded.PhoneIphone),
    CASH("Cash", Icons.Rounded.Payments),
    BANK("Bank", Icons.Rounded.AccountBalance);

    companion object {
        fun fromWire(raw: String?): PaymentMethod =
            entries.firstOrNull { it.name == raw } ?: CARD
    }
}

enum class CurrencyOption(
    val code: String,
    val symbol: String,
    val label: String,
    val zeroDecimal: Boolean = false
) {
    USD("USD", "$", "US Dollar"),
    EUR("EUR", "€", "Euro"),
    GBP("GBP", "£", "British Pound"),
    JPY("JPY", "¥", "Japanese Yen", zeroDecimal = true),
    CAD("CAD", "CA$", "Canadian Dollar"),
    AUD("AUD", "A$", "Australian Dollar"),
    INR("INR", "₹", "Indian Rupee"),
    AED("AED", "AED", "UAE Dirham");

    fun formatCents(cents: Long, includeDecimals: Boolean = true): String {
        val formatter = NumberFormat.getCurrencyInstance(Locale.US)
        formatter.currency = Currency.getInstance(code)
        val divisor = if (zeroDecimal) 1.0 else 100.0
        val amount = abs(cents) / divisor
        if (zeroDecimal || !includeDecimals) {
            formatter.maximumFractionDigits = 0
            formatter.minimumFractionDigits = 0
        } else {
            formatter.maximumFractionDigits = 2
            formatter.minimumFractionDigits = 2
        }
        val formatted = formatter.format(amount)
        return if (cents < 0) "-$formatted" else formatted
    }

    fun toMinorUnits(input: Double): Long {
        val factor = if (zeroDecimal) 1.0 else 100.0
        return kotlin.math.round(input * factor).toLong()
    }

    fun toMajorString(cents: Long): String {
        return if (zeroDecimal) {
            cents.toString()
        } else {
            String.format(Locale.US, "%.2f", cents / 100.0)
        }
    }

    companion object {
        fun fromWire(raw: String?): CurrencyOption =
            entries.firstOrNull { it.code == raw } ?: USD
    }
}

@Keep
@IgnoreExtraProperties
data class Expense(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val amountCents: Long = 0L,
    val category: String = ExpenseCategory.OTHER.name,
    val paymentMethod: String = PaymentMethod.CARD.name,
    val note: String? = null,
    val incurredAtMillis: Long = 0L,
    val recurring: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val categoryEnum: ExpenseCategory
        get() = ExpenseCategory.fromWire(category)

    val paymentMethodEnum: PaymentMethod
        get() = PaymentMethod.fromWire(paymentMethod)
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val monthlyBudgetCents: Long = DEFAULT_BUDGET_CENTS,
    val currencyCode: String = CurrencyOption.USD.code,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val currency: CurrencyOption
        get() = CurrencyOption.fromWire(currencyCode)

    companion object {
        const val DEFAULT_BUDGET_CENTS = 250_000L
    }
}

enum class TodoPriority(
    val label: String,
    val color: Color,
    val weight: Int
) {
    HIGH("High", CatDining, 3),
    MEDIUM("Medium", CatShopping, 2),
    LOW("Low", CatGroceries, 1);

    companion object {
        fun fromWire(raw: String?): TodoPriority =
            entries.firstOrNull { it.name == raw } ?: MEDIUM
    }
}

@Keep
@IgnoreExtraProperties
data class TodoItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val completed: Boolean = false,
    val priority: String = TodoPriority.MEDIUM.name,
    val category: String = ExpenseCategory.OTHER.name,
    val estimatedAmountCents: Long? = null,
    val dueAtMillis: Long? = null,
    val note: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val priorityEnum: TodoPriority
        get() = TodoPriority.fromWire(priority)

    val categoryEnum: ExpenseCategory
        get() = ExpenseCategory.fromWire(category)
}
