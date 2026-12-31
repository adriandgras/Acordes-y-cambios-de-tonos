package com.example.ui.settings

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Label
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.TextSnippet
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.backup.BackupImportPreview
import com.example.data.backup.BackupManager
import com.example.data.backup.ImportMode
import com.example.data.backup.PlainTextLibraryIO
import com.example.data.local.AppSettings
import com.example.data.local.ThemeMode
import com.example.ui.components.OfflineModeBanner
import com.example.ui.components.SignOutConfirmationDialog
import com.example.ui.components.TagManagerDialog

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    settings: AppSettings,
    userEmail: String?,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetDynamicColor: (Boolean) -> Unit,
    onOpenEvents: () -> Unit,
    onRequestSignIn: () -> Unit,
    onConfirmSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val songs by viewModel.songs.collectAsStateWithLifecycle()
    val tags by viewModel.tags.collectAsStateWithLifecycle()
    val events by viewModel.events.collectAsStateWithLifecycle()
    val importPreview by viewModel.importPreview.collectAsStateWithLifecycle()
    val importError by viewModel.importError.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var showThemeDialog by remember { mutableStateOf(false) }
    var showTagManager by remember { mutableStateOf(false) }
    var showSignOutConfirm by remember { mutableStateOf(false) }
    var showReplaceConfirm by remember { mutableStateOf(false) }

    val dynamicColorSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            viewModel.exportBackupToUri(context, uri)
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.prepareImportFromUri(context, uri)
        }
    }

    val importPlainTextLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importPlainTextSongsFromUris(context, uris)
        }
    }

    val exportMarkdownLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/markdown")
    ) { uri ->
        if (uri != null) {
            viewModel.exportAllMarkdownToUri(context, uri)
        }
    }

    val exportZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) {
            viewModel.exportLibraryZipToUri(context, uri)
        }
    }

    val importZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importLibraryZipFromUri(context, uri)
        }
    }

    LaunchedEffect(statusMessage) {
        statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Ajustes",
                        style = MaterialTheme.typography.headlineSmall
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (viewModel.isOffline) {
                    OfflineModeBanner()
                }

                // Section: Apariencia
                SettingsSectionCard(title = "Apariencia") {
                    ListItem(
                        headlineContent = { Text("Tema") },
                        supportingContent = { Text(settings.themeMode.labelEs) },
                        leadingContent = {
                            Icon(Icons.Rounded.Palette, contentDescription = null)
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier
                            .clickable { showThemeDialog = true }
                            .testTag("settings_theme_item")
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    ListItem(
                        headlineContent = { Text("Color dinámico (Material You)") },
                        supportingContent = {
                            Text(
                                if (dynamicColorSupported) {
                                    "Adapta los colores al fondo de pantalla"
                                } else {
                                    "Disponible en Android 12 o superior"
                                }
                            )
                        },
                        leadingContent = {
                            Icon(Icons.Rounded.ColorLens, contentDescription = null)
                        },
                        trailingContent = {
                            Switch(
                                checked = settings.dynamicColor && dynamicColorSupported,
                                onCheckedChange = onSetDynamicColor,
                                enabled = dynamicColorSupported,
                                modifier = Modifier.testTag("settings_dynamic_color_switch")
                            )
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                }

                // Section: Etiquetas
                SettingsSectionCard(title = "Etiquetas") {
                    ListItem(
                        headlineContent = { Text("Gestionar etiquetas") },
                        supportingContent = {
                            val customCount = tags.count { !it.systemTag }
                            Text("Favoritos + $customCount ${if (customCount == 1) "personalizada" else "personalizadas"}")
                        },
                        leadingContent = {
                            Icon(Icons.Rounded.Label, contentDescription = null)
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier
                            .clickable { showTagManager = true }
                            .testTag("settings_manage_tags_item")
                    )
                }

                // Section: Eventos
                SettingsSectionCard(title = "Eventos") {
                    ListItem(
                        headlineContent = { Text("Gestionar eventos") },
                        supportingContent = {
                            val count = events.size
                            val summary = if (count == 0) {
                                "Canciones y tonos independientes del cancionero"
                            } else {
                                "$count ${if (count == 1) "evento guardado" else "eventos guardados"} · Tonos independientes"
                            }
                            Text(summary)
                        },
                        leadingContent = {
                            Icon(Icons.Rounded.Event, contentDescription = null)
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier
                            .clickable(onClick = onOpenEvents)
                            .testTag("settings_manage_events_item")
                    )
                }

                // Section: Datos
                SettingsSectionCard(title = "Datos") {
                    ListItem(
                        headlineContent = { Text("Exportar repertorio en carpetas (.zip de .md)") },
                        supportingContent = {
                            Text("Un archivo .md por canción organizado en carpetas")
                        },
                        leadingContent = {
                            Icon(Icons.Rounded.FolderZip, contentDescription = null)
                        },
                        trailingContent = {
                            if (isBusy) CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier
                            .clickable(enabled = !isBusy && songs.isNotEmpty()) {
                                exportZipLauncher.launch(PlainTextLibraryIO.suggestedZipFilename())
                            }
                            .testTag("settings_export_zip_item")
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    ListItem(
                        headlineContent = { Text("Exportar todo en un archivo (.md)") },
                        supportingContent = { Text("Todas las canciones en texto plano separadas por ---") },
                        leadingContent = {
                            Icon(Icons.Rounded.TextSnippet, contentDescription = null)
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier
                            .clickable(enabled = !isBusy && songs.isNotEmpty()) {
                                exportMarkdownLauncher.launch(PlainTextLibraryIO.suggestedMarkdownFilename())
                            }
                            .testTag("settings_export_markdown_item")
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    ListItem(
                        headlineContent = { Text("Importar carpeta de canciones (.zip)") },
                        supportingContent = { Text("Crea carpetas automáticamente desde los subdirectorios") },
                        leadingContent = {
                            Icon(Icons.Rounded.FolderZip, contentDescription = null)
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier
                            .clickable(enabled = !isBusy) {
                                importZipLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
                            }
                            .testTag("settings_import_zip_item")
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    ListItem(
                        headlineContent = { Text("Importar canciones en texto plano (.md / .txt)") },
                        supportingContent = { Text("Uno o varios archivos; también admite múltiples canciones por archivo") },
                        leadingContent = {
                            Icon(Icons.Rounded.UploadFile, contentDescription = null)
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier
                            .clickable(enabled = !isBusy) {
                                importPlainTextLauncher.launch(arrayOf("text/markdown", "text/plain", "*/*"))
                            }
                            .testTag("settings_import_plaintext_item")
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    ListItem(
                        headlineContent = { Text("Exportar copia de seguridad (JSON)") },
                        supportingContent = {
                            Text("${songs.size} canciones · ${tags.size} carpetas")
                        },
                        leadingContent = {
                            Icon(Icons.Rounded.Download, contentDescription = null)
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier
                            .clickable(enabled = !isBusy) {
                                exportLauncher.launch(BackupManager.suggestedFilename())
                            }
                            .testTag("settings_export_item")
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    ListItem(
                        headlineContent = { Text("Importar copia de seguridad (JSON)") },
                        supportingContent = { Text("Valida, previsualiza y elige fusionar o reemplazar") },
                        leadingContent = {
                            Icon(Icons.Rounded.Upload, contentDescription = null)
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier
                            .clickable(enabled = !isBusy) {
                                importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                            }
                            .testTag("settings_import_item")
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    ListItem(
                        headlineContent = {
                            Text(if (viewModel.isOffline) "Almacenamiento local" else "Almacenamiento en la nube")
                        },
                        supportingContent = {
                            Text(
                                if (viewModel.isOffline) {
                                    "Modo offline activo. Inicia sesión para sincronizar."
                                } else {
                                    "Sincronizado con Firebase Firestore."
                                }
                            )
                        },
                        leadingContent = {
                            Icon(
                                imageVector = if (viewModel.isOffline) Icons.Rounded.CloudOff else Icons.Rounded.CloudDone,
                                contentDescription = null
                            )
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                }

                // Section: Cuenta
                SettingsSectionCard(title = "Cuenta") {
                    ListItem(
                        headlineContent = {
                            Text(if (viewModel.isOffline) "Sin sesión iniciada" else "Cuenta Google")
                        },
                        supportingContent = {
                            Text(userEmail ?: "Modo offline")
                        },
                        leadingContent = {
                            Icon(Icons.Rounded.AccountCircle, contentDescription = null)
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    if (viewModel.isOffline) {
                        ListItem(
                            headlineContent = {
                                Text(
                                    text = "Iniciar sesión con Google",
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            },
                            supportingContent = { Text("Podrás migrar tus canciones locales a la nube") },
                            leadingContent = {
                                Icon(
                                    Icons.AutoMirrored.Rounded.Login,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            modifier = Modifier
                                .clickable(onClick = onRequestSignIn)
                                .testTag("settings_sign_in_item")
                        )
                    } else {
                        ListItem(
                            headlineContent = {
                                Text(
                                    text = "Cerrar sesión",
                                    color = MaterialTheme.colorScheme.error,
                                    fontWeight = FontWeight.SemiBold
                                )
                            },
                            supportingContent = { Text("Pedirá confirmación antes de salir") },
                            leadingContent = {
                                Icon(
                                    Icons.AutoMirrored.Rounded.Logout,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error
                                )
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            modifier = Modifier
                                .clickable { showSignOutConfirm = true }
                                .testTag("settings_sign_out_item")
                        )
                    }
                }

                // Section: Acerca de
                SettingsSectionCard(title = "Acerca de") {
                    ListItem(
                        headlineContent = { Text("Acordes Alabanza") },
                        supportingContent = {
                            Text("Versión 1.0 · Cancionero y transpositor por compases para agrupaciones de alabanza.")
                        },
                        leadingContent = {
                            Icon(Icons.Rounded.Info, contentDescription = null)
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    if (showThemeDialog) {
        AlertDialog(
            onDismissRequest = { showThemeDialog = false },
            title = { Text("Seleccionar tema") },
            text = {
                Column {
                    ThemeMode.entries.forEach { mode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSetThemeMode(mode)
                                    showThemeDialog = false
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = settings.themeMode == mode,
                                onClick = {
                                    onSetThemeMode(mode)
                                    showThemeDialog = false
                                }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(mode.labelEs, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showThemeDialog = false }) {
                    Text("Cerrar")
                }
            }
        )
    }

    if (showTagManager) {
        TagManagerDialog(
            tags = tags,
            onCreateTag = viewModel::createTag,
            onUpdateTag = viewModel::updateTag,
            onDeleteTag = viewModel::deleteTag,
            onReorderTags = viewModel::reorderTags,
            onDismiss = { showTagManager = false }
        )
    }

    if (showSignOutConfirm) {
        SignOutConfirmationDialog(
            onConfirm = {
                showSignOutConfirm = false
                onConfirmSignOut()
            },
            onDismiss = { showSignOutConfirm = false }
        )
    }

    importPreview?.let { preview ->
        ImportPreviewDialog(
            preview = preview,
            onMerge = { viewModel.confirmImport(ImportMode.MERGE) },
            onRequestReplace = { showReplaceConfirm = true },
            onDismiss = viewModel::dismissImportPreview
        )
    }

    if (showReplaceConfirm && importPreview != null) {
        AlertDialog(
            onDismissRequest = { showReplaceConfirm = false },
            title = { Text("¿Reemplazar todos los datos?") },
            text = {
                Text(
                    "Se borrarán tus canciones y etiquetas actuales (${songs.size} canciones) y se cargarán ${importPreview!!.payload.songs.size} canciones del archivo."
                )
            },
            dismissButton = {
                TextButton(onClick = { showReplaceConfirm = false }) { Text("Cancelar") }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showReplaceConfirm = false
                        viewModel.confirmImport(ImportMode.REPLACE)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("Reemplazar")
                }
            }
        )
    }

    importError?.let { errorMsg ->
        AlertDialog(
            onDismissRequest = viewModel::dismissImportError,
            title = { Text("No se pudo importar") },
            text = { Text(errorMsg) },
            confirmButton = {
                Button(onClick = viewModel::dismissImportError) { Text("Entendido") }
            }
        )
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                content()
            }
        }
    }
}

@Composable
private fun ImportPreviewDialog(
    preview: BackupImportPreview,
    onMerge: () -> Unit,
    onRequestReplace: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Vista previa de importación") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Copia válida (versión ${preview.payload.version})",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                HorizontalDivider()
                Text(
                    text = "Canciones en el archivo: ${preview.payload.songs.size}\n• Nuevas: ${preview.newSongsCount}\n• Duplicadas (mismo título y autor): ${preview.duplicateSongsCount}",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "Etiquetas en el archivo: ${preview.payload.tags.size}\n• Nuevas: ${preview.newTagsCount}\n• Ya existentes: ${preview.duplicateTagsCount}",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "¿Cómo deseas importar estos datos?",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(2.dp))
                Button(
                    onClick = onMerge,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("confirm_merge_import_button")
                ) {
                    Text("Fusionar (sin duplicados)")
                }
                OutlinedButton(
                    onClick = onRequestReplace,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("request_replace_import_button")
                ) {
                    Text("Reemplazar todo", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}
