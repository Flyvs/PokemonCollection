package de.example.pokemoncollection.data.remote

import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

object CardCorpusClient {

    private const val BASE_URL =
        "https://pokemon.cardcorpus.com/"

    val api: CardCorpusApi by lazy {
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .addConverterFactory(
                GsonConverterFactory.create()
            )
            .build()
            .create(CardCorpusApi::class.java)
    }
}
