package it.emicrania.diario

import android.app.Application
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import it.emicrania.diario.data.DiaryDatabase
import it.emicrania.diario.data.Episode
import it.emicrania.diario.sync.SyncConfig
import it.emicrania.diario.sync.SyncWorker
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.cert.CertificateException
import java.time.Instant
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors

const val NONE_MEDICATION = "Nessuno"
const val MAX_SYMPTOMS_LENGTH = 1000
private const val PREFS = "sync_settings"
private const val MEDICATIONS = "medication_names"

enum class TimeSelection { NOW, HOUR_AGO, CUSTOM }

data class EpisodeForm(
    val editingId: String? = null,
    val time: Long = System.currentTimeMillis(),
    val timeSelection: TimeSelection = TimeSelection.NOW,
    val aura: Boolean = false,
    val medication: String = NONE_MEDICATION,
    val effect: String = "pending",
    val intensity: Int? = 1,
    val associatedSymptoms: String = ""
)

enum class SyncSaveResult { SAVED, INVALID_URL, ERROR }

class DiaryViewModel(application: Application, private val saved: SavedStateHandle) :
    AndroidViewModel(application) {
    private val io = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private val db = Room.databaseBuilder(application, DiaryDatabase::class.java, "migraine-diary.db")
        .addMigrations(DiaryDatabase.MIGRATION_1_2).build()
    private val prefs = application.getSharedPreferences(PREFS, Application.MODE_PRIVATE)

    var form by mutableStateOf(
        EpisodeForm(
            editingId = saved["editingId"],
            time = saved["time"] ?: System.currentTimeMillis(),
            timeSelection = saved.get<String>("timeSelection")?.let(TimeSelection::valueOf)
                ?: if (saved.get<String>("editingId") != null) TimeSelection.CUSTOM else TimeSelection.NOW,
            aura = saved["aura"] ?: false,
            medication = saved["medication"] ?: NONE_MEDICATION,
            effect = saved["effect"] ?: "pending",
            intensity = if (saved.contains("intensity")) saved["intensity"]
                else if (saved.get<String>("editingId") != null) null else 1,
            associatedSymptoms = saved["associatedSymptoms"] ?: ""
        )
    )
        private set
    var episodes by mutableStateOf<List<Episode>>(emptyList())
        private set
    var medications by mutableStateOf(readMedications())
        private set
    var pending by mutableStateOf(0)
        private set
    var lastError by mutableStateOf<String?>(null)
        private set
    var lastAttempt by mutableStateOf(0L)
        private set
    var saving by mutableStateOf(false)
        private set
    var loading by mutableStateOf(true)
        private set
    var archiveError by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
        private set
    var certificatePresent by mutableStateOf(SyncConfig.hasCertificate(application))
        private set
    var tokenPresent by mutableStateOf(SyncConfig.hasToken(application))
        private set
    val serverUrl: String get() = SyncConfig.serverUrl(getApplication()).orEmpty()

    init {
        SyncWorker.schedulePeriodic(application)
    }

    fun updateForm(value: EpisodeForm) {
        form = value
        saved["editingId"] = value.editingId
        saved["time"] = value.time
        saved["timeSelection"] = value.timeSelection.name
        saved["aura"] = value.aura
        saved["medication"] = value.medication
        saved["effect"] = value.effect
        saved["intensity"] = value.intensity
        saved["associatedSymptoms"] = value.associatedSymptoms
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
        val occurredAt = if (current.timeSelection == TimeSelection.NOW) {
            System.currentTimeMillis()
        } else {
            current.time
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
                    occurredAt = Instant.ofEpochMilli(occurredAt).toString(),
                    aura = current.aura,
                    medicationId = medicationId(current.medication),
                    medicationName = current.medication,
                    effect = if (current.medication == NONE_MEDICATION) "not_applicable" else current.effect,
                    revision = (previous?.revision ?: 0) + 1,
                    syncedRevision = previous?.syncedRevision ?: 0,
                    intensity = current.intensity,
                    associatedSymptoms = current.associatedSymptoms
                )
                db.episodes().save(episode)
                handler.post {
                    saving = false
                    clearForm()
                    message = if (current.editingId == null) "Episodio salvato." else "Modifiche salvate."
                    SyncWorker.enqueue(getApplication())
                    refresh()
                    refreshSyncStatus(0)
                }
            } catch (_: android.database.sqlite.SQLiteException) {
                handler.post {
                    saving = false
                    message = "Errore nel salvataggio locale. I dati non sono stati confermati."
                }
            }
        }
    }

    fun deleteEpisode() {
        if (saving) return
        val id = form.editingId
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
            try {
                val records = db.episodes().all()
                val count = db.episodes().pendingCount()
                handler.post {
                    episodes = records
                    pending = count
                    lastError = prefs.getString("last_sync_error", null)
                    lastAttempt = prefs.getLong("last_sync_attempt", 0L)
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

    fun syncNow() {
        SyncWorker.enqueue(getApplication())
        message = "Sincronizzazione accodata; richiede Wi-Fi."
        refreshSyncStatus(0)
    }

    private fun refreshSyncStatus(attempt: Int) {
        if (attempt >= 5) return
        handler.postDelayed({
            refresh()
            refreshSyncStatus(attempt + 1)
        }, 1_500)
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
        saveMedications(medications + name)
        message = "Farmaco aggiunto."
        return true
    }

    fun removeMedication(name: String) {
        saveMedications(medications.filterNot { it == name })
        if (form.editingId == null && form.medication == name) {
            updateForm(form.copy(medication = NONE_MEDICATION, effect = "pending"))
        }
        message = "Farmaco rimosso dalla lista."
    }

    private fun saveMedications(names: List<String>) {
        prefs.edit().putString(MEDICATIONS, names.joinToString("\n")).apply()
        medications = names
    }

    fun saveSyncSettings(rawUrl: String, token: String): SyncSaveResult {
        val url = rawUrl.trim()
        val uri = Uri.parse(url)
        if (uri.scheme != "https" || uri.host.isNullOrBlank() ||
            uri.path.orEmpty().let { it.isNotEmpty() && it != "/" } ||
            !uri.query.isNullOrEmpty() || !uri.fragment.isNullOrEmpty() ||
            !uri.userInfo.isNullOrEmpty()
        ) return SyncSaveResult.INVALID_URL
        try {
            token.trim().takeIf(String::isNotEmpty)?.let { SyncConfig.saveToken(getApplication(), it) }
            SyncConfig.saveServerUrl(getApplication(), url)
            tokenPresent = SyncConfig.hasToken(getApplication())
            message = "Configurazione salvata."
            refresh()
            return SyncSaveResult.SAVED
        } catch (_: GeneralSecurityException) {
            message = "Impossibile proteggere la chiave sul dispositivo."
        } catch (_: IllegalStateException) {
            message = "Impossibile proteggere la chiave sul dispositivo."
        }
        return SyncSaveResult.ERROR
    }

    fun importCertificate(uri: Uri) {
        io.execute {
            try {
                val bytes = getApplication<Application>().contentResolver.openInputStream(uri)
                    ?.use { it.readBytes() } ?: throw IOException("File certificato non leggibile")
                SyncConfig.importCertificate(getApplication(), bytes)
                handler.post {
                    certificatePresent = true
                    message = "Certificato CA importato."
                    refresh()
                }
            } catch (_: IOException) {
                handler.post { message = "Impossibile leggere il certificato." }
            } catch (_: CertificateException) {
                handler.post { message = "Il file selezionato non è un certificato CA valido." }
            } catch (_: IllegalArgumentException) {
                handler.post { message = "Il file selezionato non è un certificato CA valido." }
            } catch (_: SecurityException) {
                handler.post { message = "Impossibile accedere al certificato selezionato." }
            }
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
        io.execute { db.close() }
        io.shutdown()
    }
}
