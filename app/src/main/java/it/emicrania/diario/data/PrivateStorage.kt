@file:Suppress("DEPRECATION")

package it.emicrania.diario.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import androidx.room.Room
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import net.zetetic.database.sqlcipher.SQLiteDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.io.File
import java.io.IOException
import java.security.SecureRandom

object PrivateStorage {
    private const val DATABASE = "migraine-diary.db"
    private const val PASSPHRASE = "database_passphrase"

    fun preferences(context: Context): SharedPreferences {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        val secure = EncryptedSharedPreferences.create(
            context,
            "private_storage",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
        val legacy = context.getSharedPreferences("sync_settings", Context.MODE_PRIVATE)
        if (legacy.all.isNotEmpty()) {
            val editor = secure.edit()
            legacy.all.forEach { (key, value) ->
                if ((key == "medication_names" || key.startsWith("medication_id_")) &&
                    !secure.contains(key) && value is String
                ) {
                    editor.putString(key, value)
                }
            }
            if (!editor.commit()) throw IOException("Impossibile proteggere la lista dei farmaci")
            if (!legacy.edit().clear().commit()) throw IOException("Impossibile rimuovere le preferenze non cifrate")
            if (!context.deleteSharedPreferences("sync_settings")) {
                throw IOException("Impossibile rimuovere le preferenze non cifrate")
            }
        }
        return secure
    }

    @Synchronized
    fun database(context: Context, preferences: SharedPreferences): DiaryDatabase {
        System.loadLibrary("sqlcipher")
        val file = context.getDatabasePath(DATABASE)
        val encoded = preferences.getString(PASSPHRASE, null)
        if (encoded == null && file.exists() && !isPlaintext(file)) {
            throw IOException("Chiave dell'archivio cifrato non disponibile")
        }
        val password = if (encoded != null) {
            Base64.decode(encoded, Base64.NO_WRAP)
        } else {
            ByteArray(32).also { bytes ->
                SecureRandom().nextBytes(bytes)
                if (!preferences.edit().putString(PASSPHRASE, Base64.encodeToString(bytes, Base64.NO_WRAP)).commit()) {
                    throw IOException("Impossibile conservare la chiave dell'archivio")
                }
            }
        }
        try {
            if (file.exists() && isPlaintext(file)) encryptExistingDatabase(context, file, password)
            val database = Room.databaseBuilder(context, DiaryDatabase::class.java, DATABASE)
                .openHelperFactory(SupportOpenHelperFactory(password.copyOf()))
                .addMigrations(DiaryDatabase.MIGRATION_1_2, DiaryDatabase.MIGRATION_2_3)
                .build()
            try {
                database.openHelper.writableDatabase
            } catch (error: Exception) {
                database.close()
                throw error
            }
            return database
        } finally {
            password.fill(0)
        }
    }

    private fun isPlaintext(file: File): Boolean = file.inputStream().use { input ->
        val header = ByteArray(16)
        input.read(header) == header.size && header.contentEquals("SQLite format 3\u0000".toByteArray(Charsets.US_ASCII))
    }

    private fun encryptExistingDatabase(context: Context, file: File, password: ByteArray) {
        val converted = File(file.parentFile, "$DATABASE.encrypted")
        if (converted.exists() && !context.deleteDatabase(converted.name)) {
            throw IOException("Impossibile rimuovere la conversione incompleta")
        }
        SQLiteDatabase.openDatabase(
            file.absolutePath, "", null,
            SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.CREATE_IF_NECESSARY, null, null
        ).use { source ->
            source.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { cursor ->
                if (!cursor.moveToFirst() || cursor.getInt(0) != 0) {
                    throw IOException("Archivio occupato: impossibile completare la cifratura")
                }
            }
            source.execSQL(
                "ATTACH DATABASE ? AS encrypted KEY ?",
                arrayOf(converted.absolutePath, password)
            )
            try {
                source.rawQuery("SELECT sqlcipher_export('encrypted')", null).use { it.moveToFirst() }
                source.execSQL("PRAGMA encrypted.user_version = ${source.version}")
            } finally {
                source.execSQL("DETACH DATABASE encrypted")
            }
        }
        SQLiteDatabase.openDatabase(converted.absolutePath, password, null, SQLiteDatabase.OPEN_READONLY, null, null).use { db ->
            db.rawQuery("PRAGMA integrity_check", null).use { cursor ->
                if (!cursor.moveToFirst() || cursor.getString(0) != "ok") {
                    throw IOException("Verifica dell'archivio cifrato non riuscita")
                }
            }
        }
        if (!converted.renameTo(file)) throw IOException("Impossibile sostituire l'archivio con la copia cifrata")
    }
}
