package de.example.pokemoncollection.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ProfileDao {

    @Query(
        """
        SELECT
            profiles.profileId AS profileId,
            profiles.name AS name,
            profiles.createdAt AS createdAt,
            profiles.updatedAt AS updatedAt,
            COALESCE(SUM(collection_entries.quantity), 0) AS totalCardCount,
            COUNT(collection_entries.cardId) AS uniqueCardCount
        FROM profiles
        LEFT JOIN collection_entries
            ON collection_entries.profileId = profiles.profileId
        GROUP BY profiles.profileId
        ORDER BY profiles.createdAt ASC
        """
    )
    fun observeProfileSummaries(): Flow<List<ProfileSummary>>

    @Query("SELECT * FROM profiles ORDER BY createdAt ASC")
    suspend fun getAllProfiles(): List<ProfileEntity>

    @Query("SELECT * FROM profiles WHERE profileId = :profileId LIMIT 1")
    suspend fun getProfile(profileId: String): ProfileEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertProfile(profile: ProfileEntity)

    @Query("DELETE FROM profiles")
    suspend fun deleteAllProfiles()

    @Query(
        """
        UPDATE profiles
        SET name = :name, updatedAt = :updatedAt
        WHERE profileId = :profileId
        """
    )
    suspend fun renameProfile(profileId: String, name: String, updatedAt: Long)

    @Query("DELETE FROM profiles WHERE profileId = :profileId")
    suspend fun deleteProfile(profileId: String)
}
