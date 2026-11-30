package it.emicrania.diario

import android.content.Context
import android.content.ContextWrapper
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.util.Base64
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import it.emicrania.diario.data.DiaryDatabase
import it.emicrania.diario.data.Episode
import it.emicrania.diario.data.PrivateStorage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.util.UUID

class PrivateStorageTest {
    private val base = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefix = "storage-test-${UUID.randomUUID()}-"
    private val directory = File(base.cacheDir, prefix).apply { mkdirs() }
    private val context = object : ContextWrapper(base) {
        override fun getApplicationContext(): Context = this
        override fun getDatabasePath(name: String): File = File(directory, name)
        override fun deleteDatabase(name: String): Boolean = SQLiteDatabase.deleteDatabase(getDatabasePath(name))
        override fun getSharedPreferences(name: String, mode: Int) = base.getSharedPreferences(prefix + name, mode)
        override fun deleteSharedPreferences(name: String) = base.deleteSharedPreferences(prefix + name)
    }

    @After
    fun cleanUp() {
        context.deleteDatabase("migraine-diary.db")
        context.deleteDatabase("migraine-diary.db.encrypted")
        context.deleteSharedPreferences("private_storage")
        context.deleteSharedPreferences("sync_settings")
        directory.delete()
    }

    @Test
    fun encryptsExistingEpisodesAndMedicationsAndReopensWithoutDataLoss() {
        val episode = Episode("existing", "2026-11-30T12:00:00Z", true, "medicine", "Farmaco riservato", "yes", 3, "Sintomi riservati")
        Room.databaseBuilder(context, DiaryDatabase::class.java, "migraine-diary.db").build().withDatabase { db ->
            db.episodes().save(episode)
        }
        context.getSharedPreferences("sync_settings", Context.MODE_PRIVATE).edit()
            .putString("medication_names", episode.medicationName)
            .putString("medication_id_farmaco riservato", "medicine")
            .commit()

        val preferences = PrivateStorage.preferences(context)
        PrivateStorage.database(context, preferences).withDatabase { db ->
            assertEquals(episode, db.episodes().byId("existing"))
        }
        assertEquals(episode.medicationName, preferences.getString("medication_names", null))
        assertEquals("medicine", preferences.getString("medication_id_farmaco riservato", null))
        assertTrue(context.getSharedPreferences("sync_settings", Context.MODE_PRIVATE).all.isEmpty())
        val prefsFile = File(base.applicationInfo.dataDir, "shared_prefs/${prefix}private_storage.xml")
        assertFalse(prefsFile.readText().contains(episode.medicationName))
        assertFalse(prefsFile.readText().contains("medication_names"))
        val file = context.getDatabasePath("migraine-diary.db")
        assertFalse(file.readBytes().toString(Charsets.ISO_8859_1).contains(episode.associatedSymptoms))
        assertThrows(SQLiteException::class.java) {
            SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                db.rawQuery("SELECT * FROM episodes", null).use { it.moveToFirst() }
            }
        }
        PrivateStorage.database(context, PrivateStorage.preferences(context)).withDatabase { db ->
            assertEquals(episode, db.episodes().byId("existing"))
        }
    }

    @Test
    fun missingKeyDoesNotReplaceOrClearEncryptedDatabase() {
        val preferences = PrivateStorage.preferences(context)
        val episode = Episode("keep", "2026-11-30T12:00:00Z", false, "none", "Nessuno", "not_applicable")
        PrivateStorage.database(context, preferences).withDatabase { it.episodes().save(episode) }
        val password = requireNotNull(preferences.getString("database_passphrase", null))
        assertTrue(preferences.edit().remove("database_passphrase").commit())
        assertThrows(IOException::class.java) { PrivateStorage.database(context, preferences) }
        assertTrue(preferences.edit().putString("database_passphrase", password).commit())
        PrivateStorage.database(context, preferences).withDatabase { assertEquals(episode, it.episodes().byId("keep")) }
    }

    @Test
    fun incorrectKeyDoesNotReplaceOrClearEncryptedDatabase() {
        val preferences = PrivateStorage.preferences(context)
        val episode = Episode("keep", "2026-11-30T12:00:00Z", false, "none", "Nessuno", "not_applicable")
        PrivateStorage.database(context, preferences).withDatabase { it.episodes().save(episode) }
        val password = requireNotNull(preferences.getString("database_passphrase", null))
        val wrongPassword = Base64.encodeToString(ByteArray(32) { 1 }, Base64.NO_WRAP)
        assertTrue(preferences.edit().putString("database_passphrase", wrongPassword).commit())
        assertThrows(SQLiteException::class.java) { PrivateStorage.database(context, preferences) }
        assertTrue(preferences.edit().putString("database_passphrase", password).commit())
        PrivateStorage.database(context, preferences).withDatabase { assertEquals(episode, it.episodes().byId("keep")) }
    }

    private fun DiaryDatabase.withDatabase(block: (DiaryDatabase) -> Unit) {
        try {
            block(this)
        } finally {
            close()
        }
    }
}
