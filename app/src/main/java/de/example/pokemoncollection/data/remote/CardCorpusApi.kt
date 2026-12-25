package de.example.pokemoncollection.data.remote

import de.example.pokemoncollection.data.model.CardCorpusIndex
import de.example.pokemoncollection.data.model.CardCorpusCardIndexResponse
import de.example.pokemoncollection.data.model.CardCorpusPainting
import de.example.pokemoncollection.data.model.CardCorpusSetCatalog
import de.example.pokemoncollection.data.model.CardCorpusSetDetail
import de.example.pokemoncollection.data.model.CardCorpusSetTextResponse
import de.example.pokemoncollection.data.model.CardCorpusPokemonIndexResponse
import de.example.pokemoncollection.data.model.CardCorpusPokemonCardsResponse
import retrofit2.http.GET
import retrofit2.http.Path

interface CardCorpusApi {

    @GET("v1/cards/{catalog}.json")
    suspend fun getCards(
        @Path("catalog") catalog: String
    ): CardCorpusCardIndexResponse

    @GET("v1/pokemon.json")
    suspend fun getPokemonIndex(): CardCorpusPokemonIndexResponse

    @GET("v1/pokemon-cards/{catalog}/{dex}.json")
    suspend fun getPokemonCards(
        @Path("catalog") catalog: String,
        @Path("dex") dex: Int
    ): CardCorpusPokemonCardsResponse

    @GET("v1/index.json")
    suspend fun getIndex(): CardCorpusIndex

    @GET("v1/sets/{catalog}.json")
    suspend fun getSets(
        @Path("catalog") catalog: String
    ): CardCorpusSetCatalog

    @GET("v1/sets/{setId}.json")
    suspend fun getSet(
        @Path(value = "setId", encoded = true) setId: String
    ): CardCorpusSetDetail

    @GET("v1/text/{setId}.json")
    suspend fun getSetText(
        @Path(value = "setId", encoded = true) setId: String
    ): CardCorpusSetTextResponse

    @GET("v1/paintings/{paintingId}.json")
    suspend fun getPainting(
        @Path("paintingId") paintingId: String
    ): CardCorpusPainting
}
