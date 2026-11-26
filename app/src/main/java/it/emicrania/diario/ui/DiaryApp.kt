package it.emicrania.diario.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.EventNote
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Medication
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import it.emicrania.diario.DiaryViewModel
import kotlinx.coroutines.launch

private enum class Destination { DIARY, MEDICATIONS, SYNC }
private enum class DiaryTab { FORM, HISTORY }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiaryApp(model: DiaryViewModel, onImportCertificate: () -> Unit) {
    var destination by rememberSaveable { mutableStateOf(Destination.DIARY) }
    var tab by rememberSaveable { mutableStateOf(DiaryTab.FORM) }
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val screenState = rememberSaveableStateHolder()
    val message = model.message
    LaunchedEffect(message) {
        if (message != null) {
            snackbar.showSnackbar(message)
            model.clearMessage()
        }
    }
    BackHandler(enabled = drawer.isOpen || destination != Destination.DIARY || tab == DiaryTab.HISTORY) {
        when {
            drawer.isOpen -> scope.launch { drawer.close() }
            destination != Destination.DIARY -> destination = Destination.DIARY
            else -> tab = DiaryTab.FORM
        }
    }
    ModalNavigationDrawer(
        drawerState = drawer,
        drawerContent = {
            ModalDrawerSheet(drawerContainerColor = Surface) {
                Text("Diario emicrania", modifier = Modifier.paddingSheet(), style = MaterialTheme.typography.titleLarge)
                Text("Archivio locale offline", modifier = Modifier.paddingSheetSubtitle(), color = TextSecondary)
                listOf(
                    Triple(Destination.DIARY, "Diario", Icons.AutoMirrored.Rounded.EventNote),
                    Triple(Destination.MEDICATIONS, "Farmaci", Icons.Rounded.Medication),
                    Triple(Destination.SYNC, "Comunicazione e sincronizzazione", Icons.Rounded.Sync)
                ).forEach { (item, title, icon) ->
                    NavigationDrawerItem(
                        label = { Text(title) },
                        icon = { Icon(icon, contentDescription = null) },
                        selected = destination == item,
                        onClick = {
                            destination = item
                            scope.launch { drawer.close() }
                        },
                        modifier = Modifier.paddingDrawerItem()
                    )
                }
            }
        }
    ) {
        Scaffold(
            containerColor = Background,
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                TopAppBar(
                    title = {
                        Text(when (destination) {
                            Destination.DIARY -> "Diario emicrania"
                            Destination.MEDICATIONS -> "Farmaci"
                            Destination.SYNC -> "Sincronizzazione"
                        })
                    },
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawer.open() } }) {
                            Icon(Icons.Rounded.Menu, contentDescription = "Apri menu")
                        }
                    },
                    actions = {
                        if (destination == Destination.DIARY) {
                            IconButton(onClick = { destination = Destination.SYNC }) {
                                Icon(
                                    Icons.Rounded.CloudQueue,
                                    contentDescription = when {
                                        model.loading -> "Stato sincronizzazione in caricamento"
                                        model.archiveError -> "Archivio locale non disponibile"
                                        else -> "Stato sincronizzazione: ${model.pending} da inviare"
                                    },
                                    tint = if (model.archiveError) Strong else if (model.pending > 0) Moderate else TextSecondary
                                )
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Background)
                )
            },
            bottomBar = {
                if (destination == Destination.DIARY) {
                    NavigationBar(containerColor = Surface) {
                        val colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Sage,
                            selectedTextColor = Sage,
                            indicatorColor = Sage.copy(alpha = .18f),
                            unselectedIconColor = TextSecondary,
                            unselectedTextColor = TextSecondary
                        )
                        NavigationBarItem(
                            selected = tab == DiaryTab.FORM,
                            onClick = { tab = DiaryTab.FORM },
                            icon = { Icon(Icons.Rounded.AddCircleOutline, null) },
                            label = { Text("Nuovo episodio") },
                            colors = colors
                        )
                        NavigationBarItem(
                            selected = tab == DiaryTab.HISTORY,
                            onClick = { tab = DiaryTab.HISTORY },
                            icon = { Icon(Icons.Rounded.History, null) },
                            label = { Text("Storico") },
                            colors = colors
                        )
                    }
                }
            }
        ) { padding ->
            val screenKey = if (destination == Destination.DIARY) "diary-$tab" else destination.name
            screenState.SaveableStateProvider(screenKey) {
                when (destination) {
                    Destination.DIARY -> if (tab == DiaryTab.FORM) {
                        DiaryFormScreen(
                            model, padding,
                            onHistory = { tab = DiaryTab.HISTORY },
                            onMedications = { destination = Destination.MEDICATIONS }
                        )
                    } else {
                        HistoryScreen(model, padding, onEdit = { episode ->
                            model.edit(episode)
                            tab = DiaryTab.FORM
                        })
                    }
                    Destination.MEDICATIONS -> MedicationsScreen(model, padding)
                    Destination.SYNC -> SyncScreen(model, padding, onImportCertificate)
                }
            }
        }
    }
}

private fun Modifier.paddingSheet() = this.then(Modifier.paddingValues(PaddingValues(start = 24.dp, top = 24.dp, end = 24.dp)))
private fun Modifier.paddingSheetSubtitle() = this.then(Modifier.paddingValues(PaddingValues(start = 24.dp, bottom = 20.dp, end = 24.dp)))
private fun Modifier.paddingDrawerItem() = this.then(Modifier.paddingValues(PaddingValues(horizontal = 12.dp, vertical = 4.dp)))
private fun Modifier.paddingValues(values: PaddingValues): Modifier = this.padding(values)
