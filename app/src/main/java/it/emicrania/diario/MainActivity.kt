package it.emicrania.diario

import android.app.KeyguardManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.core.os.BundleCompat
import androidx.core.view.WindowCompat
import androidx.fragment.app.FragmentActivity
import it.emicrania.diario.ui.DiaryApp
import it.emicrania.diario.ui.DiaryTheme
import it.emicrania.diario.ui.Background
import kotlinx.coroutines.delay
import java.time.LocalDate

class MainActivity : FragmentActivity() {
    private val model: DiaryViewModel by viewModels()
    private var unlocked by mutableStateOf(false)
    private var showSplash by mutableStateOf(true)
    private var authenticating by mutableStateOf(false)
    private var lockMessage by mutableStateOf("Sblocca il diario con la biometria o il codice del telefono.")
    private var foreground = false
    private var pendingPdfExport by mutableStateOf<Uri?>(null)
    private lateinit var biometricPrompt: BiometricPrompt
    private val pdfLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        pendingPdfExport = uri
    }
    private val credentialLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        authenticating = false
        if (result.resultCode == RESULT_OK && foreground) {
            unlocked = true
        } else {
            lockMessage = "Diario bloccato. Riprova per accedere."
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingPdfExport = savedInstanceState?.let { BundleCompat.getParcelable(it, "pending_pdf_export", Uri::class.java) }
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        biometricPrompt = BiometricPrompt(
            this,
            ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    authenticating = false
                    if (foreground) unlocked = true
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    authenticating = false
                    lockMessage = "Diario bloccato. $errString"
                }
            }
        )
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = false
        }
        setContent {
            LaunchedEffect(Unit) {
                delay(1_500)
                showSplash = false
                authenticate()
            }
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView)
                    .apply {
                        isAppearanceLightStatusBars = true
                        isAppearanceLightNavigationBars = !showSplash
                    }
            }
            DiaryTheme {
                if (showSplash) {
                    Image(
                        painter = painterResource(R.drawable.splash_screen),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.FillBounds
                    )
                } else if (unlocked) {
                    LaunchedEffect(pendingPdfExport, model.storageReady) {
                        val destination = pendingPdfExport
                        if (destination != null && model.storageReady) {
                            pendingPdfExport = null
                            model.exportHistory(destination)
                        }
                    }
                    LaunchedEffect(model.pdfReadyToShare) {
                        val pdf = model.pdfReadyToShare
                        if (pdf != null) {
                            model.consumePdfReadyToShare()
                            sharePdf(pdf)
                        }
                    }
                    DiaryApp(model, onExportHistory = {
                        try {
                            pdfLauncher.launch("emicrania-diary-storico-${LocalDate.now()}.pdf")
                        } catch (_: ActivityNotFoundException) {
                            Toast.makeText(this, "Selettore documenti non disponibile. PDF non esportato.", Toast.LENGTH_LONG).show()
                        }
                    })
                } else {
                    Surface(color = Background, modifier = Modifier.fillMaxSize()) {
                        Column(
                            Modifier.fillMaxSize().padding(32.dp),
                            verticalArrangement = Arrangement.spacedBy(24.dp, androidx.compose.ui.Alignment.CenterVertically)
                        ) {
                            Text("Emicrania Diary")
                            Text(lockMessage)
                            Button(onClick = ::authenticate, enabled = !authenticating) {
                                Text("Sblocca diario")
                            }
                            Button(onClick = { startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) }) {
                                Text("Configura blocco schermo")
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        foreground = true
        super.onStart()
        if (!showSplash && !unlocked) authenticate()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putParcelable("pending_pdf_export", pendingPdfExport)
        super.onSaveInstanceState(outState)
    }

    override fun onStop() {
        unlocked = false
        foreground = false
        super.onStop()
    }

    private fun sharePdf(uri: Uri) {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newUri(contentResolver, "PDF dello storico", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            startActivity(Intent.createChooser(shareIntent, "Condividi PDF"))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "Nessuna app disponibile per condividere il PDF.", Toast.LENGTH_LONG).show()
        }
    }

    private fun authenticate() {
        if (!foreground || authenticating || unlocked) return
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (!keyguard.isDeviceSecure) {
            lockMessage = "Configura prima un PIN, una sequenza o una password di blocco del telefono."
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
            if (BiometricManager.from(this).canAuthenticate(authenticators) != BiometricManager.BIOMETRIC_SUCCESS) {
                lockMessage = "Sblocco sicuro non disponibile. Controlla le impostazioni del telefono."
                return
            }
            authenticating = true
            biometricPrompt.authenticate(
                BiometricPrompt.PromptInfo.Builder()
                    .setTitle("Sblocca Emicrania Diary")
                    .setAllowedAuthenticators(authenticators)
                    .build()
            )
        } else {
            @Suppress("DEPRECATION")
            val intent = keyguard.createConfirmDeviceCredentialIntent("Emicrania Diary", "Sblocca il diario")
            if (intent == null) {
                lockMessage = "Sblocco sicuro non disponibile. Controlla le impostazioni del telefono."
                return
            }
            authenticating = true
            credentialLauncher.launch(intent)
        }
    }
}
