package it.emicrania.diario

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.view.WindowCompat
import it.emicrania.diario.ui.DiaryApp
import it.emicrania.diario.ui.DiaryTheme

class MainActivity : ComponentActivity() {
    private val model: DiaryViewModel by viewModels()
    private val certificatePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.importCertificate(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        setContent {
            DiaryTheme {
                DiaryApp(model, onImportCertificate = { certificatePicker.launch(arrayOf("*/*")) })
            }
        }
    }

    override fun onResume() {
        super.onResume()
        model.refresh()
    }
}
