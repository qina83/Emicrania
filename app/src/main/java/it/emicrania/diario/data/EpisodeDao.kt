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

    @Query("SELECT * FROM episodes WHERE revision > syncedRevision ORDER BY occurredAt ASC LIMIT :limit")
    fun pending(limit: Int): List<Episode>

    @Query("SELECT COUNT(*) FROM episodes WHERE revision > syncedRevision")
    fun pendingCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun save(episode: Episode)

    @Query("DELETE FROM episodes WHERE id = :id")
    fun deleteById(id: String): Int

    @Query("""
        UPDATE episodes SET syncedRevision = :revision
        WHERE id = :id AND revision >= :revision AND syncedRevision < :revision
    """)
    fun markSynced(id: String, revision: Int)
}
