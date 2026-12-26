package de.example.pokemoncollection

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import de.example.pokemoncollection.ui.common.OutlinedIconButton
import androidx.compose.runtime.*
import androidx.core.view.WindowCompat
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.lifecycleScope
import android.util.Log
import de.example.pokemoncollection.data.price.CardCorpusPriceClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import coil3.compose.SubcomposeAsyncImage
import de.example.pokemoncollection.data.local.CollectionEntryEntity
import de.example.pokemoncollection.ui.backup.BackupScreen
import de.example.pokemoncollection.ui.collection.CollectionScreen
import de.example.pokemoncollection.ui.home.HomeViewModel
import de.example.pokemoncollection.ui.home.PriceHistoryPoint
import de.example.pokemoncollection.ui.home.PriceOverviewCard
import java.util.Locale
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlinx.coroutines.launch
import de.example.pokemoncollection.ui.scanner.ScannerScreen
import de.example.pokemoncollection.ui.sets.SetsScreen
import de.example.pokemoncollection.ui.profiles.ProfilesScreen
import de.example.pokemoncollection.ui.common.AppButton
import de.example.pokemoncollection.ui.common.AppSuccessOverlay
import de.example.pokemoncollection.ui.common.InfoIconButton

private val PokemonRed = Color(0xFFE53935)

private val LightColors = lightColorScheme(
    primary = PokemonRed,
    onPrimary = Color.White,
    secondary = Color(0xFF424242),
    background = Color(0xFFF5F5F5),
    surface = Color.White,
    onSurface = Color(0xFF202020)
)

private val DarkColors = darkColorScheme(
    primary = PokemonRed,
    onPrimary = Color.White,
    secondary = Color(0xFFAAAAAA),
    background = Color(0xFF151515),
    surface = Color(0xFF242424),
    onSurface = Color(0xFFF5F5F5)
)

private enum class SettingsPage {
    MENU,
    BACKUP,
    APPEARANCE,
    LANGUAGE,
    CURRENCY
}

private enum class AppThemeMode(val preferenceValue: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromPreference(value: String?): AppThemeMode =
            values().firstOrNull { it.preferenceValue == value } ?: SYSTEM
    }
}

private const val APP_PREFERENCES_NAME = "pkmn_scanner_preferences"
private const val THEME_MODE_KEY = "theme_mode"
private const val APP_LANGUAGE_KEY = "app_language"
private const val APP_CURRENCY_KEY = "app_currency"
private const val USD_PER_EUR_KEY = "cardcorpus_usd_per_eur"
private const val CURRENCY_RATE_DAY_KEY = "cardcorpus_currency_rate_day"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val preferences = getSharedPreferences(APP_PREFERENCES_NAME, android.content.Context.MODE_PRIVATE)
        val initialLanguage = AppLanguage.fromPreference(preferences.getString(APP_LANGUAGE_KEY, null))
        AppLanguageState.current = initialLanguage
        val cachedUsdPerEur = preferences.getString(USD_PER_EUR_KEY, null)
            ?.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
        val storedCurrency = AppCurrency.fromPreference(preferences.getString(APP_CURRENCY_KEY, null))
        val initialCurrency = if (storedCurrency == AppCurrency.USD && cachedUsdPerEur == null) {
            AppCurrency.EUR
        } else {
            storedCurrency
        }
        AppCurrencyState.current = initialCurrency
        AppCurrencyState.usdPerEur = cachedUsdPerEur
        AppCurrencyState.rateDay = preferences.getString(CURRENCY_RATE_DAY_KEY, null)
        if (initialCurrency != storedCurrency) {
            preferences.edit().putString(APP_CURRENCY_KEY, initialCurrency.preferenceValue).apply()
        }

        // CardCorpus publishes current ECB-based exchange rates daily. Keep the last
        // successful rate locally so the selected currency remains usable offline.
        lifecycleScope.launch {
            try {
                val response = withContext(Dispatchers.IO) {
                    CardCorpusPriceClient.api.getExchangeRates()
                }
                val baseCurrency = response.get("base")?.asString
                val usdRate = if (baseCurrency == "EUR") {
                    response.getAsJsonObject("rates")?.get("USD")?.asDouble
                } else {
                    null
                }
                val rateDay = response.get("day")?.asString
                if (usdRate != null && usdRate.isFinite() && usdRate > 0.0) {
                    AppCurrencyState.usdPerEur = usdRate
                    AppCurrencyState.rateDay = rateDay
                    preferences.edit()
                        .putString(USD_PER_EUR_KEY, usdRate.toString())
                        .putString(CURRENCY_RATE_DAY_KEY, rateDay)
                        .apply()
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                Log.w("PkmnScanner", "CardCorpus exchange rates could not be refreshed; using cached rate.", exception)
            }
        }

        setContent {
            var appLanguage by remember { mutableStateOf(initialLanguage) }
            var appCurrency by remember { mutableStateOf(initialCurrency) }
            var themeMode by remember {
                mutableStateOf(
                    AppThemeMode.fromPreference(preferences.getString(THEME_MODE_KEY, null))
                )
            }

            PokemonAppTheme(themeMode = themeMode) {
                PokemonCollectionApp(
                    themeMode = themeMode,
                    appLanguage = appLanguage,
                    appCurrency = appCurrency,
                    onAppCurrencyChange = { newCurrency ->
                        appCurrency = newCurrency
                        AppCurrencyState.current = newCurrency
                        preferences.edit()
                            .putString(APP_CURRENCY_KEY, newCurrency.preferenceValue)
                            .apply()
                    },
                    onAppLanguageChange = { newLanguage ->
                        appLanguage = newLanguage
                        AppLanguageState.current = newLanguage
                        preferences.edit()
                            .putString(APP_LANGUAGE_KEY, newLanguage.preferenceValue)
                            .apply()
                    },
                    onThemeModeChange = { newMode ->
                        themeMode = newMode
                        preferences.edit()
                            .putString(THEME_MODE_KEY, newMode.preferenceValue)
                            .apply()
                    }
                )
            }
        }
    }
}

