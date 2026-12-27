package aa.endoscope

import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.jiangdg.ausbc.utils.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Suppression définitive d'un cliché, après confirmation. */
object MediaDeletion {
    private const val TAG = "MediaDeletion"

    fun confirm(activity: AppCompatActivity, record: MediaRecord, onDeleted: () -> Unit) {
        AlertDialog.Builder(activity)
            .setTitle(if (record.isVideo) R.string.delete_video_title else R.string.delete_photo_title)
            .setMessage(R.string.delete_media_message)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.delete_media) { _, _ -> delete(activity, record, onDeleted) }
            .show()
    }

    private fun delete(activity: AppCompatActivity, record: MediaRecord, onDeleted: () -> Unit) {
        val appContext = activity.applicationContext
        activity.lifecycleScope.launch {
            val deleted = try {
                withContext(Dispatchers.IO) { MediaRepository.delete(appContext, record) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.e(TAG, "Unable to delete media", e)
                false
            }
            if (deleted) {
                onDeleted()
            } else {
                Toast.makeText(activity, R.string.delete_media_error, Toast.LENGTH_LONG).show()
            }
        }
    }
}
