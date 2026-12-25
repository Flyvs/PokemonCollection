package de.example.pokemoncollection.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.room.RoomDatabase.Callback
import androidx.sqlite.db.SupportSQLiteDatabase
import de.example.pokemoncollection.data.price.CardPriceDao
import de.example.pokemoncollection.data.price.CardPriceEntity
import de.example.pokemoncollection.data.price.CardPriceHistoryEntity
import de.example.pokemoncollection.data.price.CardPriceSettingsEntity

@Database(
    entities = [
        CollectionEntryEntity::class,
        ProfileEntity::class,
        CardPriceEntity::class,
        CardPriceHistoryEntity::class,
        CardPriceSettingsEntity::class,
        WishlistEntity::class,
        WishlistEntryEntity::class
    ],
    version = 8,
    exportSchema = false
)
abstract class CollectionDatabase : RoomDatabase() {

    abstract fun collectionDao(): CollectionDao
    abstract fun profileDao(): ProfileDao
    abstract fun cardPriceDao(): CardPriceDao
    abstract fun wishlistDao(): WishlistDao

    companion object {
        @Volatile
        private var INSTANCE: CollectionDatabase? = null

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS card_prices (
                        setId TEXT NOT NULL,
                        cardId TEXT NOT NULL,
                        variantId TEXT NOT NULL,
                        price REAL NOT NULL,
                        trend REAL,
                        priceDay TEXT NOT NULL,
                        updatedAt INTEGER NOT NULL,
                        PRIMARY KEY(setId, cardId, variantId)
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_card_prices_priceDay ON card_prices(priceDay)")
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS card_price_history (
                        setId TEXT NOT NULL,
                        cardId TEXT NOT NULL,
                        variantId TEXT NOT NULL,
                        day TEXT NOT NULL,
                        price REAL NOT NULL,
                        PRIMARY KEY(setId, cardId, variantId, day)
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_card_price_history_day ON card_price_history(day)")
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE card_prices ADD COLUMN sourceCatalog TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE card_price_history ADD COLUMN sourceCatalog TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS card_price_settings (
                        catalog TEXT NOT NULL,
                        setId TEXT NOT NULL,
                        cardId TEXT NOT NULL,
                        variantId TEXT NOT NULL,
                        manualPrice REAL,
                        excludedFromValuation INTEGER NOT NULL DEFAULT 0,
                        apiPriceMissingObserved INTEGER NOT NULL DEFAULT 0,
                        firstApiPriceNoticePending INTEGER NOT NULL DEFAULT 0,
                        firstApiPriceNoticeShown INTEGER NOT NULL DEFAULT 0,
                        manualPriceUpdatedAt INTEGER,
                        PRIMARY KEY(catalog, setId, cardId, variantId)
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Pending notices from version 6 were created even without a manual price.
                // Clear them so only newly detected first API prices can create valid notices.
                db.execSQL("UPDATE card_price_settings SET firstApiPriceNoticePending = 0")
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS wishlists (
                        wishlistId TEXT NOT NULL PRIMARY KEY,
                        name TEXT NOT NULL,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                """.trimIndent())
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS wishlist_entries (
                        wishlistId TEXT NOT NULL,
                        cardId TEXT NOT NULL,
                        variantId TEXT NOT NULL,
                        setId TEXT NOT NULL,
                        catalog TEXT NOT NULL,
                        language TEXT NOT NULL,
                        cardName TEXT NOT NULL,
                        englishName TEXT,
                        setName TEXT NOT NULL,
                        cardNumber TEXT,
                        rarity TEXT,
                        variantName TEXT NOT NULL,
                        finish TEXT,
                        edition TEXT,
                        stamp TEXT,
                        imageId TEXT,
                        quantity INTEGER NOT NULL,
                        addedAt INTEGER NOT NULL,
                        PRIMARY KEY(wishlistId, catalog, setId, cardId, variantId)
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_wishlist_entries_wishlistId ON wishlist_entries(wishlistId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_wishlist_entries_wishlistId_setId ON wishlist_entries(wishlistId, setId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_wishlist_entries_wishlistId_catalog_setId ON wishlist_entries(wishlistId, catalog, setId)")
            }
        }

        private val DATABASE_CALLBACK = object : Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                super.onCreate(db)
                val now = System.currentTimeMillis()
                db.execSQL(
                    """
                    INSERT INTO profiles (profileId, name, createdAt, updatedAt)
                    VALUES (?, ?, ?, ?)
                    """.trimIndent(),
                    arrayOf<Any?>(
                        ProfileEntity.DEFAULT_PROFILE_ID,
                        ProfileEntity.DEFAULT_PROFILE_NAME,
                        now,
                        now
                    )
                )
            }
        }

        fun getInstance(context: Context): CollectionDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    CollectionDatabase::class.java,
                    "pokemon_collection.db"
                )
                    // Die Migration 3 -> 4 erhält bestehende Sammlungsprofile und Einträge.
                    .addMigrations(MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8)
                    .fallbackToDestructiveMigration()
                    .addCallback(DATABASE_CALLBACK)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
