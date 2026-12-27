package dev.ada.mobile

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class AndroidCamera(private val context: Context) {
    suspend fun open(): PhoneToolResult = withContext(Dispatchers.Main) {
        val intent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
            PhoneToolResult("handed_off", "Sent the request to Android Camera. Use Camera to take or share a photo.")
        } catch (_: ActivityNotFoundException) {
            PhoneToolResult("unavailable", "No Camera app can open this request. Enable or install a Camera app and try again.")
        } catch (_: SecurityException) {
            PhoneToolResult("denied", "Android blocked Ada from opening Camera. Try opening Camera directly.")
        }
    }
}
