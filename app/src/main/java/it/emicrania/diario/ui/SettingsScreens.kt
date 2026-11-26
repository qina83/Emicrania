package it.emicrania.diario.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Medication
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import it.emicrania.diario.DiaryViewModel
import it.emicrania.diario.SyncSaveResult
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun MedicationsScreen(model: DiaryViewModel, padding: PaddingValues) {
    var name by rememberSaveable { mutableStateOf("") }
    var removing by rememberSaveable { mutableStateOf<String?>(null) }
    if (removing != null) {
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Rimuovere il farmaco?") },
            text = { Text("«$removing» sarà rimosso dalla lista. Gli episodi registrati non cambieranno.") },
            confirmButton = {
                TextButton(onClick = {
                    removing?.let(model::removeMedication)
                    removing = null
                }) { Text("Rimuovi") }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Annulla") } }
        )
    }
    fun add() {
        if (model.addMedication(name)) name = ""
    }
    LazyColumn(
        modifier = Modifier.padding(padding).imePadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text(
                "Inserisci solo i nomi da usare nel diario. Non vengono forniti suggerimenti terapeutici.",
                color = TextSecondary, style = MaterialTheme.typography.bodyMedium
            )
        }
        item {
            AppCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("Aggiungi un farmaco", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = name, onValueChange = { name = it }, label = { Text("Nome farmaco") },
                        singleLine = true, modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { add() })
                    )
                    Button(onClick = { add() }, enabled = name.isNotBlank(), modifier = Modifier.fillMaxWidth().height(52.dp)) {
                        Text("Aggiungi farmaco")
                    }
                }
            }
        }
        item { Text("Farmaci salvati (${model.medications.size})", style = MaterialTheme.typography.titleMedium) }
        if (model.medications.isEmpty()) {
            item { EmptyState("Nessun farmaco configurato. Puoi aggiungerne uno qui sopra.") }
        } else {
            items(model.medications, key = { it }) { medication ->
                AppCard {
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp)) {
                        Icon(Icons.Rounded.Medication, null, tint = Sage, modifier = Modifier.padding(top = 12.dp).size(24.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(medication, Modifier.weight(1f).padding(vertical = 14.dp), style = MaterialTheme.typography.bodyLarge)
                        IconButton(onClick = { removing = medication }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Rimuovi $medication", tint = TextSecondary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SyncScreen(model: DiaryViewModel, padding: PaddingValues, onImportCertificate: () -> Unit) {
    var url by rememberSaveable { mutableStateOf(model.serverUrl) }
    var token by remember { mutableStateOf("") }
    var showToken by rememberSaveable { mutableStateOf(false) }
    var urlError by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier = Modifier.padding(padding).imePadding().verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        AppCard {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Stato sincronizzazione", style = MaterialTheme.typography.titleMedium)
                Text(
                    if (model.archiveError) "Archivio locale non disponibile"
                    else if (model.loading) "Caricamento…"
                    else "${model.pending} episodi da inviare",
                    color = if (model.archiveError || model.lastError != null) Strong else if (model.pending > 0) Moderate else Sage
                )
                val status = when {
                    model.lastError != null -> model.lastError.orEmpty()
                    model.lastAttempt > 0 -> "Ultimo tentativo: " +
                        DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm", Locale.getDefault())
                            .format(Instant.ofEpochMilli(model.lastAttempt).atZone(ZoneId.systemDefault()))
                    else -> "Sincronizzazione non ancora eseguita"
                }
                Text(status, color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
                Text("La sincronizzazione avviene solo su Wi-Fi.", color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
                Button(onClick = model::syncNow, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    Text("Sincronizza ora")
                }
            }
        }
        AppCard {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("Configurazione server", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it; urlError = false },
                    label = { Text("Indirizzo HTTPS del server") },
                    placeholder = { Text("https://indirizzo-del-pc:8443") },
                    isError = urlError,
                    supportingText = if (urlError) { { Text("Inserisci solo l'indirizzo HTTPS del server") } } else null,
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next)
                )
                OutlinedTextField(
                    value = token, onValueChange = { token = it },
                    label = { Text("Chiave API") },
                    placeholder = { Text(if (model.tokenPresent) "Vuoto per mantenere la chiave" else "Chiave di sincronizzazione") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                    visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    trailingIcon = {
                        IconButton(onClick = { showToken = !showToken }) {
                            Icon(
                                if (showToken) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (showToken) "Nascondi chiave" else "Mostra chiave"
                            )
                        }
                    }
                )
                Text("Certificato CA", style = MaterialTheme.typography.titleMedium)
                Text(
                    if (model.certificatePresent) "Importato" else "Non configurato",
                    color = if (model.certificatePresent) Mild else TextSecondary
                )
                OutlinedButton(onClick = onImportCertificate, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                    Text("Importa certificato CA")
                }
                Button(
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    onClick = {
                        when (model.saveSyncSettings(url, token)) {
                            SyncSaveResult.INVALID_URL -> urlError = true
                            SyncSaveResult.SAVED -> { token = ""; urlError = false }
                            SyncSaveResult.ERROR -> Unit
                        }
                    }
                ) { Text("Salva configurazione") }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}
