package de.example.pokemoncollection.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import de.example.pokemoncollection.PokemonCollectionApplication

class CardPriceSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        return try {
            (applicationContext as PokemonCollectionApplication)
                .priceRepository
                .refreshAll()
            Result.success()
        } catch (exception: kotlinx.coroutines.CancellationException) {
            throw exception
        } catch (_: Exception) {
            Result.retry()
        }
    }
}
