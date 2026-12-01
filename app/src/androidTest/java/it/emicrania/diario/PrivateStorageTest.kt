package it.emicrania.diario

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.util.Base64
import androidx.lifecycle.ViewModelStore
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
import java.time.Instant
import java.util.concurrent.TimeUnit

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
        val episode = Episode("existing", "2026-11-30T12:00:00Z", "2026-11-30T13:00:00Z", true, "medicine", "Farmaco riservato", "yes", 3, "Sintomi riservati")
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
        val episode = Episode("keep", "2026-11-30T12:00:00Z", "2026-11-30T13:00:00Z", false, "none", "Nessuno", "not_applicable")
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
        val episode = Episode("keep", "2026-11-30T12:00:00Z", "2026-11-30T13:00:00Z", false, "none", "Nessuno", "not_applicable")
        PrivateStorage.database(context, preferences).withDatabase { it.episodes().save(episode) }
        val password = requireNotNull(preferences.getString("database_passphrase", null))
        val wrongPassword = Base64.encodeToString(ByteArray(32) { 1 }, Base64.NO_WRAP)
        assertTrue(preferences.edit().putString("database_passphrase", wrongPassword).commit())
        assertThrows(SQLiteException::class.java) { PrivateStorage.database(context, preferences) }
        assertTrue(preferences.edit().putString("database_passphrase", password).commit())
        PrivateStorage.database(context, preferences).withDatabase { assertEquals(episode, it.episodes().byId("keep")) }
    }

    @Test
    fun previousSchemaIsResetInsteadOfInventingEpisodeEndTimes() {
        SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath("migraine-diary.db"), null).use { db ->
            db.execSQL(
                """CREATE TABLE episodes (
                    id TEXT NOT NULL PRIMARY KEY, occurredAt TEXT NOT NULL, aura INTEGER NOT NULL,
                    medicationId TEXT NOT NULL, medicationName TEXT NOT NULL, effect TEXT NOT NULL,
                    intensity INTEGER, associatedSymptoms TEXT NOT NULL DEFAULT ''
                )"""
            )
            db.execSQL("INSERT INTO episodes VALUES ('old', '2026-11-30T12:00:00Z', 0, 'none', 'Nessuno', 'not_applicable', 1, '')")
            db.version = 3
        }
        PrivateStorage.database(context, PrivateStorage.preferences(context)).withDatabase { db ->
            assertTrue(db.episodes().all().isEmpty())
        }
    }

    @Test
    fun savesAndEditsCustomEndTimeAndRestoresEncryptedDraft() {
        val start = Instant.parse("2026-11-30T10:00:00Z").toEpochMilli()
        val end = start + 3_600_000
        withModel { model ->
            onMain {
                model.updateForm(
                    EpisodeForm(time = start, timeSelection = TimeSelection.CUSTOM, endTime = end, endTimeSelection = EndTimeSelection.CUSTOM)
                )
            }
        }
        withModel { model ->
            onMain {
                assertEquals(end, model.form.endTime)
                assertEquals(EndTimeSelection.CUSTOM, model.form.endTimeSelection)
                model.saveEpisode()
            }
            await { model.episodes.size == 1 && !model.saving }
            onMain {
                val episode = model.episodes.single()
                assertEquals(Instant.ofEpochMilli(start).toString(), episode.occurredAt)
                assertEquals(Instant.ofEpochMilli(end).toString(), episode.endedAt)
                model.edit(episode)
                assertEquals(end, model.form.endTime)
                assertEquals(EndTimeSelection.CUSTOM, model.form.endTimeSelection)
                model.updateForm(model.form.copy(endTime = end + 60_000))
                model.saveEpisode()
            }
            await { !model.saving && model.episodes.single().endedAt == Instant.ofEpochMilli(end + 60_000).toString() }
        }
    }

    @Test
    fun rejectsEndBeforeStartAndAllowsEqualTimes() {
        val start = System.currentTimeMillis() - 3_600_000
        withModel { model ->
            onMain {
                model.updateForm(EpisodeForm(time = start, endTime = start - 1, endTimeSelection = EndTimeSelection.CUSTOM))
                model.saveEpisode()
                assertEquals("La fine non può precedere l'inizio dell'episodio.", model.message)
                assertFalse(model.saving)
                assertTrue(model.episodes.isEmpty())
                model.updateForm(model.form.copy(endTime = start))
                model.saveEpisode()
            }
            await { !model.saving && model.episodes.size == 1 }
            onMain { assertEquals(model.episodes.single().occurredAt, model.episodes.single().endedAt) }
        }
    }

    @Test
    fun nowEndUsesSaveTimeWithoutMovingTheSelectedStart() {
        val start = System.currentTimeMillis() - 3_600_000
        val beforeSave = System.currentTimeMillis()
        withModel { model ->
            onMain {
                model.updateForm(EpisodeForm(time = start, endTime = start - 1, endTimeSelection = EndTimeSelection.NOW))
                model.saveEpisode()
            }

            await { !model.saving && model.episodes.size == 1 }
            onMain {
                val episode = model.episodes.single()
                assertEquals(Instant.ofEpochMilli(start).toString(), episode.occurredAt)
                assertTrue(Instant.parse(episode.endedAt).toEpochMilli() in beforeSave..System.currentTimeMillis())
            }
        }
    }

    @Test
    fun newFormEndRemainsFixedUntilSave() {
        withModel { model ->
            onMain {
                model.clearForm()
                val form = model.form
                assertEquals(3_600_000L, form.endTime - form.time)
                model.saveEpisode()
            }
            await { !model.saving && model.episodes.size == 1 }
            onMain {
                val episode = model.episodes.single()
                assertEquals(
                    3_600_000L,
                    Instant.parse(episode.endedAt).toEpochMilli() - Instant.parse(episode.occurredAt).toEpochMilli()
                )
            }
        }
    }

    @Test
    fun restoresLegacyNowDraftAsFixedEnd() {
        val start = System.currentTimeMillis() - 3_600_000
        val draft = org.json.JSONObject()
            .put("editingId", org.json.JSONObject.NULL)
            .put("time", start)
            .put("timeSelection", "HOUR_AGO")
            .put("endTime", start)
            .put("endTimeSelection", "NOW")
            .put("aura", false)
            .put("medication", NONE_MEDICATION)
            .put("effect", "pending")
            .put("intensity", 1)
            .put("associatedSymptoms", "")
        PrivateStorage.preferences(context).edit().putString("episode_draft_v2", draft.toString()).commit()
        val before = System.currentTimeMillis()
        withModel { model ->
            onMain {
                assertEquals(start, model.form.time)
                assertEquals(TimeSelection.CUSTOM, model.form.timeSelection)
                assertEquals(EndTimeSelection.CUSTOM, model.form.endTimeSelection)
                assertTrue(model.form.endTime in before..System.currentTimeMillis())
                val end = model.form.endTime
                model.saveEpisode()
                assertEquals(end, model.form.endTime)
            }
            await { !model.saving && model.episodes.size == 1 }
        }
    }

    private fun withModel(block: (DiaryViewModel) -> Unit) {
        val application = object : Application() {
            init { attachBaseContext(context) }
        }
        val store = ViewModelStore()
        lateinit var model: DiaryViewModel
        onMain {
            model = DiaryViewModel(application)
            store.put("test", model)
        }
        try {
            await { model.storageReady || model.storageError }
            onMain { assertFalse(model.storageError) }
            block(model)
        } finally {
            onMain { store.clear() }
        }
    }

    private fun onMain(block: () -> Unit) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(block)
    }

    private fun await(condition: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (System.nanoTime() < deadline) {
            var ready = false
            onMain { ready = condition() }
            if (ready) return
            Thread.sleep(20)
        }
        throw AssertionError("Timed out waiting for protected episode storage")
    }

    private fun DiaryDatabase.withDatabase(block: (DiaryDatabase) -> Unit) {
        try {
            block(this)
        } finally {
            close()
        }
    }
}
