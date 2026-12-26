package me.meraz.pixiee.ui.screens

import android.app.Activity
import android.app.RecoverableSecurityException
import android.content.IntentSender
import android.graphics.Bitmap
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import me.meraz.pixiee.data.PhotoItem
import me.meraz.pixiee.data.PhotoRotations

/** Request access only to the edited image if Android requires owner consent. */
@Composable
internal fun rememberRotationSave(): suspend (PhotoItem, Int, Bitmap) -> Boolean {
    val context = LocalContext.current
    var approval by remember { mutableStateOf<CompletableDeferred<Boolean>?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        approval?.complete(it.resultCode == Activity.RESULT_OK)
    }
    suspend fun request(sender: IntentSender): Boolean {
        val result = CompletableDeferred<Boolean>()
        approval = result
        return try {
            launcher.launch(IntentSenderRequest.Builder(sender).build())
            result.await()
        } finally {
            approval = null
        }
    }
    return save@{ photo, degrees, bitmap ->
        try {
            try {
                PhotoRotations.save(context, photo, degrees, bitmap)
            } catch (denied: SecurityException) {
                val sender = when {
                    Build.VERSION.SDK_INT >= 30 && photo.uri.authority == MediaStore.AUTHORITY ->
                        MediaStore.createWriteRequest(context.contentResolver, listOf(photo.uri)).intentSender
                    Build.VERSION.SDK_INT >= 29 && denied is RecoverableSecurityException ->
                        denied.userAction.actionIntent.intentSender
                    else -> throw denied
                }
                if (!request(sender)) return@save false
                PhotoRotations.save(context, photo, degrees, bitmap)
            }
            true
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            val message = if (error is UnsupportedOperationException) {
                "Rotation can only be saved for JPEG, PNG and WebP photos"
            } else {
                "Couldn't save rotation"
            }
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            false
        }
    }
}
