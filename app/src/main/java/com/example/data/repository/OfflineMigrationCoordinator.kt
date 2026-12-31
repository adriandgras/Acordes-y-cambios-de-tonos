package com.example.data.repository

import com.example.data.backup.BackupPayload
import com.example.data.backup.ImportMode
import com.example.data.local.LocalRepertoireStore
import com.example.data.model.Song
import com.example.data.model.Tag
import kotlinx.coroutines.flow.first

sealed interface OfflineMigrationResult {
    data object NothingToMigrate : OfflineMigrationResult
    data class Success(val summary: BackupImportSummary) : OfflineMigrationResult
    data class Error(val messageEs: String) : OfflineMigrationResult
}

/**
 * Safely migrates offline local songs & tags to a cloud repository:
 * - Never converts cloud read errors into empty lists (avoids duplicate creation on MERGE).
 * - Never clears local storage unless the cloud import succeeds cleanly.
 */
object OfflineMigrationCoordinator {

    suspend fun migrate(
        localStore: LocalRepertoireStore,
        cloudRepository: RepertoireRepository
    ): OfflineMigrationResult {
        val localSongs = localStore.snapshotSongs()
        val localTags = localStore.snapshotTags()
        val localEvents = localStore.snapshotEvents()
        if (localSongs.isEmpty() && localTags.isEmpty() && localEvents.isEmpty()) {
            return OfflineMigrationResult.NothingToMigrate
        }

        val existingSongs = try {
            cloudRepository.observeSongs().first()
        } catch (e: Exception) {
            return OfflineMigrationResult.Error(
                "No se pudo leer tu repertorio en la nube (${e.localizedMessage ?: "error de conexión"}). Tus datos locales siguen intactos."
            )
        }

        val existingTags = try {
            cloudRepository.observeTags().first()
        } catch (e: Exception) {
            return OfflineMigrationResult.Error(
                "No se pudieron leer tus etiquetas en la nube (${e.localizedMessage ?: "error de conexión"}). Tus datos locales siguen intactos."
            )
        }

        val payload = BackupPayload(
            version = 1,
            exportedAt = "",
            songs = localSongs,
            tags = localTags,
            events = localEvents
        )

        val importResult = cloudRepository.applyBackupImport(
            payload = payload,
            mode = ImportMode.MERGE,
            currentSongs = existingSongs,
            currentTags = existingTags
        )

        return importResult.fold(
            onSuccess = { summary ->
                localStore.clearAll()
                OfflineMigrationResult.Success(summary)
            },
            onFailure = { e ->
                OfflineMigrationResult.Error(
                    e.localizedMessage
                        ?: "No se pudo completar la migración. Tus datos locales siguen intactos para reintentar."
                )
            }
        )
    }
}
