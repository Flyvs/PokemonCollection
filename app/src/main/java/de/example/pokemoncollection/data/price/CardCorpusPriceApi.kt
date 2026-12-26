package de.example.pokemoncollection.data.price

import com.google.gson.JsonObject
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

/** CardCorpus-Preise liegen auf einem eigenen Host, getrennt vom Kartenkatalog. */
interface CardCorpusPriceApi {
    /** Bis zu 64 Sets in einem Abruf; Sets ohne Marktplatzpreise bleiben leer. */
    @GET("sets.json")
    suspend fun getPricesForSets(
        @Query("sets", encoded = true) setIds: String
    ): JsonObject

    /** Latest daily exchange rates, published against EUR. */
    @GET("rates.json")
    suspend fun getExchangeRates(): JsonObject

    @GET("history/{setId}/{cardId}.json")
    suspend fun getCardHistory(
        @Path(value = "setId", encoded = true) setId: String,
        @Path(value = "cardId", encoded = true) cardId: String
    ): JsonObject
}
