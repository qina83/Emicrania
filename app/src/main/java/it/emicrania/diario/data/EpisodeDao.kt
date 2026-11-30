package it.emicrania.diario.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface EpisodeDao {
    @Query("SELECT * FROM episodes ORDER BY occurredAt DESC")
    fun all(): List<Episode>

    @Query("SELECT * FROM episodes WHERE id = :id LIMIT 1")
    fun byId(id: String): Episode?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun save(episode: Episode)

    @Query("DELETE FROM episodes WHERE id = :id")
    fun deleteById(id: String): Int
}
