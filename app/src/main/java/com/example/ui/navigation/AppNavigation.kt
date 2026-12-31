package com.example.ui.navigation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.WifiTethering
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import com.example.data.lan.LocalSessionManager
import com.example.data.local.AppPreferences
import com.example.data.local.AppSettings
import com.example.data.local.LocalRepertoireStore
import com.example.data.local.ThemeMode
import com.example.data.repository.FirestoreRepertoireRepository
import com.example.data.repository.OfflineMigrationCoordinator
import com.example.data.repository.OfflineMigrationResult
import com.example.data.repository.OfflineRepertoireRepository
import com.example.data.repository.RepertoireRepository
import com.example.ui.components.FloatingBottomScrim
import com.example.ui.components.FloatingControlCapsule
import com.example.ui.components.expressiveHairlineBorder
import com.example.ui.detail.EventKeyOverride
import com.example.ui.detail.SongDetailScreen
import com.example.ui.detail.SongDetailViewModel
import com.example.ui.editor.SongEditorScreen
import com.example.ui.editor.SongEditorViewModel
import com.example.ui.events.EventDetailScreen
import com.example.ui.events.EventsScreen
import com.example.ui.events.EventsViewModel
import com.example.ui.library.SongLibraryScreen
import com.example.domain.chord.AccidentalSpelling
import com.example.ui.library.SongLibraryViewModel
import com.example.ui.live.LocalWifiScreen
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
const val ROUTE_LOCAL_WIFI = "local_wifi"
const val ROUTE_SETTINGS = "settings"
const val ROUTE_EVENTS = "events"
const val ROUTE_EVENT_DETAIL = "event_detail/{eventId}"
const val ROUTE_EVENT_SONG_DETAIL = "event_song_detail/{eventId}/{itemId}/{songId}"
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
                var migrationError by remember(uid) { mutableStateOf<String?>(null) }
                var migrationSummaryText by remember(uid) { mutableStateOf<String?>(null) }

                LaunchedEffect(uid) {
                    if (localStore.hasLocalData()) {
                        migrationError = null
                        migrationSummaryText = null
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
                    val localSongs = remember(showMigrateDialog) { localStore.snapshotSongs() }
                    val localTags = remember(showMigrateDialog) { localStore.snapshotTags() }
                    val accountLabel = user.email ?: uid
                    AlertDialog(
                        onDismissRequest = { if (!isMigrating) showMigrateDialog = false },
                        shape = RoundedCornerShape(28.dp),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        title = {
                            Text(
                                when {
                                    migrationSummaryText != null -> "Migración completada"
                                    migrationError != null -> "Error en la migración"
                                    else -> "¿Migrar datos locales?"
                                }
                            )
                        },
                        text = {
                            Text(
                                when {
                                    migrationSummaryText != null -> migrationSummaryText!!
                                    migrationError != null -> migrationError!!
                                    else -> "Encontramos ${localSongs.size} canciones y ${localTags.size} etiquetas guardadas en modo offline. ¿Quieres copiarlas a tu cuenta ($accountLabel)? No se borrarán los datos locales hasta confirmar la copia."
                                }
                            )
                        },
                        dismissButton = {
                            if (migrationSummaryText == null) {
                                TextButton(
                                    enabled = !isMigrating,
                                    onClick = { showMigrateDialog = false }
                                ) {
                                    Text(if (migrationError != null) "Cerrar (conservar locales)" else "Ahora no")
                                }
                            }
                        },
                        confirmButton = {
                            if (migrationSummaryText != null) {
                                Button(onClick = { showMigrateDialog = false }) {
                                    Text("Listo")
                                }
                            } else {
                                Button(
                                    enabled = !isMigrating,
                                    onClick = {
                                        isMigrating = true
                                        migrationError = null
                                        scope.launch {
                                            when (val result = OfflineMigrationCoordinator.migrate(localStore, repo)) {
                                                is OfflineMigrationResult.NothingToMigrate -> {
                                                    showMigrateDialog = false
                                                }
                                                is OfflineMigrationResult.Success -> {
                                                    val s = result.summary
                                                    migrationSummaryText =
                                                        "Se migraron ${s.songsAdded} canciones (${s.songsSkipped} omitidas por duplicado) y ${s.tagsAdded} etiquetas a $accountLabel."
                                                }
                                                is OfflineMigrationResult.Error -> {
                                                    migrationError = result.messageEs
                                                }
                                            }
                                            isMigrating = false
                                        }
                                    },
                                    modifier = Modifier.testTag("confirm_migrate_local_button")
                                ) {
                                    Text(
                                        when {
                                            isMigrating -> "Migrando…"
                                            migrationError != null -> "Reintentar"
                                            else -> "Migrar a la nube"
                                        }
                                    )
                                }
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
    var pendingDraftTagId by remember { mutableStateOf<String?>(null) }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showTopLevelNav = currentRoute == ROUTE_LIBRARY ||
        currentRoute == ROUTE_QUICK_TRANSPOSE ||
        currentRoute == ROUTE_LOCAL_WIFI ||
        currentRoute == ROUTE_SETTINGS

    val libraryViewModel: SongLibraryViewModel = viewModel(
        key = "library_$sessionKey",
        factory = viewModelFactory {
            initializer { SongLibraryViewModel(repository) }
        }
    )

    val librarySongs by libraryViewModel.allSongs.collectAsStateWithLifecycle()
    val libraryTags by libraryViewModel.tagsState.collectAsStateWithLifecycle()

    LaunchedEffect(librarySongs, libraryTags) {
        LocalSessionManager.updateLibrarySnapshot(librarySongs, libraryTags)
    }

    val settingsViewModel: SettingsViewModel = viewModel(
        key = "settings_$sessionKey",
        factory = viewModelFactory {
            initializer { SettingsViewModel(repository) }
        }
    )

    val eventsViewModel: EventsViewModel = viewModel(
        key = "events_$sessionKey",
        factory = viewModelFactory {
            initializer { EventsViewModel(repository) }
        }
    )

    fun navigateTopLevel(route: String) {
        navController.navigate(route) {
            popUpTo(ROUTE_LIBRARY) { inclusive = false }
            launchSingleTop = true
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val useRail = maxWidth >= 600.dp

        Box(modifier = Modifier.fillMaxSize()) {
            Row(modifier = Modifier.fillMaxSize()) {
                if (showTopLevelNav && useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .windowInsetsPadding(WindowInsets.navigationBars)
                            .padding(vertical = 12.dp, horizontal = 4.dp)
                            .clip(RoundedCornerShape(28.dp))
                    ) {
                        Spacer(modifier = Modifier.height(12.dp))
                        val railColors = NavigationRailItemDefaults.colors(
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            selectedTextColor = MaterialTheme.colorScheme.onSurface,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        NavigationRailItem(
                            selected = currentRoute == ROUTE_LIBRARY,
                            onClick = { navigateTopLevel(ROUTE_LIBRARY) },
                            colors = railColors,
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
                            colors = railColors,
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
                            selected = currentRoute == ROUTE_LOCAL_WIFI,
                            onClick = { navigateTopLevel(ROUTE_LOCAL_WIFI) },
                            colors = railColors,
                            icon = {
                                Icon(
                                    imageVector = if (currentRoute == ROUTE_LOCAL_WIFI) Icons.Rounded.WifiTethering else Icons.Outlined.WifiTethering,
                                    contentDescription = "En vivo"
                                )
                            },
                            label = { Text("En vivo") },
                            modifier = Modifier.testTag("rail_live_tab")
                        )
                        NavigationRailItem(
                            selected = currentRoute == ROUTE_SETTINGS,
                            onClick = { navigateTopLevel(ROUTE_SETTINGS) },
                            colors = railColors,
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
                            onCreateSong = { folderId ->
                                pendingDraftContent = null
                                pendingDraftKey = null
                                pendingDraftTagId = folderId
                                navController.navigate("song_editor")
                            }
                        )
                    }

                    composable(ROUTE_QUICK_TRANSPOSE) {
                        QuickTransposeScreen(
                            onSaveToLibrary = { rawContent, key ->
                                pendingDraftContent = rawContent
                                pendingDraftKey = key
                                pendingDraftTagId = null
                                navController.navigate("song_editor")
                            }
                        )
                    }

                    composable(ROUTE_LOCAL_WIFI) {
                        LocalWifiScreen(
                            songs = librarySongs,
                            tags = libraryTags,
                            userDisplayName = userEmail?.substringBefore('@'),
                            onSaveRemoteSong = { title, artist, originalKey, timeSig, tempoBpm, content ->
                                scope.launch {
                                    repository.addSong(
                                        title = title,
                                        artist = artist,
                                        originalKey = originalKey,
                                        timeSignature = timeSig,
                                        tempoBpm = tempoBpm,
                                        content = content,
                                        preferredSemitones = 0L,
                                        spellingPreference = AccidentalSpelling.AUTO,
                                        favorite = false,
                                        tagIds = emptyList()
                                    )
                                }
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
                            onOpenEvents = { navController.navigate(ROUTE_EVENTS) },
                            onRequestSignIn = onRequestSignIn,
                            onConfirmSignOut = {
                                signOut(credentialManager, scope) {
                                    onSignOut()
                                }
                            }
                        )
                    }

                    composable(ROUTE_EVENTS) {
                        EventsScreen(
                            viewModel = eventsViewModel,
                            onBack = { navController.popBackStack() },
                            onOpenEvent = { eventId -> navController.navigate("event_detail/$eventId") }
                        )
                    }

                    composable(
                        route = ROUTE_EVENT_DETAIL,
                        arguments = listOf(
                            navArgument("eventId") { type = NavType.StringType }
                        )
                    ) { entry ->
                        val eventId = entry.arguments?.getString("eventId") ?: ""
                        EventDetailScreen(
                            viewModel = eventsViewModel,
                            eventId = eventId,
                            onBack = { navController.popBackStack() },
                            onOpenEventSong = { evtId, itemId, songId ->
                                navController.navigate("event_song_detail/$evtId/$itemId/$songId")
                            }
                        )
                    }

                    composable(
                        route = ROUTE_EVENT_SONG_DETAIL,
                        arguments = listOf(
                            navArgument("eventId") { type = NavType.StringType },
                            navArgument("itemId") { type = NavType.StringType },
                            navArgument("songId") { type = NavType.StringType }
                        )
                    ) { entry ->
                        val eventId = entry.arguments?.getString("eventId") ?: ""
                        val itemId = entry.arguments?.getString("itemId") ?: ""
                        val songId = entry.arguments?.getString("songId") ?: ""
                        val allEvents by eventsViewModel.events.collectAsStateWithLifecycle()
                        val targetEvent = remember(allEvents, eventId) {
                            allEvents.firstOrNull { it.id == eventId }
                        }
                        val targetItem = remember(targetEvent, itemId) {
                            targetEvent?.items?.firstOrNull { it.id == itemId }
                        }
                        val override = remember(targetEvent?.id, targetEvent?.name, targetItem) {
                            if (targetEvent != null && targetItem != null) {
                                EventKeyOverride(
                                    eventId = targetEvent.id,
                                    eventName = targetEvent.name,
                                    itemId = targetItem.id,
                                    initialTargetKey = targetItem.targetKey,
                                    initialSemitones = targetItem.semitones,
                                    initialSpelling = targetItem.resolvedSpelling(),
                                    initialSingerName = targetItem.singerName
                                )
                            } else {
                                null
                            }
                        }

                        if (override != null) {
                            val detailViewModel: SongDetailViewModel = viewModel(
                                key = "event_detail_${sessionKey}_${eventId}_${itemId}_$songId",
                                factory = viewModelFactory {
                                    initializer {
                                        SongDetailViewModel(
                                            repository = repository,
                                            songId = songId,
                                            eventOverride = override
                                        )
                                    }
                                }
                            )

                            val knownSingerNames = remember(librarySongs) {
                                librarySongs.flatMap { it.singerKeys.keys }
                                    .map { it.trim() }
                                    .filter { it.isNotEmpty() }
                                    .distinctBy { it.lowercase() }
                                    .sortedBy { it.lowercase() }
                            }

                            SongDetailScreen(
                                viewModel = detailViewModel,
                                knownSingerNames = knownSingerNames,
                                onBack = { navController.popBackStack() },
                                onEditSong = { id ->
                                    pendingDraftContent = null
                                    pendingDraftKey = null
                                    pendingDraftTagId = null
                                    navController.navigate("song_editor?songId=$id")
                                }
                            )
                        }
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

                        val knownSingerNames = remember(librarySongs) {
                            librarySongs.flatMap { it.singerKeys.keys }
                                .map { it.trim() }
                                .filter { it.isNotEmpty() }
                                .distinctBy { it.lowercase() }
                                .sortedBy { it.lowercase() }
                        }

                        SongDetailScreen(
                            viewModel = detailViewModel,
                            knownSingerNames = knownSingerNames,
                            onBack = { navController.popBackStack() },
                            onEditSong = { id ->
                                pendingDraftContent = null
                                pendingDraftKey = null
                                pendingDraftTagId = null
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
                        val initialTagId = if (editingSongId == null) pendingDraftTagId else null
                        val initialKeyIsAuthoritative = editingSongId == null && pendingDraftKey != null

                        val editorViewModel: SongEditorViewModel = viewModel(
                            key = "editor_${sessionKey}_${editingSongId ?: "new"}_${initialContent?.hashCode() ?: 0}_${initialKey ?: ""}_${initialTagId ?: ""}",
                            factory = viewModelFactory {
                                initializer {
                                    checkNotNull(this[APPLICATION_KEY])
                                    SongEditorViewModel(
                                        repository = repository,
                                        editingSongId = editingSongId,
                                        initialContent = initialContent,
                                        initialKey = initialKey,
                                        initialKeyIsAuthoritative = initialKeyIsAuthoritative,
                                        initialTagId = initialTagId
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
                                pendingDraftTagId = null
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

            if (showTopLevelNav && !useRail) {
                Box(
                    modifier = Modifier.align(Alignment.BottomCenter)
                ) {
                    FloatingBottomScrim(
                        height = 104.dp,
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                    FloatingBottomNavCapsule(
                        currentRoute = currentRoute,
                        onSelectRoute = ::navigateTopLevel,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .windowInsetsPadding(WindowInsets.navigationBars)
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                            .widthIn(max = 420.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun FloatingBottomNavCapsule(
    currentRoute: String?,
    onSelectRoute: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    FloatingControlCapsule(
        shape = CircleShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
        border = expressiveHairlineBorder(0.52f),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FloatingNavCapsuleItem(
                label = stringResource(R.string.nav_library),
                selected = currentRoute == ROUTE_LIBRARY,
                selectedIcon = Icons.Rounded.LibraryMusic,
                unselectedIcon = Icons.Outlined.LibraryMusic,
                testTag = "nav_library_tab",
                onClick = { onSelectRoute(ROUTE_LIBRARY) },
                modifier = Modifier.weight(1f)
            )
            FloatingNavCapsuleItem(
                label = stringResource(R.string.nav_quick_transpose),
                selected = currentRoute == ROUTE_QUICK_TRANSPOSE,
                selectedIcon = Icons.Rounded.Tune,
                unselectedIcon = Icons.Outlined.Tune,
                testTag = "nav_quick_tab",
                onClick = { onSelectRoute(ROUTE_QUICK_TRANSPOSE) },
                modifier = Modifier.weight(1f)
            )
            FloatingNavCapsuleItem(
                label = "En vivo",
                selected = currentRoute == ROUTE_LOCAL_WIFI,
                selectedIcon = Icons.Rounded.WifiTethering,
                unselectedIcon = Icons.Outlined.WifiTethering,
                testTag = "nav_live_tab",
                onClick = { onSelectRoute(ROUTE_LOCAL_WIFI) },
                modifier = Modifier.weight(1f)
            )
            FloatingNavCapsuleItem(
                label = "Ajustes",
                selected = currentRoute == ROUTE_SETTINGS,
                selectedIcon = Icons.Rounded.Settings,
                unselectedIcon = Icons.Outlined.Settings,
                testTag = "nav_settings_tab",
                onClick = { onSelectRoute(ROUTE_SETTINGS) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun FloatingNavCapsuleItem(
    label: String,
    selected: Boolean,
    selectedIcon: ImageVector,
    unselectedIcon: ImageVector,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pillColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0f)
        },
        animationSpec = tween(220),
        label = "nav_item_pill"
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(220),
        label = "nav_item_content"
    )
    val interactionSource = remember { MutableInteractionSource() }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true),
                onClick = onClick
            )
            .background(pillColor, CircleShape)
            .padding(vertical = 8.dp, horizontal = 4.dp)
            .testTag(testTag)
    ) {
        Icon(
            imageVector = if (selected) selectedIcon else unselectedIcon,
            contentDescription = label,
            tint = contentColor,
            modifier = Modifier.size(21.dp)
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
            ),
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

