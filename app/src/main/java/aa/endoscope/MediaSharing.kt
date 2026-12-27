package aa.endoscope

import android.content.ClipData
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.jiangdg.ausbc.utils.Logger
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Donne accès aux captures de DCIM/Camera, uniquement pour l'URI partagée. */
class MediaFileProvider : FileProvider()

/** Envoi d'un cliché vers une autre application, par le menu de partage d'Android. */
object MediaSharing {
    private const val TAG = "MediaSharing"

    fun share(activity: AppCompatActivity, record: MediaRecord) {
        activity.lifecycleScope.launch {
            try {
                val uri = withContext(Dispatchers.IO) { readableUri(activity, record) }
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = record.mimeType
                    putExtra(Intent.EXTRA_STREAM, uri)
                    // Le droit de lecture suit le ClipData, y compris à travers le menu de partage.
                    clipData = ClipData.newRawUri(null, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                activity.startActivity(
                    Intent.createChooser(send, activity.getString(R.string.share_media))
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.e(TAG, "Unable to share media", e)
                Toast.makeText(activity, R.string.share_media_error, Toast.LENGTH_LONG).show()
            }
        }
    }

    /** URI partageable du cliché ; lève une exception si le fichier n'est plus lisible. */
    private fun readableUri(context: Context, record: MediaRecord): Uri {
        val stored = Uri.parse(record.uri)
        val uri = if (stored.scheme == ContentResolver.SCHEME_FILE) {
            // Android refuse le partage direct d'une adresse file://.
            FileProvider.getUriForFile(
                context, "${context.packageName}.media", File(requireNotNull(stored.path))
            )
        } else {
            stored
        }
        requireNotNull(context.contentResolver.openFileDescriptor(uri, "r")).close()
        return uri
    }
}
