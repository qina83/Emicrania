package it.emicrania.diario.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import it.emicrania.diario.DiaryViewModel
import it.emicrania.diario.EpisodeForm
import it.emicrania.diario.EndTimeSelection
import it.emicrania.diario.MAX_SYMPTOMS_LENGTH
import it.emicrania.diario.NONE_MEDICATION
import it.emicrania.diario.TimeSelection
import java.util.Calendar

private const val STEP_COUNT = 5

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EpisodeWizardDialog(model: DiaryViewModel, onDismiss: () -> Unit) {
    val screenHeight = LocalConfiguration.current.screenHeightDp
    val maxDialogHeight = (screenHeight * 0.82f).toInt().coerceAtLeast(1).dp
    val form = model.form
    val editing = form.editingId != null
    val invalidEndTime = form.endTime < form.time
    var step by rememberSaveable(form.editingId) { mutableIntStateOf(0) }
    var newMedication by remember { mutableStateOf("") }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var saveRequested by rememberSaveable { mutableStateOf(false) }
    var deleteRequested by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(model.message) {
        when {
            saveRequested && model.message == "Episodio salvato." ||
                saveRequested && model.message == "Modifiche salvate." -> {
                saveRequested = false
                onDismiss()
            }
            saveRequested && model.message != null -> saveRequested = false
            deleteRequested && model.message == "Episodio eliminato solo dal telefono." -> {
                deleteRequested = false
                onDismiss()
            }
            deleteRequested && model.message != null -> deleteRequested = false
        }
    }

    BackHandler(enabled = step > 0) {
        step--
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth().heightIn(max = maxDialogHeight).imePadding(),
            color = Surface,
            shape = RoundedCornerShape(24.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (editing) "Modifica episodio" else "Nuovo episodio",
                            style = androidx.compose.material3.MaterialTheme.typography.titleLarge
                        )
                        Text("Passaggio ${step + 1} di $STEP_COUNT", color = TextSecondary)
                    }
                    IconButton(onClick = onDismiss, enabled = !model.saving) {
                        Icon(Icons.Rounded.Close, contentDescription = "Chiudi")
                    }
                }
                LinearProgressIndicator(
                    progress = { (step + 1f) / STEP_COUNT },
                    modifier = Modifier.fillMaxWidth()
                )
                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth()
                        .navigationBarsPadding()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    val heading = when (step) {
                        0 -> "Quando è avvenuto?" to "Indica l'inizio e la fine dell'episodio."
                        1 -> "Hai avuto aura?" to "Indica se l'episodio è stato accompagnato da aura."
                        2 -> "Quanto è stato intenso?" to "Puoi lasciare l'intensità non indicata."
                        3 -> "Altri sintomi" to "Aggiungi eventuali sintomi associati (facoltativo)."
                        else -> "Medicinali" to "Scegli il medicinale usato e indica se ha fatto effetto."
                    }
                    StepHeading(heading.first, heading.second)
                    when (step) {
                        0 -> {
                            DateRangeStep(form, model::updateForm)
                            if (invalidEndTime) {
                                Text("La fine non può precedere l'inizio dell'episodio.", color = Strong)
                            }
                        }
                        1 -> AuraStep(form, model::updateForm)
                        2 -> IntensityStep(form, model::updateForm)
                        3 -> SymptomsStep(form, model::updateForm)
                        else -> MedicationStep(
                            form = form,
                            medications = model.medications,
                            newMedication = newMedication,
                            onNewMedicationChange = { newMedication = it },
                            onAddMedication = {
                                val name = newMedication.trim()
                                if (model.addMedication(name)) {
                                    model.updateForm(form.copy(medication = name, effect = "pending"))
                                    newMedication = ""
                                }
                            },
                            onFormChange = model::updateForm
                        )
                    }
                    if (editing && step == STEP_COUNT - 1) {
                        TextButton(
                            onClick = { confirmDelete = true },
                            enabled = !model.saving,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Elimina episodio", color = TextPrimary) }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = { if (step == 0) onDismiss() else step-- },
                            enabled = !model.saving
                        ) { Text(if (step == 0) "Annulla" else "Indietro") }
                        if (step < STEP_COUNT - 1) {
                            Button(
                                onClick = { step++ },
                                enabled = !model.saving && (step != 0 || !invalidEndTime),
                                modifier = Modifier.weight(1f)
                            ) { Text("Avanti") }
                        } else {
                            Button(
                                onClick = {
                                    model.clearMessage()
                                    saveRequested = true
                                    model.saveEpisode()
                                },
                                enabled = !model.saving,
                                modifier = Modifier.weight(1f)
                            ) { Text(if (editing) "Salva modifiche" else "Salva episodio") }
                        }
                    }
                }
                if (confirmDelete) {
                    AlertDialog(
                        onDismissRequest = { confirmDelete = false },
                        title = { Text("Eliminare questo episodio?") },
                        text = {
                            Text(
                                "L'episodio sarà eliminato dall'archivio locale. L'operazione non può essere annullata."
                            )
                        },
                        confirmButton = {
                            TextButton(
                                enabled = !model.saving,
                                onClick = {
                                    confirmDelete = false
                                    model.clearMessage()
                                    deleteRequested = true
                                    model.deleteEpisode()
                                }
                            ) { Text("Elimina") }
                        },
                        dismissButton = {
                            TextButton(onClick = { confirmDelete = false }) { Text("Annulla") }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun StepHeading(title: String, description: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = androidx.compose.material3.MaterialTheme.typography.headlineSmall)
        Text(description, color = TextSecondary)
    }
}

@Composable
internal fun DateRangeStep(form: EpisodeForm, onFormChange: (EpisodeForm) -> Unit) {
    val context = LocalContext.current
    Text("Inizio", style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
    Button(
        onClick = {
            chooseDateAndTime(context, form.time) { time ->
                onFormChange(form.copy(time = time, timeSelection = TimeSelection.CUSTOM))
            }
        },
        modifier = Modifier.fillMaxWidth().semantics {
            contentDescription = "Inizio: ${formattedTime(form.time)}"
        }
    ) {
        Text(formattedTime(form.time))
    }
    Text("Fine", style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
    Button(
        onClick = {
            chooseDateAndTime(context, form.endTime) { time ->
                onFormChange(form.copy(endTime = time, endTimeSelection = EndTimeSelection.CUSTOM))
            }
        },
        modifier = Modifier.fillMaxWidth().semantics {
            contentDescription = "Fine: ${formattedTime(form.endTime)}"
        }
    ) {
        Text(formattedTime(form.endTime))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AuraStep(form: EpisodeForm, onFormChange: (EpisodeForm) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(false to "Senza aura", true to "Con aura").forEach { (hasAura, label) ->
            FilterChip(
                selected = form.aura == hasAura,
                onClick = { onFormChange(form.copy(aura = hasAura)) },
                label = { Text(label) }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IntensityStep(form: EpisodeForm, onFormChange: (EpisodeForm) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(1 to "Lieve", 2 to "Moderata", 3 to "Forte").forEach { (value, label) ->
            val color = when (value) {
                1 -> Mild
                2 -> Moderate
                else -> Strong
            }
            FilterChip(
                selected = form.intensity == value,
                onClick = { onFormChange(form.copy(intensity = value)) },
                label = { Text(label) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = color,
                    selectedLabelColor = Violet
                )
            )
        }
        FilterChip(
            selected = form.intensity == null,
            onClick = { onFormChange(form.copy(intensity = null)) },
            label = { Text("Non indicata") }
        )
    }
}

@Composable
private fun SymptomsStep(form: EpisodeForm, onFormChange: (EpisodeForm) -> Unit) {
    OutlinedTextField(
        value = form.associatedSymptoms,
        onValueChange = { onFormChange(form.copy(associatedSymptoms = it.take(MAX_SYMPTOMS_LENGTH))) },
        label = { Text("Descrivi i sintomi") },
        supportingText = { Text("${form.associatedSymptoms.length}/$MAX_SYMPTOMS_LENGTH caratteri") },
        minLines = 5,
        maxLines = 8,
        modifier = Modifier.fillMaxWidth()
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MedicationStep(
    form: EpisodeForm,
    medications: List<String>,
    newMedication: String,
    onNewMedicationChange: (String) -> Unit,
    onAddMedication: () -> Unit,
    onFormChange: (EpisodeForm) -> Unit
) {
    val availableMedications = (listOf(NONE_MEDICATION) + medications +
        listOfNotNull(form.medication.takeIf { it != NONE_MEDICATION && it !in medications }))
        .distinct()
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        availableMedications.forEach { medication ->
            FilterChip(
                selected = form.medication == medication,
                onClick = {
                    onFormChange(
                        form.copy(
                            medication = medication,
                            effect = if (medication == NONE_MEDICATION) "pending" else form.effect
                                .takeUnless { it == "not_applicable" } ?: "pending"
                        )
                    )
                },
                label = { Text(medication) }
            )
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = newMedication,
            onValueChange = onNewMedicationChange,
            label = { Text("Aggiungi un medicinale") },
            singleLine = true,
            modifier = Modifier.weight(1f)
        )
        IconButton(
            onClick = onAddMedication,
            enabled = newMedication.isNotBlank(),
            modifier = Modifier.size(48.dp)
        ) {
            Icon(Icons.Rounded.Add, contentDescription = "Aggiungi medicinale")
        }
    }
    if (form.medication != NONE_MEDICATION) {
        Text("Il medicinale ha fatto effetto?", style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("pending" to "Da valutare", "yes" to "Sì", "no" to "No").forEach { (value, label) ->
                FilterChip(
                    selected = form.effect == value,
                    onClick = { onFormChange(form.copy(effect = value)) },
                    label = { Text(label) }
                )
            }
        }
    }
}

private fun chooseDateAndTime(context: Context, initialTime: Long, onSelected: (Long) -> Unit) {
    val calendar = Calendar.getInstance().apply { timeInMillis = initialTime }
    DatePickerDialog(
        context,
        { _, year, month, day ->
            TimePickerDialog(
                context,
                { _, hour, minute ->
                    calendar.set(year, month, day, hour, minute, 0)
                    calendar.set(Calendar.MILLISECOND, 0)
                    onSelected(calendar.timeInMillis)
                },
                calendar.get(Calendar.HOUR_OF_DAY),
                calendar.get(Calendar.MINUTE),
                true
            ).show()
        },
        calendar.get(Calendar.YEAR),
        calendar.get(Calendar.MONTH),
        calendar.get(Calendar.DAY_OF_MONTH)
    ).show()
}
