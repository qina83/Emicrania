package it.emicrania.diario.data

import androidx.room.Entity
import androidx.room.ColumnInfo
import androidx.room.PrimaryKey

@Entity(tableName = "episodes")
data class Episode(
    @PrimaryKey val id: String,
    val occurredAt: String,
    val aura: Boolean,
    val medicationId: String,
    val medicationName: String,
    val effect: String,
    val revision: Int,
    val syncedRevision: Int,
    val intensity: Int? = null,
    @ColumnInfo(defaultValue = "''") val associatedSymptoms: String = ""
)
