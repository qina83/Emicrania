package it.emicrania.diario.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import androidx.room.Room
import it.emicrania.diario.data.DiaryDatabase
import it.emicrania.diario.data.Episode
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLException
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory

class SyncWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        if (!isWifiConnected()) return retry("In attesa di una connessione Wi-Fi")

        val url = SyncConfig.serverUrl(applicationContext)
            ?: return fail("Configura l'indirizzo HTTPS del server")
        val token = try {
            SyncConfig.token(applicationContext)
        } catch (_: java.security.GeneralSecurityException) {
            return fail("Impossibile leggere la chiave di sincronizzazione")
        } catch (_: IllegalArgumentException) {
            return fail("Impossibile leggere la chiave di sincronizzazione")
        } ?: return fail("Configura la chiave di sincronizzazione")
        val certificate = try {
            SyncConfig.certificate(applicationContext)
        } catch (_: java.security.GeneralSecurityException) {
            return fail("Certificato CA non valido")
        } catch (_: IllegalArgumentException) {
            return fail("Certificato CA non valido")
        } catch (_: IOException) {
            return fail("Certificato CA non valido")
        } ?: return fail("Importa il certificato CA del server")

        if (!url.startsWith("https://", ignoreCase = true)) {
            return fail("L'indirizzo del server deve usare HTTPS")
        }

        val db = Room.databaseBuilder(
            applicationContext,
            DiaryDatabase::class.java,
            "migraine-diary.db"
        ).addMigrations(DiaryDatabase.MIGRATION_1_2).build()

        return try {
            val dao = db.episodes()
            while (true) {
                val batch = dao.pending(BATCH_SIZE)
                if (batch.isEmpty()) break
                val accepted = sendBatch(url, token, certificate, batch)
                if (accepted.size != batch.size) {
                    throw SyncFailure("Il server non ha confermato tutti gli episodi")
                }
                accepted.forEach { (id, revision) -> dao.markSynced(id, revision) }
            }
            setStatus(null)
            Result.success()
        } catch (e: SSLException) {
            fail("Verifica del certificato HTTPS non riuscita")
        } catch (e: IOException) {
            retry("Server non raggiungibile; i dati restano in attesa")
        } catch (e: SyncFailure) {
            fail(e.message ?: "Sincronizzazione non riuscita")
        } catch (e: org.json.JSONException) {
            fail("Risposta del server non valida")
        } catch (e: java.security.GeneralSecurityException) {
            fail("Impossibile verificare il certificato HTTPS")
        } catch (e: android.database.sqlite.SQLiteException) {
            fail("Archivio locale non disponibile; i dati restano sul dispositivo")
        } catch (e: SecurityException) {
            fail("Configurazione di sicurezza non valida")
        } finally {
            db.close()
        }
    }

    private fun isWifiConnected(): Boolean {
        val manager = applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = manager.activeNetwork ?: return false
        val capabilities = manager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    private fun sendBatch(
        baseUrl: String,
        token: String,
        certificate: java.security.cert.X509Certificate,
        episodes: List<Episode>
    ): List<Pair<String, Int>> {
        val keyStore = java.security.KeyStore.getInstance(java.security.KeyStore.getDefaultType())
        keyStore.load(null)
        keyStore.setCertificateEntry("server-ca", certificate)
        val trustManagers = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        trustManagers.init(keyStore)
        val sslContext = SSLContext.getInstance("TLS")
        sslContext.init(null, trustManagers.trustManagers, null)

        val connection = URL("$baseUrl/api/v1/sync").openConnection() as? HttpsURLConnection
            ?: throw SyncFailure("Connessione HTTPS non valida")
        connection.sslSocketFactory = sslContext.socketFactory
        connection.requestMethod = "POST"
        connection.connectTimeout = 10_000
        connection.readTimeout = 15_000
        connection.doOutput = true
        connection.setRequestProperty("Authorization", "Bearer $token")
        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        connection.setRequestProperty("Accept", "application/json")

        try {
            val records = JSONArray()
            episodes.forEach { episode ->
                records.put(
                    JSONObject()
                        .put("id", episode.id)
                        .put("occurred_at", episode.occurredAt)
                        .put("aura", episode.aura)
                        .put(
                            "medication_id",
                            if (episode.effect == "not_applicable") JSONObject.NULL else episode.medicationId
                        )
                        .put(
                            "medication_name",
                            if (episode.effect == "not_applicable") JSONObject.NULL else episode.medicationName
                        )
                        .put("effect", episode.effect)
                        .put("revision", episode.revision)
                        .apply {
                            episode.intensity?.let { put("intensity", it) }
                            if (episode.associatedSymptoms.isNotEmpty()) {
                                put("associated_symptoms", episode.associatedSymptoms)
                            }
                        }
                )
            }
            connection.outputStream.use {
                it.write(JSONObject().put("records", records).toString().toByteArray(Charsets.UTF_8))
            }
            if (connection.responseCode !in 200..299) {
                throw SyncFailure(
                    when (connection.responseCode) {
                        HttpURLConnection.HTTP_UNAUTHORIZED,
                        HttpURLConnection.HTTP_FORBIDDEN -> "Chiave di sincronizzazione rifiutata"
                        HttpURLConnection.HTTP_CONFLICT -> "Conflitto di revisione sul server"
                        else -> "Il server ha rifiutato la sincronizzazione (HTTP ${connection.responseCode})"
                    }
                )
            }

            val response = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val acceptedArray = JSONObject(response).getJSONArray("accepted")
            val sent = episodes.associate { it.id to it.revision }
            val accepted = ArrayList<Pair<String, Int>>(acceptedArray.length())
            for (index in 0 until acceptedArray.length()) {
                val item = acceptedArray.getJSONObject(index)
                val id = item.getString("id")
                val revision = item.getInt("revision")
                if (sent[id] != revision) throw SyncFailure("Conferma del server non corrispondente")
                accepted.add(id to revision)
            }
            if (accepted.distinctBy { it.first }.size != accepted.size) {
                throw SyncFailure("Conferma del server non valida")
            }
            return accepted
        } finally {
            connection.disconnect()
        }
    }

    private fun fail(message: String): Result {
        setStatus(message)
        return Result.failure(workDataOf("error" to message))
    }

    private fun retry(message: String): Result {
        setStatus(message)
        return Result.retry()
    }

    private fun setStatus(error: String?) {
        val prefs = applicationContext.getSharedPreferences("sync_settings", Context.MODE_PRIVATE)
        prefs.edit()
            .putString("last_sync_error", error)
            .putLong("last_sync_attempt", System.currentTimeMillis())
            .apply()
    }

    private class SyncFailure(message: String) : Exception(message)

    companion object {
        private const val BATCH_SIZE = 10
        private const val UNIQUE_WORK = "diary-sync"
        private const val PERIODIC_WORK = "diary-sync-periodic"

        fun enqueue(context: Context) {
            val request = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .setBackoffCriteria(
                    androidx.work.BackoffPolicy.EXPONENTIAL,
                    30,
                    TimeUnit.SECONDS
                )
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_WORK,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }

        fun schedulePeriodic(context: Context) {
            val request = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC_WORK,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }
}
