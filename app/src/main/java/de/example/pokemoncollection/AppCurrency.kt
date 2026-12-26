package de.example.pokemoncollection

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

/** Display currency. Stored marketplace and custom prices remain EUR in the database. */
enum class AppCurrency(
    val preferenceValue: String,
    val isoCode: String,
    val displayName: String
) {
    EUR("EUR", "EUR", "Euro (€)"),
    USD("USD", "USD", "US Dollar ($)");

    companion object {
        fun fromPreference(value: String?): AppCurrency =
            values().firstOrNull { it.preferenceValue == value } ?: EUR
    }
}

/** Shared Compose state for converting EUR-backed values into the selected display currency. */
object AppCurrencyState {
    var current by mutableStateOf(AppCurrency.EUR)
    var usdPerEur by mutableStateOf<Double?>(null)
    var rateDay by mutableStateOf<String?>(null)

    fun fromEur(value: Double): Double = when (current) {
        AppCurrency.EUR -> value
        AppCurrency.USD -> usdPerEur?.let { value * it } ?: Double.NaN
    }

    fun toEur(value: Double): Double = when (current) {
        AppCurrency.EUR -> value
        AppCurrency.USD -> usdPerEur?.let { value / it } ?: Double.NaN
    }

    fun format(valueInEur: Double): String {
        val converted = fromEur(valueInEur)
        if (!converted.isFinite()) return "—"
        val locale = when {
            current == AppCurrency.USD -> Locale.US
            AppLanguageState.current == AppLanguage.GERMAN -> Locale.GERMANY
            else -> Locale.UK
        }
        return NumberFormat.getCurrencyInstance(locale).apply {
            currency = Currency.getInstance(current.isoCode)
        }.format(converted)
    }

    fun formatInput(valueInEur: Double): String {
        val converted = fromEur(valueInEur)
        if (!converted.isFinite()) return ""
        val locale = if (AppLanguageState.current == AppLanguage.GERMAN) {
            Locale.GERMANY
        } else {
            Locale.US
        }
        return DecimalFormat("0.##", DecimalFormatSymbols.getInstance(locale))
            .format(converted)
    }

    fun formatAxis(valueInEur: Double, maximumFractionDigits: Int = 0): String {
        val converted = fromEur(valueInEur)
        if (!converted.isFinite()) return "—"
        val locale = when {
            current == AppCurrency.USD -> Locale.US
            AppLanguageState.current == AppLanguage.GERMAN -> Locale.GERMANY
            else -> Locale.UK
        }
        return NumberFormat.getCurrencyInstance(locale).apply {
            currency = Currency.getInstance(current.isoCode)
            minimumFractionDigits = 0
            this.maximumFractionDigits = maximumFractionDigits
        }.format(converted)
    }
}
