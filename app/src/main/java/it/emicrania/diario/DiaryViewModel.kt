package it.emicrania.diario

import android.app.Application
import android.content.SharedPreferences
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import it.emicrania.diario.data.DiaryDatabase
import it.emicrania.diario.data.Episode
import it.emicrania.diario.data.PrivateStorage
import it.emicrania.diario.export.HistoryPdf
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.security.GeneralSecurityException
import java.time.Instant
import java.time.DateTimeException
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors

const val NONE_MEDICATION = "Nessuno"
const val MAX_SYMPTOMS_LENGTH = 1000
private const val MEDICATIONS = "medication_names"
private const val EPISODE_DRAFT = "episode_draft_v2"

enum class TimeSelection { NOW, HOUR_AGO, CUSTOM }
enum class EndTimeSelection { NOW, CUSTOM }

data class EpisodeForm(
    val editingId: String? = null,
    val time: Long = System.currentTimeMillis() - 3_600_000,
    val timeSelection: TimeSelection = TimeSelection.CUSTOM,
    val endTime: Long = time + 3_600_000,
    val endTimeSelection: EndTimeSelection = EndTimeSelection.CUSTOM,
    val aura: Boolean = false,
    val medication: String = NONE_MEDICATION,
    val effect: String = "pending",
    val intensity: Int? = 1,
    val associatedSymptoms: String = ""
)

