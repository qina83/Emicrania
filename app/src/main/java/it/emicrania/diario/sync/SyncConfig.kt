package it.emicrania.diario.sync

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

object SyncConfig {
    private const val PREFS = "sync_settings"
    private const val KEY_ALIAS = "diary_sync_token_key"
    private const val TOKEN = "encrypted_token"
    private const val URL = "server_url"
    private const val CA_FILE = "server-ca.der"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun serverUrl(context: Context): String? =
        prefs(context).getString(URL, null)?.trim()?.takeIf(String::isNotEmpty)

    fun saveServerUrl(context: Context, url: String) {
        prefs(context).edit().putString(URL, url.trim().trimEnd('/')).apply()
    }

    fun hasToken(context: Context): Boolean =
        prefs(context).contains(TOKEN)

    fun saveToken(context: Context, token: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val encrypted = cipher.doFinal(token.toByteArray(Charsets.UTF_8))
        val packed = cipher.iv + encrypted
        prefs(context).edit()
            .putString(TOKEN, Base64.encodeToString(packed, Base64.NO_WRAP))
            .apply()
    }

    fun token(context: Context): String? {
        val encoded = prefs(context).getString(TOKEN, null) ?: return null
        val packed = Base64.decode(encoded, Base64.NO_WRAP)
        if (packed.size <= 12) throw IllegalStateException("Configurazione token non valida")
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            secretKey(),
            GCMParameterSpec(128, packed.copyOfRange(0, 12))
        )
        return cipher.doFinal(packed.copyOfRange(12, packed.size)).toString(Charsets.UTF_8)
    }

    fun importCertificate(context: Context, bytes: ByteArray) {
        val cert = CertificateFactory.getInstance("X.509")
            .generateCertificate(bytes.inputStream()) as? X509Certificate
            ?: throw IllegalArgumentException("Il file non contiene un certificato X.509")
        if (cert.basicConstraints < 0) {
            throw IllegalArgumentException("Il certificato selezionato non è una CA")
        }
        cert.checkValidity()
        File(context.filesDir, CA_FILE).writeBytes(cert.encoded)
    }

    fun hasCertificate(context: Context): Boolean =
        File(context.filesDir, CA_FILE).exists()

    fun certificate(context: Context): X509Certificate? {
        val file = File(context.filesDir, CA_FILE)
        if (!file.exists()) return null
        val cert = file.inputStream().use { input ->
            CertificateFactory.getInstance("X.509")
                .generateCertificate(input) as? X509Certificate
                ?: throw IllegalArgumentException("Certificato CA non valido")
        }
        cert.checkValidity()
        return cert
    }

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }
}
