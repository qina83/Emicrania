package it.emicrania.diario.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.emicrania.diario.DiaryViewModel
import it.emicrania.diario.NONE_MEDICATION
import it.emicrania.diario.MAX_SYMPTOMS_LENGTH
import it.emicrania.diario.TimeSelection
import it.emicrania.diario.data.Episode
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Calendar
import java.util.Locale

private fun formattedTime(time: Long): String =
    DateTimeFormatter.ofPattern("EEE d MMM yyyy, HH:mm", Locale.getDefault())
        .format(Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()))

@Composable
fun AppCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = Surface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, Border)
    ) { content() }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiaryFormScreen(model: DiaryViewModel, padding: PaddingValues, onHistory: () -> Unit, onMedications: () -> Unit) {
    val form = model.form
    val context = LocalContext.current
    val scroll = rememberScrollState()
    var confirmDelete by rememberSaveable(form.editingId) { mutableStateOf(false) }
    if (confirmDelete && form.editingId != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Eliminare questo episodio?") },
            text = {
                Text(
                    "L'episodio del ${formattedTime(form.time)} sarà eliminato solo dal telefono. " +
                        "Eventuali copie già presenti sul server resteranno invariate. " +
                        "Una sincronizzazione già in corso potrebbe ancora inviarlo. " +
                        "L'operazione non può essere annullata."
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !model.saving,
                    onClick = { confirmDelete = false; model.deleteEpisode() }
                ) { Text("Elimina dal telefono", color = Strong) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Annulla") }
            }
        )
    }
    LaunchedEffect(form.editingId) {
        if (form.editingId != null) scroll.animateScrollTo(0)
    }
    Column(
        modifier = Modifier.padding(padding).imePadding().verticalScroll(scroll).padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (form.editingId != null) {
            AppCard {
                Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Stai modificando un episodio", modifier = Modifier.weight(1f), color = Lavender)
                    TextButton(onClick = model::clearForm, enabled = !model.saving) { Text("Annulla") }
                }
            }
        }
        Text(if (form.editingId == null) "Registra un episodio" else "Modifica episodio", style = MaterialTheme.typography.headlineSmall)
        AppCard {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                FieldLabel("Quando")
                val timeChipColors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = Sage,
                    selectedLabelColor = Background,
                    selectedLeadingIconColor = Background
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = form.timeSelection == TimeSelection.NOW, enabled = !model.saving,
                        onClick = {
                            model.updateForm(form.copy(time = System.currentTimeMillis(), timeSelection = TimeSelection.NOW))
                        },
                        label = { Text("Adesso") },
                        colors = timeChipColors,
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = form.timeSelection == TimeSelection.HOUR_AGO, enabled = !model.saving,
                        onClick = {
                            model.updateForm(form.copy(time = System.currentTimeMillis() - 3_600_000, timeSelection = TimeSelection.HOUR_AGO))
                        },
                        label = { Text("1 ora fa") },
                        colors = timeChipColors,
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = form.timeSelection == TimeSelection.CUSTOM,
                        enabled = !model.saving,
                        colors = timeChipColors,
                        modifier = Modifier.semantics { contentDescription = "Scegli data e ora" },
                        onClick = {
                            val calendar = Calendar.getInstance().apply { timeInMillis = form.time }
                            DatePickerDialog(context, { _, year, month, day ->
                                TimePickerDialog(context, { _, hour, minute ->
                                    calendar.set(year, month, day, hour, minute, 0)
                                    calendar.set(Calendar.MILLISECOND, 0)
                                    model.updateForm(model.form.copy(time = calendar.timeInMillis, timeSelection = TimeSelection.CUSTOM))
                                }, calendar.get(Calendar.HOUR_OF_DAY), calendar.get(Calendar.MINUTE), true).show()
                            }, calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH), calendar.get(Calendar.DAY_OF_MONTH)).show()
                        },
                        label = { Icon(Icons.Rounded.CalendarToday, null, modifier = Modifier.size(18.dp)) }
                    )
                }
                Text(
                    if (form.timeSelection == TimeSelection.NOW) "Ora del salvataggio"
                    else formattedTime(form.time),
                    color = TextSecondary,
                    style = MaterialTheme.typography.bodyMedium
                )
                FieldLabel("Aura")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(false to "Senza aura", true to "Con aura").forEach { (value, title) ->
                        FilterChip(
                            selected = form.aura == value,
                            enabled = !model.saving,
                            onClick = { model.updateForm(form.copy(aura = value)) },
                            label = { Text(title) }
                        )
                    }
                }
                FieldLabel("Intensità")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1 to "Lieve", 2 to "Moderata", 3 to "Forte").forEach { (value, title) ->
                        val color = when (value) {
                            1 -> Mild
                            2 -> Moderate
                            else -> Strong
                        }
                        FilterChip(
                            selected = form.intensity == value,
                            enabled = !model.saving,
                            onClick = { model.updateForm(form.copy(intensity = value)) },
                            label = { Text("$value · $title") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = color, selectedLabelColor = Background
                            )
                        )
                    }
                }
                if (form.intensity == null) {
                    Text("Intensità non registrata per questo episodio.", color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
                }
                OutlinedTextField(
                    value = form.associatedSymptoms,
                    onValueChange = { model.updateForm(form.copy(associatedSymptoms = it)) },
                    label = { Text("Altri sintomi associati") },
                    placeholder = { Text("Descrivi eventuali altri sintomi") },
                    supportingText = {
                        Text("Facoltativo · ${form.associatedSymptoms.length}/$MAX_SYMPTOMS_LENGTH caratteri")
                    },
                    isError = form.associatedSymptoms.length > MAX_SYMPTOMS_LENGTH,
                    enabled = !model.saving,
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                FieldLabel("Farmaco")
                val names = (listOf(NONE_MEDICATION) + model.medications +
                    listOfNotNull(form.medication.takeIf { it != NONE_MEDICATION && it !in model.medications }))
                    .distinctBy { it.lowercase(Locale.ROOT) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    names.forEach { name ->
                        FilterChip(
                            selected = form.medication == name,
                            enabled = !model.saving,
                            onClick = { model.updateForm(form.copy(medication = name, effect = "pending")) },
                            label = { Text(name) }
                        )
                    }
                }
                if (model.medications.isEmpty()) {
                    TextButton(onClick = onMedications) { Text("Configura i tuoi farmaci →") }
                }
                FieldLabel("Il farmaco ha fatto effetto?")
                if (form.medication == NONE_MEDICATION) {
                    Text("Seleziona un farmaco per indicare l'effetto.", color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("pending" to "Da valutare", "yes" to "Sì", "no" to "No").forEach { (value, title) ->
                            FilterChip(
                                selected = form.effect == value, enabled = !model.saving,
                                onClick = { model.updateForm(form.copy(effect = value)) },
                                label = { Text(title) }
                            )
                        }
                    }
                }
                Button(onClick = model::saveEpisode, enabled = !model.saving, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    Text(if (form.editingId == null) "Registra episodio" else "Salva modifiche")
                }
                if (form.editingId != null) {
                    TextButton(
                        onClick = { confirmDelete = true },
                        enabled = !model.saving,
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) { Text("Elimina episodio", color = Strong) }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Ultimi episodi", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 12.dp))
            TextButton(onClick = onHistory) { Text("Vedi tutti") }
        }
        if (model.loading) Text("Caricamento…", color = TextSecondary)
        else if (model.archiveError) Text("Archivio locale non disponibile.", color = Strong)
        else if (model.episodes.isEmpty()) EmptyState("Nessun episodio registrato.")
        else model.episodes.take(3).forEach { EpisodeCard(it) { model.edit(it) } }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(text, color = TextSecondary, style = MaterialTheme.typography.labelMedium)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EpisodeCard(episode: Episode, onClick: () -> Unit) {
    AppCard(Modifier.clickable(onClickLabel = "Modifica episodio", onClick = onClick)) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            androidx.compose.foundation.layout.Box(
                Modifier.width(4.dp).fillMaxHeight().background(if (episode.aura) Lavender else Sage)
            )
            Column(Modifier.weight(1f).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        formattedTime(Instant.parse(episode.occurredAt).toEpochMilli()),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium
                    )
                    val pending = episode.revision > episode.syncedRevision
                    Icon(
                        if (pending) Icons.Rounded.CloudUpload else Icons.Rounded.CloudDone,
                        contentDescription = if (pending) "Da inviare" else "Sincronizzato",
                        tint = if (pending) Moderate else Mild,
                        modifier = Modifier.size(20.dp)
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Badge(if (episode.aura) "Con aura" else "Senza aura", if (episode.aura) Lavender else TextSecondary)
                    episode.intensity?.let { intensity ->
                        Badge(
                            "Intensità: $intensity/3",
                            when (intensity) { 1 -> Mild; 2 -> Moderate; else -> Strong }
                        )
                    }
                    Badge(episode.medicationName, TextPrimary)
                    when (episode.effect) {
                        "yes" -> Badge("Effetto: sì", Mild)
                        "no" -> Badge("Effetto: no", Strong)
                        "pending" -> Badge("Da valutare", Moderate)
                    }
                }
                if (episode.associatedSymptoms.isNotEmpty()) {
                    Text(
                        "Altri sintomi associati: ${episode.associatedSymptoms}",
                        style = MaterialTheme.typography.bodyMedium, color = TextSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun Badge(text: String, color: androidx.compose.ui.graphics.Color) {
    Text(
        text, color = color, fontSize = 12.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.background(SurfaceHigh, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 5.dp)
    )
}

@Composable
fun EmptyState(text: String) {
    AppCard { Text(text, Modifier.padding(16.dp), color = TextSecondary) }
}

@Composable
fun HistoryScreen(model: DiaryViewModel, padding: PaddingValues, onEdit: (Episode) -> Unit) {
    var filter by rememberSaveable { mutableStateOf(HistoryFilter.ALL) }
    val records = model.episodes
    val filtered = filterHistory(records, filter)
    val groups = filtered.groupBy {
        YearMonth.from(Instant.parse(it.occurredAt).atZone(ZoneId.systemDefault()))
    }
    LazyColumn(
        modifier = Modifier.padding(padding),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { Text("Storico completo", style = MaterialTheme.typography.headlineSmall) }
        if (!model.loading && !model.archiveError) {
            item {
                val summary = summarizeHistory(records, Instant.now())
                AppCard {
                    Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Metric("Ultimi 30 gg", summary.last30Days, Modifier.weight(1f))
                        Metric("Con aura", summary.withAura, Modifier.weight(1f))
                        Metric("Da valutare", summary.pendingEffect, Modifier.weight(1f))
                    }
                }
            }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(HistoryFilter.entries) { choice ->
                        FilterChip(selected = filter == choice, onClick = { filter = choice }, label = { Text(choice.label) })
                    }
                }
            }
        }
        when {
            model.loading -> item { Text("Caricamento…", color = TextSecondary) }
            model.archiveError -> item { Text("Archivio locale non disponibile.", color = Strong) }
            filtered.isEmpty() -> item { EmptyState(if (records.isEmpty()) "Nessun episodio registrato." else "Nessun episodio per questo filtro.") }
            else -> groups.forEach { (month, episodes) ->
                item(key = "month-$month") {
                    Text(
                        month.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())),
                        modifier = Modifier.padding(top = 8.dp), color = TextSecondary,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
                items(episodes, key = { it.id }) { episode -> EpisodeCard(episode) { onEdit(episode) } }
            }
        }
    }
}

@Composable
private fun Metric(label: String, count: Int, modifier: Modifier) {
    Column(modifier.padding(end = 4.dp)) {
        Text(count.toString(), style = MaterialTheme.typography.titleLarge, color = Sage)
        Text(label, style = MaterialTheme.typography.labelMedium, color = TextSecondary)
    }
}