@Composable
private fun PokemonAppTheme(
    themeMode: AppThemeMode,
    content: @Composable () -> Unit
) {
    val systemDarkTheme = isSystemInDarkTheme()
    val darkTheme = when (themeMode) {
        AppThemeMode.SYSTEM -> systemDarkTheme
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
    }

    val view = LocalView.current
    SideEffect {
        val window = (view.context as? Activity)?.window
        if (window != null) {
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}

@Composable
private fun PokemonCollectionApp(
    themeMode: AppThemeMode,
    appLanguage: AppLanguage,
    appCurrency: AppCurrency,
    onAppCurrencyChange: (AppCurrency) -> Unit,
    onAppLanguageChange: (AppLanguage) -> Unit,
    onThemeModeChange: (AppThemeMode) -> Unit
) {
    var selectedTab by rememberSaveable {
        mutableIntStateOf(0)
    }

    var tabHistory by rememberSaveable {
        mutableStateOf<List<Int>>(emptyList())
    }

    val tabStateHolder = rememberSaveableStateHolder()

    var collectionEntryToOpen by remember {
        mutableStateOf<CollectionEntryEntity?>(null)
    }
    var cardOpenedFromWishlist by remember { mutableStateOf(false) }

    // Non-null only when details are opened from the filtered price-overview list.
    var collectionSwipeEntries by remember {
        mutableStateOf<List<CollectionEntryEntity>?>(null)
    }

    var setsResetKey by rememberSaveable {
        mutableIntStateOf(0)
    }

    var settingsPage by rememberSaveable {
        mutableStateOf(SettingsPage.MENU)
    }

    var showSettings by rememberSaveable {
        mutableStateOf(false)
    }

    fun navigateToTab(tab: Int) {
        if (tab !in 0..4 || tab == selectedTab) return

        tabHistory = tabHistory + selectedTab
        selectedTab = tab
    }

    fun navigateBack() {
        when {
            showSettings && settingsPage != SettingsPage.MENU -> {
                settingsPage = SettingsPage.MENU
            }

            showSettings -> {
                showSettings = false
            }

            tabHistory.isNotEmpty() -> {
                selectedTab = tabHistory.last()
                tabHistory = tabHistory.dropLast(1)
            }

            selectedTab != 0 -> {
                selectedTab = 0
            }

            else -> Unit
        }
    }

    BackHandler(enabled = true) {
        navigateBack()
    }

    Scaffold(
        bottomBar = {
            NavigationBar {
                val tabs = listOf(
                    "Home",
                    "Sammlung".localized(),
                    "Sets",
                    "Scanner",
                    "Profile".localized()
                )

                tabs.forEachIndexed { index, title ->
                    NavigationBarItem(
                        selected = selectedTab == index,
                        onClick = {
                            if (index == selectedTab) {
                                if (index == 0 && showSettings) {
                                    showSettings = false
                                }
                                if (index == 2) {
                                    setsResetKey++
                                }
                                return@NavigationBarItem
                            }

                            showSettings = false
                            navigateToTab(index)

                            if (index == 2) {
                                setsResetKey++
                            }
                        },
                        icon = {
                            NavigationIcon(
                                index = index,
                                description = title
                            )
                        },
                        label = null
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            tabStateHolder.SaveableStateProvider(key = selectedTab) {
                when (selectedTab) {
                    0 -> {
                        if (showSettings) {
                            when (settingsPage) {
                                SettingsPage.MENU -> SettingsMenuScreen(
                                    onBackClick = { showSettings = false },
                                    onBackupClick = {
                                        settingsPage = SettingsPage.BACKUP
                                    },
                                    onAppearanceClick = {
                                        settingsPage = SettingsPage.APPEARANCE
                                    },
                                    onLanguageClick = {
                                        settingsPage = SettingsPage.LANGUAGE
                                    },
                                    onCurrencyClick = {
                                        settingsPage = SettingsPage.CURRENCY
                                    }
                                )

                                SettingsPage.BACKUP -> BackupScreen(
                                    onBackClick = {
                                        settingsPage = SettingsPage.MENU
                                    }
                                )

                                SettingsPage.APPEARANCE -> AppearanceSettingsScreen(
                                    themeMode = themeMode,
                                    onThemeModeChange = onThemeModeChange,
                                    onBackClick = {
                                        settingsPage = SettingsPage.MENU
                                    }
                                )

                                SettingsPage.LANGUAGE -> LanguageSettingsScreen(
                                    appLanguage = appLanguage,
                                    onLanguageChange = onAppLanguageChange,
                                    onBackClick = {
                                        settingsPage = SettingsPage.MENU
                                    }
                                )

                                SettingsPage.CURRENCY -> CurrencySettingsScreen(
                                    appCurrency = appCurrency,
                                    onCurrencyChange = onAppCurrencyChange,
                                    exchangeRate = AppCurrencyState.usdPerEur,
                                    rateDay = AppCurrencyState.rateDay,
                                    onBackClick = {
                                        settingsPage = SettingsPage.MENU
                                    }
                                )
                            }
                        } else {
                            HomeScreen(
                                onSettingsClick = {
                                    settingsPage = SettingsPage.MENU
                                    showSettings = true
                                },
                                onCollectionClick = {
                                    navigateToTab(1)
                                },
                                onOpenPriceCard = { entry, swipeEntries ->
                                    collectionEntryToOpen = entry
                                    cardOpenedFromWishlist = false
                                    collectionSwipeEntries = swipeEntries
                                    navigateToTab(2)
                                }
                            )
                        }
                    }

                    1 -> CollectionScreen(
                        onCardSelected = { entry ->
                            collectionEntryToOpen = entry
                            cardOpenedFromWishlist = false
                            collectionSwipeEntries = null
                            navigateToTab(2)
                        }
                    )

                    2 -> SetsScreen(
                        collectionEntryToOpen = collectionEntryToOpen,
                        openedFromWishlist = cardOpenedFromWishlist,
                        collectionSwipeEntries = collectionSwipeEntries,
                        onCollectionEntryHandled = {
                            collectionEntryToOpen = null
                        },
                        onBackToCollection = {
                            collectionSwipeEntries = null
                            cardOpenedFromWishlist = false
                            navigateBack()
                        },
                        resetKey = setsResetKey
                    )

                    3 -> ScannerScreen()

                    4 -> ProfilesScreen(
                        onProfileContextChanged = {
                            // Verhindert, dass eine vorgemerkte Karte aus dem vorherigen
                            // Profil später versehentlich geöffnet wird. Die Profilseite
                            // bleibt beim Wechsel oder Löschen geöffnet.
                            collectionEntryToOpen = null
                            cardOpenedFromWishlist = false
                        },
                        onWishlistCardSelected = { entry ->
                            collectionEntryToOpen = entry.toCollectionEntry()
                            cardOpenedFromWishlist = true
                            collectionSwipeEntries = null
                            navigateToTab(2)
                        }
                    )
                }
            }

            AppSuccessOverlay(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 8.dp)
            )
        }
    }
}

// --------------------------------------------------
// Navigation
// --------------------------------------------------

@Composable
fun NavigationIcon(
    index: Int,
    description: String
) {
    Box(
        modifier = Modifier
            .size(26.dp)
            .semantics {
                contentDescription = description
            },
        contentAlignment = Alignment.Center
    ) {
        when (index) {
            0 -> Icon(
                imageVector = Icons.Filled.Home,
                contentDescription = description,
                modifier = Modifier.fillMaxSize()
            )

            1 -> BookIcon()
            2 -> SetsIcon()
            3 -> CameraIcon()
            4 -> ProfilesIcon()
        }
    }
}

// --------------------------------------------------
// Home
// --------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onSettingsClick: () -> Unit,
    onCollectionClick: () -> Unit,
    onOpenPriceCard: (CollectionEntryEntity, List<CollectionEntryEntity>) -> Unit,
    homeViewModel: HomeViewModel = viewModel()
) {
    val homeUiState by homeViewModel.uiState.collectAsState()
    val isRefreshingPrices by homeViewModel.isRefreshingPrices.collectAsState()
    val priceSyncError by homeViewModel.priceSyncError.collectAsState()
    var selectedHistoryRange by rememberSaveable { mutableIntStateOf(30) }
    var showPriceHistoryDetails by rememberSaveable { mutableStateOf(false) }
    var isPriceDevelopmentExpanded by rememberSaveable { mutableStateOf(false) }
    var showPriceOverview by rememberSaveable { mutableStateOf(false) }

    // Sortiere nach echten Kalenderdaten. Das letzte Datum der Historie ist
    // der feste Endpunkt aller drei Zeitfenster.
    val sortedPriceHistory = remember(homeUiState.priceHistory) {
        homeUiState.priceHistory.mapNotNull { point ->
            runCatching { LocalDate.parse(point.day) }
                .getOrNull()
                ?.let { date -> date to point }
        }.sortedBy { it.first }
    }
    val historyRangeEnd = sortedPriceHistory.lastOrNull()?.first
    val historyRangeStart = historyRangeEnd?.minusDays((selectedHistoryRange - 1).toLong())
    val visibleHistory = if (historyRangeStart != null && historyRangeEnd != null) {
        sortedPriceHistory
            .filter { (date, _) -> !date.isBefore(historyRangeStart) && !date.isAfter(historyRangeEnd) }
            .map { it.second }
    } else {
        emptyList()
    }

    val totalCardsValue = if (homeUiState.isLoading) {
        "…"
    } else {
        homeUiState.totalCardCount.toString()
    }

    val totalCardsUnit = if (homeUiState.totalCardCount == 1) {
        "Karte".localized()
    } else {
        "Karten".localized()
    }

    val uniqueCardsValue = if (homeUiState.isLoading) {
        "…"
    } else {
        homeUiState.uniqueCardCount.toString()
    }

    val uniqueCardsDescription = "verschiedene Karten gesammelt".localized()

    val setCountValue = if (homeUiState.isLoading) {
        "…"
    } else {
        homeUiState.setCount.toString()
    }

    val setCountDescription = if (homeUiState.setCount == 1) {
        "Set mit Karten in deiner Sammlung".localized()
    } else {
        "Sets mit Karten in deiner Sammlung".localized()
    }

    PullToRefreshBox(
        isRefreshing = isRefreshingPrices,
        onRefresh = { homeViewModel.refreshPrices() },
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Pokémon".localized(),
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )

                Text(
                    text = "Collection".localized(),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                OutlinedIconButton(onClick = onSettingsClick) {
                    SettingsIcon()
                }
                Pokeball(
                    modifier = Modifier.size(52.dp)
                )
            }
        }

        // --------------------------------------------------
        // Meine Sammlung
        // --------------------------------------------------

        Card(
            onClick = onCollectionClick,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primary
            )
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Meine Sammlung".localized(),
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold
                )

                // Gesamtzahl der Karten
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    AnimatedCountText(
                        value = totalCardsValue,
                        style = MaterialTheme.typography.headlineLarge.copy(
                            fontSize = 36.sp,
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum"
                        )
                    )

                    Text(
                        text = totalCardsUnit,
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                // Unterschiedliche Karten
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AnimatedCountText(
                        value = uniqueCardsValue,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum"
                        )
                    )

                    Text(
                        text = uniqueCardsDescription,
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Normal
                    )
                }

                // Sets mit vorhandenen Karten
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AnimatedCountText(
                        value = setCountValue,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum"
                        )
                    )

                    Text(
                        text = setCountDescription,
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Normal
                    )
                }
            }
        }

        // --------------------------------------------------
        // Sammlungswert
        // --------------------------------------------------

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Sammlungswert".localized(),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold
                )

                Text(
                    text = (homeUiState.collectionValue?.let(::formatEuro) ?: "Keine Preisdaten".localized()).localized(),
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )

                val coverageText = when {
                    homeUiState.isLoading -> "Preisdaten werden geladen …"
                    homeUiState.pricedEntryCount > 0 && homeUiState.unpricedEntryCount == 0 ->
                        "${homeUiState.pricedEntryCount} Einträge bepreist"
                    homeUiState.pricedEntryCount > 0 ->
                        "${homeUiState.pricedEntryCount} von ${homeUiState.pricedEntryCount + homeUiState.unpricedEntryCount} berücksichtigten Einträgen bepreist"
                    homeUiState.excludedEntryCount > 0 && homeUiState.pricedEntryCount == 0 &&
                            homeUiState.unpricedEntryCount == 0 ->
                        "Alle Einträge von der Bewertung ausgeschlossen".localized()
                    homeUiState.unpricedEntryCount > 0 ->
                        "Keine Preisdaten für ${homeUiState.unpricedEntryCount} berücksichtigte Einträge"
                    else -> "Keine Preisdaten".localized()
                }
                val coverageWithExcluded = if (homeUiState.excludedEntryCount > 0) {
                    "$coverageText · ${homeUiState.excludedEntryCount} ausgeschlossen"
                } else {
                    coverageText
                }
                Text(
                    text = coverageWithExcluded.localized(),
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
                priceSyncError?.let { error ->
                    Text(
                        text = "Preisabruf fehlgeschlagen: $error".localized(),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                if (homeUiState.unpricedEntryCount > 0 && homeUiState.collectionValue != null) {
                    Text(
                        text = "Teilwert · nicht alle Karten bepreist".localized(),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }

                homeUiState.priceDay?.let { day ->
                    Text(
                        text = "Letzter verwendeter Preisstand: $day".localized(),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                    )
                }

                HorizontalDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { isPriceDevelopmentExpanded = !isPriceDevelopmentExpanded }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Preisentwicklung".localized(),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Icon(
                        imageVector = if (isPriceDevelopmentExpanded) {
                            Icons.Filled.KeyboardArrowUp
                        } else {
                            Icons.Filled.KeyboardArrowDown
                        },
                        contentDescription = if (isPriceDevelopmentExpanded) "Preisentwicklung einklappen".localized() else "Preisentwicklung ausklappen".localized()
                    )
                }

                if (isPriceDevelopmentExpanded) {
                    if (homeUiState.priceHistory.isNotEmpty() && historyRangeStart != null && historyRangeEnd != null) {
                        HistoryRangeSelector(
                            selectedRange = selectedHistoryRange,
                            onRangeSelected = { selectedHistoryRange = it },
                            showInfo = true
                        )
                        PriceHistoryChart(
                            points = visibleHistory,
                            rangeStart = historyRangeStart,
                            rangeEnd = historyRangeEnd,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(190.dp)
                                .clickable { showPriceHistoryDetails = true }
                        )
                        visibleHistory.lastOrNull()?.let { latest ->
                            val firstAvailableDay = visibleHistory.firstOrNull()?.day
                            val requestedStart = historyRangeStart.toString()
                            val hasPartialCoverage = visibleHistory.any { it.coveredEntries < it.totalEntries }
                            val availabilityText = when {
                                firstAvailableDay != null && firstAvailableDay > requestedStart ->
                                    "Historische Daten ab $firstAvailableDay verfügbar".localized()
                                hasPartialCoverage ->
                                    "Teilweise historische Daten verfügbar".localized()
                                else ->
                                    "Daten für den gesamten Zeitraum".localized()
                            }
                            Text(
                                text = "${historyRangeStart.format(appDateFormatter())} – " +
                                    "${historyRangeEnd.format(appDateFormatter())} · " +
                                    "${latest.coveredEntries}/${latest.totalEntries} bepreiste Einträge im Verlauf".localized(),
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                            )
                            Text(
                                text = "$availabilityText · Diagramm antippen für Details".localized(),
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                            )
                        }
                    } else if (homeUiState.pricedEntryCount > 0) {
                        Text(
                            text = "Verlauf wird geladen …".localized(),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                        )
                    } else {
                        Text(
                            text = "Keine historischen Preisdaten.".localized(),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                        )
                    }

                    AppButton(
                        onClick = { showPriceOverview = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Detaillierte Preisübersicht".localized())
                    }
                }
            }
        }
    }
    }

    if (showPriceHistoryDetails && historyRangeStart != null && historyRangeEnd != null) {
        PriceHistoryDetailDialog(
            points = visibleHistory,
            selectedRange = selectedHistoryRange,
            rangeStart = historyRangeStart,
            rangeEnd = historyRangeEnd,
            onRangeSelected = { selectedHistoryRange = it },
            isRefreshingPrices = isRefreshingPrices,
            onRefresh = { homeViewModel.refreshPrices() },
            onDismiss = { showPriceHistoryDetails = false }
        )
    }

    if (showPriceOverview) {
        PriceOverviewDialog(
            pricedCards = homeUiState.pricedCards,
            unpricedCards = homeUiState.unpricedCards,
            isLoading = homeUiState.isLoading,
            onSetExpanded = { catalogId, setId ->
                homeViewModel.loadSetCardOrder(catalogId, setId)
            },
            onDismiss = { showPriceOverview = false },
            onCardSelected = { entry, swipeEntries ->
                // Der HomeScreen-Zustand bleibt im SaveableStateHolder erhalten.
                // Beim Zurückkehren aus den Details wird so dieselbe gefilterte
                // Preisübersicht mit Suchtext und ausgewähltem Tab wieder angezeigt.
                onOpenPriceCard(entry, swipeEntries)
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PriceOverviewDialog(
    pricedCards: List<PriceOverviewCard>,
    unpricedCards: List<PriceOverviewCard>,
    isLoading: Boolean,
    onSetExpanded: (catalogId: String, setId: String) -> Unit,
    onDismiss: () -> Unit,
    onCardSelected: (CollectionEntryEntity, List<CollectionEntryEntity>) -> Unit
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var expandedSetKeys by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val visibleCards = if (selectedTab == 0) pricedCards else unpricedCards
    val normalizedQuery = searchQuery.trim().lowercase(Locale.ROOT)
    val matchingCards = remember(visibleCards, normalizedQuery) {
        if (normalizedQuery.isBlank()) {
            visibleCards
        } else {
            visibleCards.filter { card ->
                card.cardName.lowercase(Locale.ROOT).contains(normalizedQuery) ||
                        card.englishName.orEmpty().lowercase(Locale.ROOT).contains(normalizedQuery) ||
                        card.setName.lowercase(Locale.ROOT).contains(normalizedQuery) ||
                        card.sourceEntry.setId.lowercase(Locale.ROOT).contains(normalizedQuery) ||
                        card.setSearchAliases.any { alias ->
                            alias.lowercase(Locale.ROOT).contains(normalizedQuery)
                        }
            }
        }
    }
    // Gruppierung wie in "Meine Sammlung". Innerhalb eines Sets wird nach
    // der originalen CardCorpus-Kartenreihenfolge sortiert, nicht nach der
    // gedruckten Kartennummer. Da nur CollectionEntryEntity-Datensätze
    // verwendet werden, erscheinen keine nicht besessenen Karten.
    val groupedCards = remember(matchingCards) {
        matchingCards
            .groupBy { it.sourceEntry.catalog to it.sourceEntry.setId }
            .values
            .map { setCards ->
                setCards.sortedWith { first, second ->
                    comparePriceOverviewCardsBySetOrder(first, second)
                }
            }
            .sortedBy { cards -> cards.firstOrNull()?.setName.orEmpty().lowercase(Locale.ROOT) }
    }
    // Swipe-Navigation verwendet dieselbe Reihenfolge wie die sichtbare Liste,
    // jedoch ohne die reinen Set-Überschriften.
    val filteredCards = remember(groupedCards) { groupedCards.flatten() }
    val topTenCards = remember(pricedCards) {
        pricedCards.filter { it.currentPrice != null && !it.isExcludedFromValuation }
            .sortedByDescending { it.currentPrice }
            .take(10)
    }
    // Summe der Bestandswerte der zehn angezeigten Einträge:
    // aktueller Einzelkartenpreis multipliziert mit der vorhandenen Menge.
    val topTenCollectionValue = remember(topTenCards) {
        topTenCards.sumOf { card -> (card.currentPrice ?: 0.0) * card.quantity }
    }
    var showTopTenGrid by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(selectedTab, normalizedQuery) {
        gridState.scrollToItem(0)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 4.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    OutlinedIconButton(onClick = {
                        if (showTopTenGrid) showTopTenGrid = false else onDismiss()
                    }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = if (showTopTenGrid) "Zur Preisübersicht".localized() else "Zurück".localized()
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (showTopTenGrid) "10 wertvollste Karten".localized() else "Detaillierte Preisübersicht".localized(),
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold
                        )
                        if (showTopTenGrid || isLoading) {
                            Text(
                                text = if (showTopTenGrid) "Nach Einzelpreis sortiert".localized() else "Preisdaten werden geladen …".localized(),
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                            )
                        }
                    }
                    if (!showTopTenGrid) OutlinedIconButton(
                        enabled = filteredCards.isNotEmpty(),
                        onClick = { scope.launch { gridState.scrollToItem(0) } }
                    ) {
                        Icon(
                            imageVector = Icons.Filled.KeyboardArrowUp,
                            contentDescription = "Zum Anfang springen".localized()
                        )
                    }
                    if (!showTopTenGrid) OutlinedIconButton(
                        enabled = filteredCards.isNotEmpty(),
                        onClick = {
                            scope.launch {
                                val lastIndex = gridState.layoutInfo.totalItemsCount - 1
                                if (lastIndex >= 0) gridState.scrollToItem(lastIndex)
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Filled.KeyboardArrowDown,
                            contentDescription = "Zum Ende springen".localized()
                        )
                    }
                }

                AnimatedContent(
                    targetState = showTopTenGrid,
                    modifier = Modifier.fillMaxSize(),
                    transitionSpec = {
                        if (targetState) {
                            slideInHorizontally(
                                initialOffsetX = { fullWidth -> fullWidth },
                                animationSpec = tween(280)
                            ) + fadeIn(animationSpec = tween(220)) togetherWith
                                    (slideOutHorizontally(
                                        targetOffsetX = { fullWidth -> -fullWidth / 4 },
                                        animationSpec = tween(280)
                                    ) + fadeOut(animationSpec = tween(160)))
                        } else {
                            slideInHorizontally(
                                initialOffsetX = { fullWidth -> -fullWidth / 4 },
                                animationSpec = tween(280)
                            ) + fadeIn(animationSpec = tween(220)) togetherWith
                                    (slideOutHorizontally(
                                        targetOffsetX = { fullWidth -> fullWidth },
                                        animationSpec = tween(280)
                                    ) + fadeOut(animationSpec = tween(160)))
                        }
                    },
                    label = "price-overview-horizontal-navigation".localized()
                ) { showingTopTen ->
                    if (showingTopTen) {
                        if (topTenCards.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    "Keine aktuellen Preisdaten für deine Sammlung.".localized(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            Column(modifier = Modifier.fillMaxSize()) {
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.primaryContainer
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Gesamtwert".localized(),
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer
                                            )
                                            Text(
                                                text = "Preis × Anzahl".localized(),
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f)
                                            )
                                        }
                                        Text(
                                            text = formatEuro(topTenCollectionValue),
                                            fontSize = 20.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                }

                                LazyVerticalGrid(
                                    columns = GridCells.Fixed(2),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f),
                                    contentPadding = PaddingValues(10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    topTenCards.forEachIndexed { index, card ->
                                        item(key = "top-ten-${card.key}") {
                                            PriceOverviewCardItem(
                                                card = card,
                                                showPrices = true,
                                                rank = index + 1,
                                                onClick = {
                                                    onCardSelected(
                                                        card.sourceEntry,
                                                        topTenCards.map { it.sourceEntry }
                                                    )
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        Column(modifier = Modifier.fillMaxSize()) {
                            AppButton(
                                onClick = { showTopTenGrid = true },
                                enabled = topTenCards.isNotEmpty(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(14.dp),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            "10 wertvollste Karten".localized(),
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                        contentDescription = "Top 10 öffnen".localized()
                                    )
                                }
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                TabRow(selectedTabIndex = selectedTab) {
                                    Tab(
                                        selected = selectedTab == 0,
                                        onClick = { selectedTab = 0 },
                                        text = { Text("Mit Preisdaten (${pricedCards.size})".localized()) }
                                    )
                                    Tab(
                                        selected = selectedTab == 1,
                                        onClick = { selectedTab = 1 },
                                        text = { Text("Ohne Preisdaten (${unpricedCards.size})".localized()) }
                                    )
                                }
                
                                OutlinedTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    singleLine = true,
                                    label = { Text("Karte oder Set suchen".localized()) },
                                    trailingIcon = {
                                        if (searchQuery.isNotEmpty()) {
                                            OutlinedButton(onClick = { searchQuery = "" }) {
                                                Text("Löschen".localized())
                                            }
                                        }
                                    }
                                )
                
                                if (filteredCards.isEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(24.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (isLoading && visibleCards.isEmpty()) {
                                            CircularProgressIndicator()
                                        } else {
                                            Text(
                                                text = if (normalizedQuery.isNotBlank()) {
                                                    "Keine Karten für diese Suche gefunden.".localized()
                                                } else if (selectedTab == 0) {
                                                    "Keine Preisdaten für deine Sammlung.".localized()
                                                } else {
                                                    "Alle Karten sind bepreist.".localized()
                                                },
                                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                                            )
                                        }
                                    }
                                } else {
                                    LazyVerticalGrid(
                                        columns = GridCells.Fixed(2),
                                        state = gridState,
                                        modifier = Modifier.fillMaxSize(),
                                        contentPadding = PaddingValues(10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        groupedCards.forEach { setCards ->
                                            val firstCard = setCards.first()
                                            val setKey = "${firstCard.sourceEntry.catalog}::${firstCard.sourceEntry.setId}"
                                            val isExpanded = setKey in expandedSetKeys
                                            val uniqueCardCount = setCards.distinctBy { it.sourceEntry.cardId }.size
                                            val includedCards = setCards.filterNot { it.isExcludedFromValuation }
                                            val currentPriceEntries = includedCards.count { it.currentPrice != null }
                                            val currentCollectionValue = setCards.sumOf { card ->
                                                if (card.isExcludedFromValuation) 0.0
                                                else (card.currentPrice ?: 0.0) * card.quantity
                                            }
                                            val collectionValueText = if (currentPriceEntries > 0) {
                                                buildString {
                                                    append("Wert: ${formatEuro(currentCollectionValue)}")
                                                    if (currentPriceEntries < includedCards.size) {
                                                        append(" · $currentPriceEntries/${includedCards.size} Varianten bewertet")
                                                    }
                                                    val excludedCount = setCards.count { it.isExcludedFromValuation }
                                                    if (excludedCount > 0) {
                                                        append(" · $excludedCount ausgeschlossen")
                                                    }
                                                }.localized()
                                            } else if (includedCards.isEmpty()) {
                                                "Alle Karten ausgeschlossen".localized()
                                            } else {
                                                "Keine Preisdaten".localized()
                                            }
                                            item(
                                                key = "set-header-$setKey",
                                                span = { GridItemSpan(maxLineSpan) }
                                            ) {
                                                PriceOverviewSetHeader(
                                                    setName = firstCard.setName,
                                                    subtitle = "$uniqueCardCount Karten".localized(),
                                                    priceText = collectionValueText,
                                                    logoUrl = firstCard.setLogoUrl,
                                                    symbolUrl = firstCard.setSymbolUrl,
                                                    expanded = isExpanded,
                                                    onClick = {
                                                        if (isExpanded) {
                                                            expandedSetKeys = expandedSetKeys.filterNot { it == setKey }
                                                        } else {
                                                            onSetExpanded(
                                                                firstCard.sourceEntry.catalog,
                                                                firstCard.sourceEntry.setId
                                                            )
                                                            expandedSetKeys = expandedSetKeys + setKey
                                                        }
                                                    }
                                                )
                                            }
                                            if (isExpanded) {
                                                if (setCards.any { !it.isSetCardOrderLoaded }) {
                                                    item(
                                                        key = "set-order-loading-$setKey",
                                                        span = { GridItemSpan(maxLineSpan) }
                                                    ) {
                                                        Column(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .padding(vertical = 18.dp),
                                                            horizontalAlignment = Alignment.CenterHorizontally,
                                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                                        ) {
                                                            CircularProgressIndicator(modifier = Modifier.size(24.dp))
                                                            Text(
                                                                text = "Set-Reihenfolge wird geladen …".localized(),
                                                                fontSize = 12.sp,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                                            )
                                                        }
                                                    }
                                                } else {
                                                    items(setCards, key = { it.key }) { card ->
                                                        PriceOverviewCardItem(
                                                            card = card,
                                                            showPrices = selectedTab == 0,
                                                            onClick = {
                                                                onCardSelected(
                                                                    card.sourceEntry,
                                                                    filteredCards.map { it.sourceEntry }
                                                                )
                                                            }
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PriceOverviewSetHeader(
    setName: String,
    subtitle: String,
    priceText: String,
    logoUrl: String?,
    symbolUrl: String?,
    expanded: Boolean,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (logoUrl != null) {
                SubcomposeAsyncImage(
                    model = logoUrl,
                    contentDescription = "Logo von $setName".localized(),
                    modifier = Modifier.size(width = 72.dp, height = 44.dp),
                    contentScale = ContentScale.Fit,
                    loading = {
                        PriceOverviewSetImagePlaceholder(
                            modifier = Modifier.fillMaxSize(),
                            label = "…".localized()
                        )
                    },
                    error = {
                        PriceOverviewSetImagePlaceholder(
                            modifier = Modifier.fillMaxSize(),
                            label = "Kein Logo".localized()
                        )
                    }
                )
            } else {
                PriceOverviewSetImagePlaceholder(
                    modifier = Modifier.size(width = 72.dp, height = 44.dp),
                    label = "Kein Logo".localized()
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = setName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                Text(
                    text = priceText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2
                )
            }

            if (symbolUrl != null) {
                SubcomposeAsyncImage(
                    model = symbolUrl,
                    contentDescription = "Symbol von $setName".localized(),
                    modifier = Modifier.size(30.dp),
                    contentScale = ContentScale.Fit,
                    loading = {
                        PriceOverviewSetImagePlaceholder(
                            modifier = Modifier.fillMaxSize(),
                            label = "…".localized()
                        )
                    },
                    error = {
                        PriceOverviewSetImagePlaceholder(
                            modifier = Modifier.fillMaxSize(),
                            label = "—".localized()
                        )
                    }
                )
            }

            Icon(
                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = if (expanded) "Set einklappen".localized() else "Set ausklappen".localized(),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PriceOverviewSetImagePlaceholder(
    modifier: Modifier,
    label: String
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun comparePriceOverviewCardsBySetNumber(
    first: PriceOverviewCard,
    second: PriceOverviewCard
): Int {
    val firstEntry = first.sourceEntry
    val secondEntry = second.sourceEntry
    val firstNumber = firstEntry.cardNumber?.trim().orEmpty()
    val secondNumber = secondEntry.cardNumber?.trim().orEmpty()

    if (firstNumber.isBlank() || secondNumber.isBlank()) {
        val numberComparison = when {
            firstNumber.isBlank() && secondNumber.isBlank() ->
                firstEntry.cardName.compareTo(secondEntry.cardName, ignoreCase = true)
            firstNumber.isBlank() -> 1
            else -> -1
        }
        if (numberComparison != 0) return numberComparison
    } else {
        fun prefix(value: String): String {
            val firstDigit = value.indexOfFirst { it.isDigit() }
            return if (firstDigit < 0) value.trim() else value.substring(0, firstDigit).trim()
        }

        val prefixComparison = prefix(firstNumber).compareTo(prefix(secondNumber), ignoreCase = true)
        if (prefixComparison != 0) return prefixComparison

        val firstDigits = Regex("""\d+""")
            .findAll(firstNumber)
            .map { it.value.toLongOrNull() ?: Long.MAX_VALUE }
            .toList()
        val secondDigits = Regex("""\d+""")
            .findAll(secondNumber)
            .map { it.value.toLongOrNull() ?: Long.MAX_VALUE }
            .toList()

        for (index in 0 until minOf(firstDigits.size, secondDigits.size)) {
            val comparison = firstDigits[index].compareTo(secondDigits[index])
            if (comparison != 0) return comparison
        }
        if (firstDigits.size != secondDigits.size) {
            return firstDigits.size.compareTo(secondDigits.size)
        }

        val rawComparison = firstNumber.compareTo(secondNumber, ignoreCase = true)
        if (rawComparison != 0) return rawComparison
    }

    val nameComparison = firstEntry.cardName.compareTo(secondEntry.cardName, ignoreCase = true)
    if (nameComparison != 0) return nameComparison
    return firstEntry.variantId.compareTo(secondEntry.variantId, ignoreCase = true)
}

private fun comparePriceOverviewCardsBySetOrder(
    first: PriceOverviewCard,
    second: PriceOverviewCard
): Int {
    if (first.isSetCardOrderLoaded && second.isSetCardOrderLoaded) {
        val firstOrder = first.setCardOrder
        val secondOrder = second.setCardOrder

        when {
            firstOrder != null && secondOrder != null -> {
                val orderComparison = firstOrder.compareTo(secondOrder)
                if (orderComparison != 0) return orderComparison
            }
            firstOrder != null -> return -1
            secondOrder != null -> return 1
        }
    }

    return comparePriceOverviewCardsBySetNumber(first, second)
}

@Composable
private fun PriceOverviewCardItem(
    card: PriceOverviewCard,
    showPrices: Boolean,
    onClick: () -> Unit,
    rank: Int? = null
) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (!card.imageUrl.isNullOrBlank()) {
                SubcomposeAsyncImage(
                    model = card.imageUrl,
                    contentDescription = card.cardName,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(0.72f)
                        .clip(RoundedCornerShape(8.dp)),
                    loading = {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    },
                    error = {
                        PriceOverviewImagePlaceholder(Modifier.fillMaxSize())
                    }
                )
            } else {
                PriceOverviewImagePlaceholder(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(0.72f)
                )
            }

            if (rank != null) {
                Text(
                    text = "Platz $rank".localized(),
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Text(
                text = card.cardName,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                maxLines = 2
            )
            Text(
                text = buildString {
                    append(card.setName)
                    card.cardNumber?.takeIf { it.isNotBlank() }?.let { append(" · #$it") }
                },
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f),
                maxLines = 2
            )
            Text(
                text = "×${card.quantity} · ${card.variantName}".localized(),
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f),
                maxLines = 2
            )

            if (card.isExcludedFromValuation) {
                Text(
                    text = "Von Bewertung ausgeschlossen".localized(),
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.tertiary,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (showPrices) {
                HorizontalDivider()
                PriceOverviewMetricLine(
                    label = "Niedrigster Preis".localized(),
                    value = card.lowestPrice,
                    day = card.lowestPriceDay,
                    sourceCatalog = card.lowestSourceCatalog
                )
                PriceOverviewMetricLine(
                    label = "Höchster Preis".localized(),
                    value = card.highestPrice,
                    day = card.highestPriceDay,
                    sourceCatalog = card.highestSourceCatalog
                )
                PriceOverviewMetricLine(
                    label = if (card.hasManualPrice) "Manueller Preis".localized() else "Aktueller Preis".localized(),
                    value = card.currentPrice,
                    day = card.currentPriceDay,
                    sourceCatalog = card.currentSourceCatalog
                )
                if (card.currentPrice != null && !card.isExcludedFromValuation) {
                    Text(
                        text = "Bestandswert: ${formatEuro(card.currentPrice * card.quantity)}".localized(),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                } else if (card.currentPrice != null) {
                    Text(
                        text = "Wird nicht in die Bewertung eingerechnet".localized(),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }

                if (card.hasManualPrice) {
                    Text(
                        text = "Manueller Preis überschreibt den Original-Preis".localized(),
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                Text(
                    text = "Sprache: ${catalogLanguageName(card.originalCatalog)} · keine Preisdaten".localized(),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
            }
        }
    }
}

@Composable
private fun PriceOverviewImagePlaceholder(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .padding(4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "Kein Kartenbild".localized(),
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
        )
    }
}

@Composable
private fun PriceOverviewMetricLine(
    label: String,
    value: Double?,
    day: String?,
    sourceCatalog: String?
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                )
                Text(
                    text = formatOverviewDate(day),
                    fontSize = 9.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                )
            }
            Text(
                text = value?.let(::formatEuro) ?: "–",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
        Text(
            text = "Quelle: ${catalogLanguageName(sourceCatalog)}".localized(),
            modifier = Modifier.fillMaxWidth(),
            fontSize = 9.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.58f),
            textAlign = TextAlign.End,
            maxLines = 2
        )
    }
}

private fun appFormattingLocale(): Locale =
    if (AppLanguageState.current == AppLanguage.GERMAN) Locale.GERMANY else Locale.US

private fun appDateFormatter(): DateTimeFormatter =
    if (AppLanguageState.current == AppLanguage.GERMAN) {
        DateTimeFormatter.ofPattern("dd.MM.yyyy", Locale.GERMANY)
    } else {
        DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)
    }

private fun formatOverviewDate(day: String?): String {
    if (day.isNullOrBlank()) return "Kein Datum".localized()
    return runCatching {
        LocalDate.parse(day).format(appDateFormatter())
    }.getOrDefault(day)
}

private fun catalogLanguageName(catalog: String?): String {
    val id = catalog?.substringBefore('/')?.trim()?.lowercase(Locale.ROOT)
        ?.takeIf { it.isNotBlank() }
        ?: return "Unbekannt"
    return when (id) {
        "german" -> "Deutsch"
        "english" -> "Englisch"
        "japanese" -> "Japanisch"
        "korean" -> "Koreanisch"
        "zh-hans" -> "Chinesisch (vereinfacht)"
        "zh-hant" -> "Chinesisch (traditionell)"
        "thai" -> "Thailändisch"
        "indonesian" -> "Indonesisch"
        "french" -> "Französisch"
        "italian" -> "Italienisch"
        "spanish" -> "Spanisch"
        "latin-american-spanish" -> "Spanisch (Lateinamerika)"
        "portuguese" -> "Portugiesisch"
        "dutch" -> "Niederländisch"
        "russian" -> "Russisch"
        "polish" -> "Polnisch"
        else -> id.replace('-', ' ').replaceFirstChar { it.uppercase(Locale.GERMANY) }
    }
}

private fun formatEuro(value: Double): String = AppCurrencyState.format(value)

@Composable
private fun HistoryRangeSelector(
    selectedRange: Int,
    onRangeSelected: (Int) -> Unit,
    showInfo: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        listOf(30, 90, 365).forEach { range ->
            FilterChip(
                selected = selectedRange == range,
                onClick = { onRangeSelected(range) },
                label = { Text(if (AppLanguageState.current == AppLanguage.ENGLISH) "${range}D" else "${range}T") }
            )
        }
        if (showInfo) {
            Spacer(modifier = Modifier.weight(1f))
            InfoIconButton(
                title = "Preisentwicklung".localized(),
                description = "Historische Werte können Teilwerte sein. Zwischen Messpunkten wird je Karte der letzte bekannte Preis fortgeschrieben. Karten ohne ältere Historie werden ab dem ersten verfügbaren Preis berücksichtigt.".localized()
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PriceHistoryDetailDialog(
    points: List<PriceHistoryPoint>,
    selectedRange: Int,
    rangeStart: LocalDate,
    rangeEnd: LocalDate,
    onRangeSelected: (Int) -> Unit,
    isRefreshingPrices: Boolean,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit
) {
    val firstPoint = points.firstOrNull()
    val latestPoint = points.lastOrNull()
    val change = if (firstPoint != null && latestPoint != null) {
        latestPoint.value - firstPoint.value
    } else {
        null
    }
    val changePercent = if (firstPoint != null && latestPoint != null && firstPoint.value != 0.0) {
        (latestPoint.value - firstPoint.value) / firstPoint.value * 100.0
    } else {
        null
    }
    val highestPoint = points.maxByOrNull { it.value }
    val lowestPoint = points.minByOrNull { it.value }
    val dateFormatter = appDateFormatter()
    val actualFirstDate = firstPoint?.day?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            PullToRefreshBox(
                isRefreshing = isRefreshingPrices,
                onRefresh = onRefresh,
                modifier = Modifier.fillMaxSize()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedIconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Schließen".localized()
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Preisentwicklung".localized(),
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Sammlungswert im Zeitverlauf".localized(),
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                            )
                        }
                    }

                    HistoryRangeSelector(
                        selectedRange = selectedRange,
                        onRangeSelected = onRangeSelected
                    )

                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "${rangeStart.format(dateFormatter)} – ${rangeEnd.format(dateFormatter)}",
                                fontWeight = FontWeight.SemiBold
                            )
                            PriceHistoryChart(
                                points = points,
                                rangeStart = rangeStart,
                                rangeEnd = rangeEnd,
                                modifier = Modifier.fillMaxWidth().height(350.dp)
                            )
                            if (actualFirstDate != null && actualFirstDate.isAfter(rangeStart)) {
                                Text(
                                    text = "Vor dem ${actualFirstDate.format(dateFormatter)} fehlen vollständige Verlaufsdaten.".localized(),
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.tertiary
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${points.size} Tageswerte im Diagramm".localized(),
                                    modifier = Modifier.weight(1f),
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                )
                            }
                        }
                    }

                    if (firstPoint != null && latestPoint != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            HistoryMetricTile(
                                modifier = Modifier.weight(1f),
                                title = "Startwert".localized(),
                                value = formatEuro(firstPoint.value)
                            )
                            HistoryMetricTile(
                                modifier = Modifier.weight(1f),
                                title = "Letzter Wert".localized(),
                                value = formatEuro(latestPoint.value)
                            )
                            val changeText = when {
                                change == null -> "–"
                                change > 0.0 -> "+${formatEuro(change)}"
                                else -> formatEuro(change)
                            }
                            HistoryMetricTile(
                                modifier = Modifier.weight(1f),
                                title = "Veränderung".localized(),
                                value = changeText,
                                supportingText = changePercent?.let {
                                    String.format(appFormattingLocale(), "%+.1f%%", it)
                                }
                            )
                        }

                        Text(
                            text = "Erster Messpunkt: ".localized() + "${runCatching { LocalDate.parse(firstPoint.day).format(dateFormatter) }.getOrDefault(firstPoint.day)} · " +
                                "Letzter Messpunkt: ${runCatching { LocalDate.parse(latestPoint.day).format(dateFormatter) }.getOrDefault(latestPoint.day)}",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                        )
                    }

                    if (highestPoint != null && lowestPoint != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            HistoryMetricTile(
                                modifier = Modifier.weight(1f),
                                title = "Höchstwert".localized(),
                                value = formatEuro(highestPoint.value),
                                supportingText = formatMetricDate(highestPoint.day, dateFormatter)
                            )
                            HistoryMetricTile(
                                modifier = Modifier.weight(1f),
                                title = "Tiefstwert".localized(),
                                value = formatEuro(lowestPoint.value),
                                supportingText = formatMetricDate(lowestPoint.day, dateFormatter)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryMetricTile(
    modifier: Modifier = Modifier,
    title: String,
    value: String,
    supportingText: String? = null
) {
    Surface(
        modifier = modifier.height(116.dp),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = title,
                fontSize = 9.sp,
                maxLines = 2,
                softWrap = true,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                fontSize = 11.sp,
                maxLines = 2,
                softWrap = true,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = supportingText.orEmpty(),
                fontSize = 9.sp,
                maxLines = 2,
                softWrap = true,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                    alpha = if (supportingText == null) 0f else 1f
                )
            )
        }
    }
}

private fun formatMetricDate(day: String, formatter: DateTimeFormatter): String =
    runCatching { LocalDate.parse(day).format(formatter) }.getOrDefault(day)

@Composable
private fun PriceHistoryChart(
    points: List<PriceHistoryPoint>,
    rangeStart: LocalDate,
    rangeEnd: LocalDate,
    modifier: Modifier = Modifier
) {
    val lineColor = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
    val labelColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)

    Canvas(modifier = modifier.semantics {
        contentDescription = if (AppCurrencyState.current == AppCurrency.USD) {
            "Preisentwicklung der Sammlung mit Preisachse in US-Dollar und Datumsachse".localized()
        } else {
            "Preisentwicklung der Sammlung mit Preisachse in Euro und Datumsachse".localized()
        }
    }) {
        if (points.isEmpty()) return@Canvas

        val sortedPoints = points.mapNotNull { point ->
            runCatching { LocalDate.parse(point.day) }
                .getOrNull()
                ?.takeIf { date -> !date.isBefore(rangeStart) && !date.isAfter(rangeEnd) }
                ?.let { date -> date to point.value.coerceAtLeast(0.0) }
        }.sortedBy { it.first }
        if (sortedPoints.isEmpty()) return@Canvas

        val maxValue = sortedPoints.maxOf { it.second }
        val yStep = calculatePriceAxisStep(maxValue)
        val yAxisMax = (ceil(maxValue / yStep) * yStep).coerceAtLeast(yStep)
        val yTickCount = (yAxisMax / yStep).toInt().coerceAtLeast(1)

        // Wichtig: Der X-Bereich entspricht immer exakt dem gewählten Zeitraum.
        // Er wird nicht auf den ersten/letzten Messpunkt zusammengeschoben.
        val firstDate = rangeStart
        val lastDate = rangeEnd
        val daySpan = ChronoUnit.DAYS.between(firstDate, lastDate).coerceAtLeast(0L)
        val xStepDays = calculateDayAxisStep(daySpan)
        val xTickDates = buildList {
            add(firstDate)
            if (daySpan > 0L) {
                var offset = xStepDays
                while (offset < daySpan) {
                    add(firstDate.plusDays(offset))
                    offset += xStepDays
                }
                if (lastDate != last()) add(lastDate)
            }
        }

        // Platz links für Preisbeschriftungen und unten für Datumsbeschriftungen.
        val left = 62.dp.toPx()
        val right = size.width - 8.dp.toPx()
        val top = 14.dp.toPx()
        val bottom = size.height - 31.dp.toPx()
        val plotWidth = (right - left).coerceAtLeast(1f)
        val plotHeight = (bottom - top).coerceAtLeast(1f)

        val labelTextSize = 10.sp.toPx()
        val labelPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = labelColor.toArgb()
            textSize = labelTextSize
            typeface = android.graphics.Typeface.create(
                android.graphics.Typeface.DEFAULT,
                android.graphics.Typeface.NORMAL
            )
        }
        val fontMetrics = labelPaint.fontMetrics
        val verticalTextOffset = -(fontMetrics.ascent + fontMetrics.descent) / 2f

        // Y-Achse: 0 € bis zum nächsten sinnvollen Schritt oberhalb des Höchstwertes.
        for (tickIndex in 0..yTickCount) {
            val tickValue = tickIndex * yStep
            val fraction = (tickValue / yAxisMax).toFloat().coerceIn(0f, 1f)
            val y = bottom - fraction * plotHeight
            drawLine(
                color = gridColor,
                start = Offset(left, y),
                end = Offset(right, y),
                strokeWidth = 1.dp.toPx()
            )
            labelPaint.textAlign = android.graphics.Paint.Align.RIGHT
            drawContext.canvas.nativeCanvas.drawText(
                formatPriceAxisLabel(tickValue, yStep),
                left - 7.dp.toPx(),
                y + verticalTextOffset,
                labelPaint
            )
        }

        // X-Achse: Zeitabstände werden anhand der tatsächlichen Kalendertage positioniert.
        val datePattern = if (AppLanguageState.current == AppLanguage.GERMAN) {
            if (daySpan > 180L) "dd.MM.yy" else "dd.MM."
        } else {
            if (daySpan > 180L) "MMM yy" else "MMM d"
        }
        val dateFormatter = DateTimeFormatter.ofPattern(datePattern, appFormattingLocale())
        labelPaint.textAlign = android.graphics.Paint.Align.CENTER
        val xLabelY = size.height - 4.dp.toPx()
        xTickDates.forEachIndexed { index, date ->
            val xFraction = if (daySpan == 0L) {
                0.5f
            } else {
                (ChronoUnit.DAYS.between(firstDate, date).toFloat() / daySpan).coerceIn(0f, 1f)
            }
            val x = left + xFraction * plotWidth
            labelPaint.textAlign = when {
                xTickDates.size == 1 -> android.graphics.Paint.Align.CENTER
                index == 0 -> android.graphics.Paint.Align.LEFT
                index == xTickDates.lastIndex -> android.graphics.Paint.Align.RIGHT
                else -> android.graphics.Paint.Align.CENTER
            }
            drawContext.canvas.nativeCanvas.drawText(
                date.format(dateFormatter),
                x,
                xLabelY,
                labelPaint
            )
        }

        val coordinates = sortedPoints.map { (date, value) ->
            val xFraction = if (daySpan == 0L) {
                0.5f
            } else {
                (ChronoUnit.DAYS.between(firstDate, date).toFloat() / daySpan).coerceIn(0f, 1f)
            }
            val yFraction = (value / yAxisMax).toFloat().coerceIn(0f, 1f)
            Offset(
                x = left + xFraction * plotWidth,
                y = bottom - yFraction * plotHeight
            )
        }

        coordinates.zipWithNext().forEach { (start, end) ->
            drawLine(lineColor, start, end, strokeWidth = 2.5.dp.toPx())
        }
        coordinates.forEach { point ->
            drawCircle(lineColor, radius = 2.8.dp.toPx(), center = point)
        }
    }
}

/**
 * Wählt einen gut lesbaren Euro-Abstand für ungefähr fünf Intervalle.
 * Unter 100 € wird ein Mindestabstand von 10 € verwendet, sobald der
 * Höchstwert mindestens 20 € beträgt, damit die Achse nicht zu kleinteilig wird.
 */
private fun calculatePriceAxisStep(maxValue: Double): Double {
    val safeMaximum = maxValue.coerceAtLeast(1.0)
    val rawStep = safeMaximum / 5.0
    val magnitude = 10.0.pow(floor(log10(rawStep)))
    val normalized = rawStep / magnitude
    val niceFactor = when {
        normalized <= 1.0 -> 1.0
        normalized <= 2.0 -> 2.0
        normalized <= 2.5 -> 2.5
        normalized <= 5.0 -> 5.0
        else -> 10.0
    }
    val calculatedStep = niceFactor * magnitude
    return if (maxValue >= 20.0 && maxValue < 100.0) {
        calculatedStep.coerceAtLeast(10.0)
    } else {
        calculatedStep
    }
}

/** Wählt für die Datumsachse einen gut lesbaren Abstand von 1/2/5/10 × 10ⁿ Tagen. */
private fun calculateDayAxisStep(daySpan: Long): Long {
    if (daySpan <= 0L) return 1L
    val rawStep = daySpan.toDouble() / 5.0
    val magnitude = 10.0.pow(floor(log10(rawStep.coerceAtLeast(1.0))))
    val normalized = rawStep / magnitude
    val niceFactor = when {
        normalized <= 1.0 -> 1.0
        normalized <= 2.0 -> 2.0
        normalized <= 5.0 -> 5.0
        else -> 10.0
    }
    return (niceFactor * magnitude).toLong().coerceAtLeast(1L)
}

private fun formatPriceAxisLabel(value: Double, step: Double): String {
    val decimals = when {
        step >= 1.0 -> 0
        step >= 0.1 -> 1
        else -> 2
    }
    return AppCurrencyState.formatAxis(value, decimals)
}

/**
 * Animierte Darstellung eines Zahlenwertes.
 *
 * Bei einer Änderung gleitet der alte Wert nach oben aus.
 * Der neue Wert erscheint leicht von unten.
 */
@Composable
private fun AnimatedCountText(
    value: String,
    style: androidx.compose.ui.text.TextStyle
) {
    AnimatedContent(
        targetState = value,
        transitionSpec = {
            (
                    fadeIn(
                        animationSpec = tween(durationMillis = 220)
                    ) +
                            slideInVertically(
                                animationSpec = tween(durationMillis = 220)
                            ) { height ->
                                height / 4
                            }
                    ) togetherWith (
                    fadeOut(
                        animationSpec = tween(durationMillis = 160)
                    ) +
                            slideOutVertically(
                                animationSpec = tween(durationMillis = 160)
                            ) { height ->
                                -height / 4
                            }
                    )
        },
        label = "CollectionCountAnimation".localized()
    ) { animatedValue ->
        Text(
            text = animatedValue,
            color = Color.White,
            style = style
        )
    }
}

// --------------------------------------------------
// Settings
// --------------------------------------------------

@Composable
fun SettingsMenuScreen(
    onBackClick: () -> Unit,
    onBackupClick: () -> Unit,
    onAppearanceClick: () -> Unit,
    onLanguageClick: () -> Unit,
    onCurrencyClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp)
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedIconButton(onClick = onBackClick) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Zurück".localized()
                    )
                }
                Text(
                    text = "Einstellungen".localized(),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column {
                    SettingsMenuItem(
                        title = "Backup & Wiederherstellung".localized(),
                        description = "Sammlung und Preise sichern und wiederherstellen".localized(),
                        onClick = onBackupClick
                    )

                    HorizontalDivider()

                    SettingsMenuItem(
                        title = "Darstellung".localized(),
                        description = "Helles oder dunkles Design festlegen".localized(),
                        onClick = onAppearanceClick
                    )

                    HorizontalDivider()

                    SettingsMenuItem(
                        title = "Sprache".localized(),
                        description = "App-Sprache Deutsch oder Englisch festlegen".localized(),
                        onClick = onLanguageClick
                    )

                    HorizontalDivider()

                    SettingsMenuItem(
                        title = "Währung".localized(),
                        description = "Anzeigewährung für Kartenpreise auswählen".localized(),
                        onClick = onCurrencyClick
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp, bottom = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = "Pkmn Scanner".localized(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Version ${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
            )
        }
    }
}

@Composable
private fun AppearanceSettingsScreen(
    themeMode: AppThemeMode,
    onThemeModeChange: (AppThemeMode) -> Unit,
    onBackClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedIconButton(onClick = onBackClick) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Zurück".localized()
                )
            }
            Text(
                text = "Darstellung".localized(),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(vertical = 8.dp)) {
                Text(
                    text = "Farbschema".localized(),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "Legt fest, ob Pkmn Scanner hell oder dunkel dargestellt wird.".localized(),
                    modifier = Modifier.padding(horizontal = 16.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(8.dp))

                ThemeModeOption(
                    title = "Systemeinstellung".localized(),
                    description = "Passt sich dem Design deines Geräts an.".localized(),
                    selected = themeMode == AppThemeMode.SYSTEM,
                    onClick = { onThemeModeChange(AppThemeMode.SYSTEM) }
                )
                ThemeModeOption(
                    title = "Hell".localized(),
                    description = "Verwendet immer das helle Design.".localized(),
                    selected = themeMode == AppThemeMode.LIGHT,
                    onClick = { onThemeModeChange(AppThemeMode.LIGHT) }
                )
                ThemeModeOption(
                    title = "Dunkel".localized(),
                    description = "Verwendet immer das dunkle Design.".localized(),
                    selected = themeMode == AppThemeMode.DARK,
                    onClick = { onThemeModeChange(AppThemeMode.DARK) }
                )
            }
        }
    }
}

@Composable
private fun LanguageSettingsScreen(
    appLanguage: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit,
    onBackClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedIconButton(onClick = onBackClick) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Zurück".localized()
                )
            }
            Text(
                text = "Sprache".localized(),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(vertical = 8.dp)) {
                Text(
                    text = "App-Sprache".localized(),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "Die ausgewählte Sprache wird sofort für die gesamte App übernommen.".localized(),
                    modifier = Modifier.padding(horizontal = 16.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                AppLanguage.values().forEach { language ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onLanguageChange(language) }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = language.displayName,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (appLanguage == language) FontWeight.SemiBold else FontWeight.Normal
                        )
                        RadioButton(
                            selected = appLanguage == language,
                            onClick = { onLanguageChange(language) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ThemeModeOption(
    title: String,
    description: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        RadioButton(
            selected = selected,
            onClick = onClick
        )
    }
}

@Composable
private fun CurrencySettingsScreen(
    appCurrency: AppCurrency,
    onCurrencyChange: (AppCurrency) -> Unit,
    exchangeRate: Double?,
    rateDay: String?,
    onBackClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedIconButton(onClick = onBackClick) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Zurück".localized()
                )
            }
            Text(
                text = "Währung".localized(),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(vertical = 8.dp)) {
                Text(
                    text = "Anzeigewährung".localized(),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "Alle Kartenpreise und Sammlungswerte werden in der ausgewählten Währung angezeigt.".localized(),
                    modifier = Modifier.padding(horizontal = 16.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                AppCurrency.values().forEach { currency ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = currency != AppCurrency.USD || (exchangeRate != null && exchangeRate > 0.0)) {
                                onCurrencyChange(currency)
                            }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = when (currency) {
                                AppCurrency.EUR -> "Euro (€)"
                                AppCurrency.USD -> if (AppLanguageState.current == AppLanguage.GERMAN) "US-Dollar ($)" else "US Dollar ($)"
                            },
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyLarge
                        )
                        RadioButton(
                            selected = appCurrency == currency,
                            enabled = currency != AppCurrency.USD || (exchangeRate != null && exchangeRate > 0.0),
                            onClick = { onCurrencyChange(currency) }
                        )
                    }
                }
            }
        }

        if (exchangeRate == null || exchangeRate <= 0.0) {
            Text(
                text = "US-Dollar sind verfügbar, sobald ein aktueller oder gespeicherter Wechselkurs geladen wurde.".localized(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (appCurrency == AppCurrency.USD) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Wechselkurs".localized(),
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = if (rateDay != null && exchangeRate != null && exchangeRate > 0.0) {
                            "1 € = ${String.format(if (AppLanguageState.current == AppLanguage.GERMAN) Locale.GERMANY else Locale.US, "%.4f", exchangeRate)} $ · $rateDay"
                        } else {
                            "Kein Wechselkurs verfügbar. Bitte verbinde dich mit dem Internet, um US-Dollar zu aktivieren.".localized()
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "Die Wechselkurse werden täglich über CardCorpus bezogen (Quelle: Europäische Zentralbank).".localized(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsMenuItem(
    title: String,
    description: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                enabled = enabled,
                onClick = onClick
            )
            .padding(
                horizontal = 16.dp,
                vertical = 18.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                }
            )

            if (description.isNotBlank()) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(
                        alpha = if (enabled) 0.7f else 0.4f
                    )
                )
            }
        }

        Text(
            text = if (enabled) "›" else "Demnächst".localized(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(
                alpha = if (enabled) 0.7f else 0.4f
            )
        )
    }
}

// --------------------------------------------------
// Placeholder
// --------------------------------------------------

@Composable
fun PlaceholderScreen(title: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Pokeball(
                modifier = Modifier.size(64.dp)
            )

            Text(
                text = title,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold
            )

            Text(
                text = "Diese Funktion wird noch entwickelt.".localized(),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
            )
        }
    }
}

// --------------------------------------------------
// Pokeball
// --------------------------------------------------

@Composable
fun Pokeball(
    modifier: Modifier = Modifier,
    monochrome: Boolean = false,
    inverted: Boolean = false
) {
    val outlineColor = MaterialTheme.colorScheme.onSurface
    val surfaceColor = MaterialTheme.colorScheme.surface

    val upperColor = when {
        inverted -> surfaceColor
        monochrome -> outlineColor
        else -> PokemonRed
    }

    val lowerColor = when {
        inverted -> outlineColor
        else -> surfaceColor
    }

    Canvas(modifier = modifier) {
        val radius = size.minDimension / 2f
        val center = Offset(
            size.width / 2f,
            size.height / 2f
        )
        val strokeWidth = radius * 0.12f

        drawCircle(
            color = lowerColor,
            radius = radius,
            center = center
        )

        drawContext.canvas.save()

        drawContext.canvas.clipRect(
            0f,
            0f,
            size.width,
            center.y
        )

        drawCircle(
            color = upperColor,
            radius = radius,
            center = center
        )

        drawContext.canvas.restore()

        drawCircle(
            color = outlineColor,
            radius = radius - strokeWidth / 2,
            center = center,
            style = Stroke(width = strokeWidth)
        )

        drawLine(
            color = outlineColor,
            start = Offset(center.x - radius, center.y),
            end = Offset(center.x + radius, center.y),
            strokeWidth = strokeWidth
        )

        drawCircle(
            color = outlineColor,
            radius = radius * 0.27f,
            center = center
        )

        drawCircle(
            color = lowerColor,
            radius = radius * 0.17f,
            center = center
        )
    }
}

// --------------------------------------------------
// Book icon
// --------------------------------------------------

@Composable
fun BookIcon() {
    val iconColor = MaterialTheme.colorScheme.onSurface

    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val stroke = 2.dp.toPx()

        drawLine(
            iconColor,
            Offset(w * 0.5f, h * 0.2f),
            Offset(w * 0.5f, h * 0.85f),
            stroke
        )

        drawLine(
            iconColor,
            Offset(w * 0.5f, h * 0.3f),
            Offset(w * 0.15f, h * 0.2f),
            stroke
        )

        drawLine(
            iconColor,
            Offset(w * 0.15f, h * 0.2f),
            Offset(w * 0.15f, h * 0.8f),
            stroke
        )

        drawLine(
            iconColor,
            Offset(w * 0.15f, h * 0.8f),
            Offset(w * 0.5f, h * 0.85f),
            stroke
        )

        drawLine(
            iconColor,
            Offset(w * 0.5f, h * 0.3f),
            Offset(w * 0.85f, h * 0.2f),
            stroke
        )

        drawLine(
            iconColor,
            Offset(w * 0.85f, h * 0.2f),
            Offset(w * 0.85f, h * 0.8f),
            stroke
        )

        drawLine(
            iconColor,
            Offset(w * 0.85f, h * 0.8f),
            Offset(w * 0.5f, h * 0.85f),
            stroke
        )
    }
}

// --------------------------------------------------
// Sets icon
// --------------------------------------------------

@Composable
fun SetsIcon() {
    val iconColor = MaterialTheme.colorScheme.onSurface

    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val stroke = 2.dp.toPx()

        drawRoundRect(
            color = iconColor,
            topLeft = Offset(w * 0.2f, h * 0.15f),
            size = androidx.compose.ui.geometry.Size(
                w * 0.65f,
                h * 0.7f
            ),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(
                3.dp.toPx()
            ),
            style = Stroke(width = stroke)
        )

        drawLine(
            iconColor,
            Offset(w * 0.35f, h * 0.35f),
            Offset(w * 0.7f, h * 0.35f),
            stroke
        )

        drawLine(
            iconColor,
            Offset(w * 0.35f, h * 0.5f),
            Offset(w * 0.7f, h * 0.5f),
            stroke
        )

        drawLine(
            iconColor,
            Offset(w * 0.35f, h * 0.65f),
            Offset(w * 0.6f, h * 0.65f),
            stroke
        )
    }
}

// --------------------------------------------------
// Camera icon
// --------------------------------------------------

@Composable
fun CameraIcon() {
    val iconColor = MaterialTheme.colorScheme.onSurface

    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val stroke = 2.dp.toPx()

        drawRoundRect(
            color = iconColor,
            topLeft = Offset(w * 0.1f, h * 0.3f),
            size = androidx.compose.ui.geometry.Size(
                w * 0.8f,
                h * 0.55f
            ),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(
                4.dp.toPx()
            ),
            style = Stroke(width = stroke)
        )

        drawRoundRect(
            color = iconColor,
            topLeft = Offset(w * 0.3f, h * 0.17f),
            size = androidx.compose.ui.geometry.Size(
                w * 0.35f,
                h * 0.15f
            ),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(
                2.dp.toPx()
            )
        )

        drawCircle(
            color = iconColor,
            radius = w * 0.15f,
            center = Offset(w * 0.5f, h * 0.57f),
            style = Stroke(width = stroke)
        )
    }
}

// --------------------------------------------------
// Settings icon
// --------------------------------------------------

@Composable
fun SettingsIcon() {
    Text(
        text = "⚙".localized(),
        fontSize = 32.sp,
        color = MaterialTheme.colorScheme.onSurface
    )
}

@Composable
fun ProfilesIcon() {
    Icon(
        imageVector = Icons.Default.People,
        contentDescription = "Profile".localized(),
        tint = MaterialTheme.colorScheme.onSurface
    )
}
