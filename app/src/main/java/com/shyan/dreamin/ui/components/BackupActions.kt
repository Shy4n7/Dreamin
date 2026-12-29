package com.shyan.dreamin.ui.components

import android.net.Uri
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import com.shyan.dreamin.data.local.BackupFile
import java.time.LocalDate

/** Asks where to save the backup file, or which one to restore. */
class BackupActions(val save: () -> Unit, val restore: () -> Unit)

val LocalBackupActions = staticCompositionLocalOf { BackupActions({}, {}) }

/**
 * Belongs to a place that is always on screen, so the answer still arrives when Android closed the app
 * behind its file picker. [hasSomethingToSave] is asked first, because the picker already makes the file.
 */
@Composable
fun rememberBackupActions(
    hasSomethingToSave: () -> Boolean,
    onSaveTo: (Uri) -> Unit,
    onRestoreFrom: (Uri) -> Unit,
    onMessage: (String) -> Unit
): BackupActions {
    val currentHasSomething = rememberUpdatedState(hasSomethingToSave)
    val currentOnMessage = rememberUpdatedState(onMessage)
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BackupFile.MIME_TYPE)) { if (it != null) onSaveTo(it) }
    val opener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) onRestoreFrom(it) }
    return remember(saver, opener) {
        fun <T> open(picker: ManagedActivityResultLauncher<T, Uri?>, input: T) = try {
            picker.launch(input)
        } catch (e: android.content.ActivityNotFoundException) {
            currentOnMessage.value("This phone has no app to pick a file with")
        }
        BackupActions(
            save = {
                if (currentHasSomething.value()) open(saver, "Dreamin backup ${LocalDate.now()}.json")
                else currentOnMessage.value("There are no playlists or favourites to save yet")
            },
            // Some file apps give a backup another type than the one it was saved with, so none is left out.
            restore = { open(opener, arrayOf("*/*")) }
        )
    }
}