class DiaryViewModel(application: Application) :
    AndroidViewModel(application) {
    private val io = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var db: DiaryDatabase
    private lateinit var prefs: SharedPreferences
    var storageReady by mutableStateOf(false)
        private set
    var storageError by mutableStateOf(false)
        private set

    var form by mutableStateOf(EpisodeForm())
        private set
    var episodes by mutableStateOf<List<Episode>>(emptyList())
        private set
    var medications by mutableStateOf<List<String>>(emptyList())
        private set
    var saving by mutableStateOf(false)
        private set
    var exporting by mutableStateOf(false)
        private set
    var pdfReadyToShare by mutableStateOf<Uri?>(null)
        private set
    var loading by mutableStateOf(true)
        private set
    var archiveError by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
        private set

    init {
        io.execute {
            try {
                prefs = PrivateStorage.preferences(application)
                db = PrivateStorage.database(application, prefs)
                val names = readMedications()
                val draft = prefs.getString(EPISODE_DRAFT, null)?.let { encoded ->
                    val json = JSONObject(encoded)
                    EpisodeForm(
                        editingId = if (json.isNull("editingId")) null else json.getString("editingId"),
                        time = json.getLong("time"),
                        timeSelection = TimeSelection.CUSTOM,
                        endTime = if (EndTimeSelection.valueOf(json.getString("endTimeSelection")) == EndTimeSelection.NOW) {
                            System.currentTimeMillis()
                        } else {
                            json.getLong("endTime")
                        },
                        endTimeSelection = EndTimeSelection.CUSTOM,
                        aura = json.getBoolean("aura"),
                        medication = json.getString("medication"),
                        effect = json.getString("effect"),
                        intensity = if (json.isNull("intensity")) null else json.getInt("intensity"),
                        associatedSymptoms = json.getString("associatedSymptoms")
                    )
                } ?: form
                handler.post {
                    medications = names
                    storageReady = true
                    updateForm(draft)
                    refresh()
                }
            } catch (_: GeneralSecurityException) {
                storageFailed()
            } catch (_: IOException) {
                storageFailed()
            } catch (_: android.database.sqlite.SQLiteException) {
                storageFailed()
            } catch (_: SecurityException) {
                storageFailed()
            } catch (_: JSONException) {
                storageFailed()
            } catch (_: IllegalArgumentException) {
                storageFailed()
            }
        }
    }

    private fun storageFailed() {
        handler.post {
            storageError = true
            loading = false
            archiveError = true
            message = "Impossibile aprire l'archivio protetto. I dati non sono stati cancellati. Non reinstallare l'app."
        }
    }

    fun updateForm(value: EpisodeForm) {
        try {
            val draft = JSONObject()
                .put("editingId", value.editingId ?: JSONObject.NULL)
                .put("time", value.time)
                .put("timeSelection", value.timeSelection.name)
                .put("endTime", value.endTime)
                .put("endTimeSelection", value.endTimeSelection.name)
                .put("aura", value.aura)
                .put("medication", value.medication)
                .put("effect", value.effect)
                .put("intensity", value.intensity ?: JSONObject.NULL)
                .put("associatedSymptoms", value.associatedSymptoms)
            prefs.edit().remove("episode_draft").putString(EPISODE_DRAFT, draft.toString()).apply()
            form = value
        } catch (_: SecurityException) {
            message = "Impossibile proteggere la bozza. La modifica non è stata applicata."
        }
    }

    fun clearForm() = updateForm(EpisodeForm())

    fun edit(episode: Episode) {
        if (saving) {
            message = "Attendi il completamento del salvataggio."
            return
        }
        updateForm(
            EpisodeForm(
                editingId = episode.id,
                time = Instant.parse(episode.occurredAt).toEpochMilli(),
                timeSelection = TimeSelection.CUSTOM,
                endTime = Instant.parse(episode.endedAt).toEpochMilli(),
                endTimeSelection = EndTimeSelection.CUSTOM,
                aura = episode.aura,
                medication = episode.medicationName,
                effect = episode.effect,
                intensity = episode.intensity,
                associatedSymptoms = episode.associatedSymptoms
            )
        )
    }

    fun saveEpisode() {
        if (saving) return
        val current = form
        if (current.intensity != null && current.intensity !in 1..3) {
            message = "Seleziona un'intensità da 1 a 3."
            return
        }
        if (current.associatedSymptoms.length > MAX_SYMPTOMS_LENGTH) {
            message = "I sintomi associati possono contenere al massimo $MAX_SYMPTOMS_LENGTH caratteri."
            return
        }
        val endedAt = if (current.endTimeSelection == EndTimeSelection.NOW) {
            System.currentTimeMillis()
        } else {
            current.endTime
        }
        if (endedAt < current.time) {
            message = "La fine non può precedere l'inizio dell'episodio."
            return
        }
        saving = true
        io.execute {
            try {
                val previous = current.editingId?.let(db.episodes()::byId)
                if (current.editingId != null && previous == null) {
                    handler.post {
                        saving = false
                        message = "Episodio non trovato. Le modifiche non sono state salvate."
                    }
                    return@execute
                }
                val episode = Episode(
                    id = current.editingId ?: UUID.randomUUID().toString(),
                    occurredAt = Instant.ofEpochMilli(current.time).toString(),
                    endedAt = Instant.ofEpochMilli(endedAt).toString(),
                    aura = current.aura,
                    medicationId = medicationId(current.medication),
                    medicationName = current.medication,
                    effect = if (current.medication == NONE_MEDICATION) "not_applicable" else current.effect,
                    intensity = current.intensity,
                    associatedSymptoms = current.associatedSymptoms
                )
                db.episodes().save(episode)
                handler.post {
                    saving = false
                    clearForm()
                    message = if (current.editingId == null) "Episodio salvato." else "Modifiche salvate."
                    refresh()
                }
            } catch (_: android.database.sqlite.SQLiteException) {
                handler.post {
                    saving = false
                    message = "Errore nel salvataggio locale. I dati non sono stati confermati."
                }
            } catch (_: SecurityException) {
                handler.post {
                    saving = false
                    message = "Impossibile accedere alle preferenze protette. Salvataggio non confermato."
                }
            }
        }
    }

    fun deleteEpisode(episodeId: String? = null) {
        if (saving) return
        val id = episodeId ?: form.editingId
        if (id == null) {
            message = "Seleziona un episodio da eliminare."
            return
        }
        saving = true
        io.execute {
            try {
                val deleted = db.episodes().deleteById(id)
                handler.post {
                    saving = false
                    if (deleted == 0) {
                        message = "Episodio non trovato sul dispositivo."
                    } else {
                        clearForm()
                        message = "Episodio eliminato solo dal telefono."
                    }
                    refresh()
                }
            } catch (_: android.database.sqlite.SQLiteException) {
                handler.post {
                    saving = false
                    message = "Impossibile eliminare l'episodio dal dispositivo."
                }
            }
        }
    }

    fun refresh() {
        io.execute {
            if (!::db.isInitialized) return@execute
            try {
                val records = db.episodes().all()
                handler.post {
                    episodes = records
                    archiveError = false
                    loading = false
                }
            } catch (_: android.database.sqlite.SQLiteException) {
                handler.post {
                    loading = false
                    archiveError = true
                    message = "Impossibile leggere l'archivio locale."
                }
            }
        }
    }

    fun exportHistory(destination: Uri) {
        if (exporting) {
            message = "Esportazione già in corso."
            return
        }
        if (!storageReady) {
            message = "Archivio protetto non disponibile. PDF non esportato."
            return
        }
        exporting = true
        pdfReadyToShare = null
        io.execute {
            var exportSucceeded = false
            val result = try {
                val records = db.episodes().all()
                if (records.isEmpty()) {
                    "Nessun episodio da esportare."
                } else {
                    val output = getApplication<Application>().contentResolver.openOutputStream(destination, "wt")
                        ?: throw IOException("Destinazione PDF non disponibile")
                    output.use { HistoryPdf.write(records, it) }
                    exportSucceeded = true
                    "PDF dello storico salvato."
                }
            } catch (_: IOException) {
                "Impossibile salvare il PDF. Il file potrebbe essere incompleto: eliminalo e riprova."
            } catch (_: SecurityException) {
                "Salvataggio PDF non autorizzato. Scegli un'altra destinazione."
            } catch (_: android.database.sqlite.SQLiteException) {
                "Impossibile leggere l'archivio. PDF non esportato."
            } catch (_: DateTimeException) {
                "Una data nell'archivio non è valida. PDF non esportato; il file potrebbe essere incompleto."
            } catch (_: IllegalArgumentException) {
                "Destinazione PDF non valida. Scegli un'altra destinazione."
            }
            handler.post {
                exporting = false
                message = result
                if (exportSucceeded) pdfReadyToShare = destination
            }
        }
    }

    fun consumePdfReadyToShare() {
        pdfReadyToShare = null
    }

    private fun readMedications(): List<String> =
        prefs.getString(MEDICATIONS, "").orEmpty().lines().map(String::trim)
            .filter(String::isNotEmpty)
            .filterNot { it.equals(NONE_MEDICATION, ignoreCase = true) }
            .distinctBy { it.lowercase(Locale.ROOT) }

    fun addMedication(raw: String): Boolean {
        val name = raw.trim()
        if (name.isEmpty() || name.contains('\n') || name.contains('\r')) {
            message = "Inserisci il nome di un farmaco su una sola riga."
            return false
        }
        if (name.equals(NONE_MEDICATION, ignoreCase = true) ||
            medications.any { it.equals(name, ignoreCase = true) }
        ) {
            message = "Il nome è riservato o è già presente."
            return false
        }
        if (!saveMedications(medications + name)) return false
        message = "Farmaco aggiunto."
        return true
    }

    fun removeMedication(name: String) {
        if (!saveMedications(medications.filterNot { it == name })) return
        if (form.editingId == null && form.medication == name) {
            updateForm(form.copy(medication = NONE_MEDICATION, effect = "pending"))
        }
        message = "Farmaco rimosso dalla lista."
    }

    private fun saveMedications(names: List<String>): Boolean {
        return try {
            prefs.edit().putString(MEDICATIONS, names.joinToString("\n")).apply()
            medications = names
            true
        } catch (_: SecurityException) {
            message = "Impossibile proteggere la lista dei farmaci. Modifica non applicata."
            false
        }
    }

    fun clearMessage() { message = null }

    private fun medicationId(name: String): String {
        if (name == NONE_MEDICATION) return "none"
        val key = "medication_id_${name.trim().lowercase(Locale.ROOT)}"
        val existing = prefs.getString(key, null)
        if (existing != null) return existing
        return UUID.randomUUID().toString().also { prefs.edit().putString(key, it).apply() }
    }

    override fun onCleared() {
        handler.removeCallbacksAndMessages(null)
        io.execute { if (::db.isInitialized) db.close() }
        io.shutdown()
    }
}
