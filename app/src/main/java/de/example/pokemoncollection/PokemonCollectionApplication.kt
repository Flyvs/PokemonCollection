package de.example.pokemoncollection

import android.app.Application
import android.content.Context
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.request.crossfade
import com.github.awxkee.avifcoil.decoder.HeifDecoder
import de.example.pokemoncollection.data.local.CollectionDatabase
import de.example.pokemoncollection.data.backup.AutoBackupManager
import de.example.pokemoncollection.data.backup.AutoBackupPreferences
import de.example.pokemoncollection.data.local.CollectionRepository
import de.example.pokemoncollection.data.local.WishlistRepository
import de.example.pokemoncollection.data.profile.ProfileRepository
import de.example.pokemoncollection.data.price.CardCorpusPriceRepository
import de.example.pokemoncollection.work.CardPriceSyncWorker
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class PokemonCollectionApplication :
    Application(),
    SingletonImageLoader.Factory {

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val autoBackupPreferences: AutoBackupPreferences by lazy {
        AutoBackupPreferences(this)
    }

    private val autoBackupManager: AutoBackupManager by lazy {
        AutoBackupManager(
            context = this,
            collectionRepository = collectionRepository,
            database = database,
            cardPriceDao = database.cardPriceDao(),
            preferences = autoBackupPreferences,
            applicationScope = applicationScope
        )
    }

    val database: CollectionDatabase by lazy {
        CollectionDatabase.getInstance(this)
    }

    val profileRepository: ProfileRepository by lazy {
        ProfileRepository(this, database)
    }

    val collectionRepository: CollectionRepository by lazy {
        CollectionRepository(database.collectionDao(), profileRepository)
    }

    val wishlistRepository: WishlistRepository by lazy {
        WishlistRepository(database)
    }

    val priceRepository: CardCorpusPriceRepository by lazy {
        CardCorpusPriceRepository(
            collectionDao = database.collectionDao(),
            profileDao = database.profileDao(),
            priceDao = database.cardPriceDao()
        )
    }

    override fun onCreate() {
        super.onCreate()
        applicationScope.launch {
            profileRepository.initialize()
            autoBackupManager.start()
            schedulePriceSync()
        }
    }

    private fun schedulePriceSync() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val initialRequest = OneTimeWorkRequestBuilder<CardPriceSyncWorker>()
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(this).enqueueUniqueWork(
            "card-price-initial-sync",
            ExistingWorkPolicy.KEEP,
            initialRequest
        )

        val dailyRequest = PeriodicWorkRequestBuilder<CardPriceSyncWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(24, TimeUnit.HOURS)
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "card-price-daily-sync",
            ExistingPeriodicWorkPolicy.KEEP,
            dailyRequest
        )
    }

    override fun newImageLoader(context: Context): ImageLoader {
        return ImageLoader.Builder(context)
            .components {
                add(HeifDecoder.Factory())
            }
            .crossfade(true)
            .build()
    }
}
