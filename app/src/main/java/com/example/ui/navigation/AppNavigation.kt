package com.example.ui.navigation

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.R
import com.example.auth.AuthScreen
import com.example.auth.signOut
import com.example.data.backup.BackupPayload
import com.example.data.backup.ImportMode
import com.example.data.local.AppPreferences
import com.example.data.local.AppSettings
import com.example.data.local.LocalRepertoireStore
import com.example.data.local.ThemeMode
import com.example.data.repository.FirestoreRepertoireRepository
import com.example.data.repository.OfflineRepertoireRepository
import com.example.data.repository.RepertoireRepository
import com.example.ui.detail.SongDetailScreen
import com.example.ui.detail.SongDetailViewModel
import com.example.ui.editor.SongEditorScreen
import com.example.ui.editor.SongEditorViewModel
import com.example.ui.library.SongLibraryScreen
import com.example.ui.library.SongLibraryViewModel
import com.example.ui.quick.QuickTransposeScreen
import com.example.ui.settings.SettingsScreen
import com.example.ui.settings.SettingsViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

const val ROUTE_LIBRARY = "library"
const val ROUTE_QUICK_TRANSPOSE = "quick_transpose"
const val ROUTE_SETTINGS = "settings"
const val ROUTE_SONG_DETAIL = "song_detail/{songId}"
const val ROUTE_SONG_EDITOR = "song_editor?songId={songId}"

@Composable
fun AppNavigation(
    preferences: AppPreferences,
    localStore: LocalRepertoireStore,
    settings: AppSettings,
    auth: FirebaseAuth = Firebase.auth
) {
    var currentUser by remember { mutableStateOf(auth.currentUser) }
    var forceShowAuth by remember { mutableStateOf(false) }

    DisposableEffect(auth) {
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            currentUser = firebaseAuth.currentUser
            if (firebaseAuth.currentUser != null) {
                forceShowAuth = false
                preferences.setOfflineMode(false)
            }
        }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    when {
        forceShowAuth || (user == null && !settings.offlineMode) -> {
            AuthScreen(
                onAuthSuccess = {
                    currentUser = auth.currentUser
                    forceShowAuth = false
                    preferences.setOfflineMode(false)
                },
                onContinueOffline = {
                    preferences.setOfflineMode(true)
                    forceShowAuth = false
                }
            )
        }

        user != null -> {
            val uid = user.uid
            key("cloud_$uid") {
                val context = LocalContext.current
                val repo = remember(uid) { FirestoreRepertoireRepository.create(context, uid) }
                val scope = rememberCoroutineScope()
                var showMigrateDialog by remember(uid) { mutableStateOf(false) }
                var isMigrating by remember(uid) { mutableStateOf(false) }

                LaunchedEffect(uid) {
                    if (localStore.hasLocalData()) {
                        showMigrateDialog = true
                    }
                }

                RepertoireNavShell(
                    sessionKey = "cloud_$uid",
                    repository = repo,
                    settings = settings,
                    userEmail = user.email,
                    onSetThemeMode = preferences::setThemeMode,
                    onSetDynamicColor = preferences::setDynamicColor,
                    onRequestSignIn = { forceShowAuth = true },
                    onSignOut = {
                        preferences.setOfflineMode(false)
                        forceShowAuth = false
                    }
                )

                if (showMigrateDialog) {
                    val localSongs = remember { localStore.snapshotSongs() }
                    val localTags = remember { localStore.snapshotTags() }
                    AlertDialog(
                        onDismissRequest = { if (!isMigrating) showMigrateDialog = false },
                        title = { Text("¿Migrar datos locales?") },
                        text = {
                            Text(
                                "Encontramos ${localSongs.size} canciones y ${localTags.size} etiquetas guardadas en modo offline. ¿Quieres copiarlas a tu cuenta en la nube?"
                            )
                        },
                        dismissButton = {
                            TextButton(
                                enabled = !isMigrating,
                                onClick = { showMigrateDialog = false }
                            ) {
                                Text("Ahora no")
                            }
                        },
                        confirmButton = {
                            Button(
                                enabled = !isMigrating,
                                onClick = {
                                    isMigrating = true
                                    scope.launch {
                                        val existingSongs = runCatching { repo.observeSongs().first() }.getOrDefault(emptyList())
                                        val existingTags = runCatching { repo.observeTags().first() }.getOrDefault(emptyList())
                                        val payload = BackupPayload(
                                            version = 1,
                                            exportedAt = "",
                                            songs = localSongs,
                                            tags = localTags
                                        )
                                        val res = repo.applyBackupImport(
                                            payload = payload,
                                            mode = ImportMode.MERGE,
                                            currentSongs = existingSongs,
                                            currentTags = existingTags
                                        )
                                        if (res.isSuccess) {
                                            localStore.clearAll()
                                        }
                                        isMigrating = false
                                        showMigrateDialog = false
                                    }
                                },
                                modifier = Modifier.testTag("confirm_migrate_local_button")
                            ) {
                                Text(if (isMigrating) "Migrando…" else "Migrar a la nube")
                            }
                        }
                    )
                }
            }
        }

        else -> {
            key("offline_local") {
                val repo = remember { OfflineRepertoireRepository(localStore) }
                RepertoireNavShell(
                    sessionKey = "offline_local",
                    repository = repo,
                    settings = settings,
                    userEmail = null,
                    onSetThemeMode = preferences::setThemeMode,
                    onSetDynamicColor = preferences::setDynamicColor,
                    onRequestSignIn = { forceShowAuth = true },
                    onSignOut = {
                        preferences.setOfflineMode(false)
                        forceShowAuth = false
                    }
                )
            }
        }
    }
}

