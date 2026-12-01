package it.emicrania.diario.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Medication
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import it.emicrania.diario.DiaryViewModel
import it.emicrania.diario.data.Episode

private enum class Destination { HISTORY, MEDICATIONS }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiaryApp(model: DiaryViewModel, onExportHistory: () -> Unit) {
    if (!model.storageReady) {
        Column(
            Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                if (model.storageError) {
                    "Impossibile aprire l'archivio protetto. I dati non sono stati cancellati. Non reinstallare l'app."
                } else {
                    "Preparazione dell'archivio protetto..."
                },
                color = TextPrimary
            )
        }
        return
    }
    var destination by rememberSaveable { mutableStateOf(Destination.HISTORY) }
    var showEpisodeWizard by rememberSaveable { mutableStateOf(false) }
    var confirmExport by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val message = model.message

    LaunchedEffect(message) {
        if (message != null) {
            snackbar.showSnackbar(message)
            model.clearMessage()
        }
    }

    BackHandler(enabled = !showEpisodeWizard && destination != Destination.HISTORY) {
        destination = Destination.HISTORY
    }

    Scaffold(
        containerColor = Background,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when (destination) {
                            Destination.HISTORY -> "Emicrania Diary"
                            Destination.MEDICATIONS -> "Farmaci"
                        }
                    )
                },
                navigationIcon = {
                    if (destination != Destination.HISTORY) {
                        IconButton(onClick = { destination = Destination.HISTORY }) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Torna allo storico")
                        }
                    }
                },
                actions = {
                    if (destination == Destination.HISTORY) {
                        IconButton(
                            onClick = { confirmExport = true },
                            enabled = !model.loading && !model.archiveError &&
                                model.episodes.isNotEmpty() && !model.exporting
                        ) {
                            Icon(Icons.Rounded.PictureAsPdf, contentDescription = "Esporta storico in PDF")
                        }
                        IconButton(onClick = { destination = Destination.MEDICATIONS }) {
                            Icon(Icons.Rounded.Medication, contentDescription = "Farmaci")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Background)
            )
        }
    ) { padding ->
        when (destination) {
            Destination.HISTORY -> HistoryScreen(
                model = model,
                padding = padding,
                onNewEpisode = {
                    model.clearForm()
                    showEpisodeWizard = true
                },
                onEdit = { episode: Episode ->
                    model.edit(episode)
                    showEpisodeWizard = true
                }
            )
            Destination.MEDICATIONS -> MedicationsScreen(model, padding)
        }
    }

    if (confirmExport) {
        AlertDialog(
            onDismissRequest = { confirmExport = false },
            title = { Text("Esporta tutto lo storico") },
            text = {
                Text(
                    "Il PDF include tutti gli episodi, indipendentemente dai filtri. " +
                        "Contiene dati personali e non è cifrato né protetto dal blocco del diario. " +
                        "Scegli una destinazione sicura."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmExport = false
                    onExportHistory()
                }) { Text("Scegli dove salvare") }
            },
            dismissButton = {
                TextButton(onClick = { confirmExport = false }) { Text("Annulla") }
            }
        )
    }

    if (showEpisodeWizard) {
        EpisodeWizardDialog(
            model = model,
            onDismiss = {
                showEpisodeWizard = false
                model.clearForm()
            }
        )
    }
}
