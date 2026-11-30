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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import it.emicrania.diario.DiaryViewModel

@Composable
fun MedicationsScreen(model: DiaryViewModel, padding: PaddingValues) {
    var name by remember { mutableStateOf("") }
    var removing by remember { mutableStateOf<String?>(null) }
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
                        Icon(Icons.Rounded.Medication, null, tint = Lavender, modifier = Modifier.padding(top = 12.dp).size(24.dp))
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