@Composable
private fun RepertoireNavShell(
    sessionKey: String,
    repository: RepertoireRepository,
    settings: AppSettings,
    userEmail: String?,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetDynamicColor: (Boolean) -> Unit,
    onRequestSignIn: () -> Unit,
    onSignOut: () -> Unit
) {
    val navController = rememberNavController()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var pendingDraftContent by remember { mutableStateOf<String?>(null) }
    var pendingDraftKey by remember { mutableStateOf<String?>(null) }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showTopLevelNav = currentRoute == ROUTE_LIBRARY ||
        currentRoute == ROUTE_QUICK_TRANSPOSE ||
        currentRoute == ROUTE_SETTINGS

    val libraryViewModel: SongLibraryViewModel = viewModel(
        key = "library_$sessionKey",
        factory = viewModelFactory {
            initializer { SongLibraryViewModel(repository) }
        }
    )

    val settingsViewModel: SettingsViewModel = viewModel(
        key = "settings_$sessionKey",
        factory = viewModelFactory {
            initializer { SettingsViewModel(repository) }
        }
    )

    fun navigateTopLevel(route: String) {
        navController.navigate(route) {
            popUpTo(ROUTE_LIBRARY) { inclusive = false }
            launchSingleTop = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (showTopLevelNav && !useRail) {
                    NavigationBar(
                        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                    ) {
                        NavigationBarItem(
                            selected = currentRoute == ROUTE_LIBRARY,
                            onClick = { navigateTopLevel(ROUTE_LIBRARY) },
                            icon = {
                                Icon(
                                    imageVector = if (currentRoute == ROUTE_LIBRARY) Icons.Rounded.LibraryMusic else Icons.Outlined.LibraryMusic,
                                    contentDescription = stringResource(R.string.nav_library)
                                )
                            },
                            label = { Text(stringResource(R.string.nav_library)) },
                            modifier = Modifier.testTag("nav_library_tab")
                        )
                        NavigationBarItem(
                            selected = currentRoute == ROUTE_QUICK_TRANSPOSE,
                            onClick = { navigateTopLevel(ROUTE_QUICK_TRANSPOSE) },
                            icon = {
                                Icon(
                                    imageVector = if (currentRoute == ROUTE_QUICK_TRANSPOSE) Icons.Rounded.Tune else Icons.Outlined.Tune,
                                    contentDescription = stringResource(R.string.nav_quick_transpose)
                                )
                            },
                            label = { Text(stringResource(R.string.nav_quick_transpose)) },
                            modifier = Modifier.testTag("nav_quick_tab")
                        )
                        NavigationBarItem(
                            selected = currentRoute == ROUTE_SETTINGS,
                            onClick = { navigateTopLevel(ROUTE_SETTINGS) },
                            icon = {
                                Icon(
                                    imageVector = if (currentRoute == ROUTE_SETTINGS) Icons.Rounded.Settings else Icons.Outlined.Settings,
                                    contentDescription = "Ajustes"
                                )
                            },
                            label = { Text("Ajustes") },
                            modifier = Modifier.testTag("nav_settings_tab")
                        )
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (showTopLevelNav && useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        NavigationRailItem(
                            selected = currentRoute == ROUTE_LIBRARY,
                            onClick = { navigateTopLevel(ROUTE_LIBRARY) },
                            icon = {
                                Icon(
                                    imageVector = if (currentRoute == ROUTE_LIBRARY) Icons.Rounded.LibraryMusic else Icons.Outlined.LibraryMusic,
                                    contentDescription = stringResource(R.string.nav_library)
                                )
                            },
                            label = { Text(stringResource(R.string.nav_library)) },
                            modifier = Modifier.testTag("rail_library_tab")
                        )
                        NavigationRailItem(
                            selected = currentRoute == ROUTE_QUICK_TRANSPOSE,
                            onClick = { navigateTopLevel(ROUTE_QUICK_TRANSPOSE) },
                            icon = {
                                Icon(
                                    imageVector = if (currentRoute == ROUTE_QUICK_TRANSPOSE) Icons.Rounded.Tune else Icons.Outlined.Tune,
                                    contentDescription = stringResource(R.string.nav_quick_transpose)
                                )
                            },
                            label = { Text(stringResource(R.string.nav_quick_transpose)) },
                            modifier = Modifier.testTag("rail_quick_tab")
                        )
                        NavigationRailItem(
                            selected = currentRoute == ROUTE_SETTINGS,
                            onClick = { navigateTopLevel(ROUTE_SETTINGS) },
                            icon = {
                                Icon(
                                    imageVector = if (currentRoute == ROUTE_SETTINGS) Icons.Rounded.Settings else Icons.Outlined.Settings,
                                    contentDescription = "Ajustes"
                                )
                            },
                            label = { Text("Ajustes") },
                            modifier = Modifier.testTag("rail_settings_tab")
                        )
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = ROUTE_LIBRARY,
                    modifier = Modifier.weight(1f)
                ) {
                    composable(ROUTE_LIBRARY) {
                        SongLibraryScreen(
                            viewModel = libraryViewModel,
                            onOpenSong = { songId -> navController.navigate("song_detail/$songId") },
                            onCreateSong = {
                                pendingDraftContent = null
                                pendingDraftKey = null
                                navController.navigate("song_editor")
                            }
                        )
                    }

                    composable(ROUTE_QUICK_TRANSPOSE) {
                        QuickTransposeScreen(
                            onSaveToLibrary = { rawContent, key ->
                                pendingDraftContent = rawContent
                                pendingDraftKey = key
                                navController.navigate("song_editor")
                            }
                        )
                    }

                    composable(ROUTE_SETTINGS) {
                        SettingsScreen(
                            viewModel = settingsViewModel,
                            settings = settings,
                            userEmail = userEmail,
                            onSetThemeMode = onSetThemeMode,
                            onSetDynamicColor = onSetDynamicColor,
                            onRequestSignIn = onRequestSignIn,
                            onConfirmSignOut = {
                                signOut(credentialManager, scope) {
                                    onSignOut()
                                }
                            }
                        )
                    }

                    composable(
                        route = ROUTE_SONG_DETAIL,
                        arguments = listOf(
                            navArgument("songId") { type = NavType.StringType }
                        )
                    ) { entry ->
                        val songId = entry.arguments?.getString("songId") ?: ""
                        val detailViewModel: SongDetailViewModel = viewModel(
                            key = "detail_${sessionKey}_$songId",
                            factory = viewModelFactory {
                                initializer {
                                    SongDetailViewModel(
                                        repository = repository,
                                        songId = songId
                                    )
                                }
                            }
                        )

                        SongDetailScreen(
                            viewModel = detailViewModel,
                            onBack = { navController.popBackStack() },
                            onEditSong = { id ->
                                pendingDraftContent = null
                                pendingDraftKey = null
                                navController.navigate("song_editor?songId=$id")
                            }
                        )
                    }

                    composable(
                        route = ROUTE_SONG_EDITOR,
                        arguments = listOf(
                            navArgument("songId") {
                                type = NavType.StringType
                                nullable = true
                                defaultValue = null
                            }
                        )
                    ) { entry ->
                        val editingSongId = entry.arguments?.getString("songId")
                        val initialContent = if (editingSongId == null) pendingDraftContent else null
                        val initialKey = if (editingSongId == null) pendingDraftKey else null

                        val editorViewModel: SongEditorViewModel = viewModel(
                            key = "editor_${sessionKey}_${editingSongId ?: "new"}_${initialContent?.hashCode() ?: 0}",
                            factory = viewModelFactory {
                                initializer {
                                    checkNotNull(this[APPLICATION_KEY])
                                    SongEditorViewModel(
                                        repository = repository,
                                        editingSongId = editingSongId,
                                        initialContent = initialContent,
                                        initialKey = initialKey
                                    )
                                }
                            }
                        )

                        SongEditorScreen(
                            viewModel = editorViewModel,
                            onBack = { navController.popBackStack() },
                            onSaved = { savedId ->
                                pendingDraftContent = null
                                pendingDraftKey = null
                                if (editingSongId != null) {
                                    navController.popBackStack()
                                } else {
                                    navController.navigate("song_detail/$savedId") {
                                        popUpTo(ROUTE_LIBRARY) { inclusive = false }
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}
