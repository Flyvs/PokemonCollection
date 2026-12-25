package de.example.pokemoncollection.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "profiles")
data class ProfileEntity(
    @PrimaryKey
    val profileId: String,
    val name: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    companion object {
        const val DEFAULT_PROFILE_ID = "default-profile"
        const val DEFAULT_PROFILE_NAME = "Meine Sammlung"
    }
}
