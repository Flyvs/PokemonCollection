package de.example.pokemoncollection.data.price

import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

object CardCorpusPriceClient {
    val api: CardCorpusPriceApi by lazy {
        Retrofit.Builder()
            .baseUrl("https://prices.cardcorpus.com/")
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(CardCorpusPriceApi::class.java)
    }
}
