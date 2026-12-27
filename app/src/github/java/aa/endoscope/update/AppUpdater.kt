package aa.endoscope.update

import aa.endoscope.BuildConfig
import aa.endoscope.R
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.content.pm.SigningInfo
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File
import java.security.MessageDigest

/**
 * Mise à jour depuis les GitHub Releases du dépôt [BuildConfig.UPDATE_REPO].
 *
 * Déroulement : au démarrage, lecture de la dernière release ; si son tag est plus
 * récent que la version installée, proposition de mise à jour ; téléchargement de
 * l'APK dans le cache ; contrôle du nom de paquet, du numéro de version et du
 * certificat de signature ; ouverture de l'installateur Android, qui demande
 * toujours la confirmation de l'utilisateur.
 */
class AppUpdater(private val activity: AppCompatActivity) {

    private val prefs = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val checker = UpdateChecker(BuildConfig.UPDATE_REPO)
    private var pendingApk: File? = null
    private var job: Job? = null

    /** Vérification à chaque lancement, au plus une fois par heure ([CHECK_INTERVAL_MS]). */
    fun checkOnStartup() {
        val now = System.currentTimeMillis()
        if (now - prefs.getLong(KEY_LAST_CHECK, 0L) < CHECK_INTERVAL_MS) return
        if (job?.isActive == true) return
        job = activity.lifecycleScope.launch {
            try {
                val release = checker.findUpdate(BuildConfig.VERSION_NAME)
                prefs.edit().putLong(KEY_LAST_CHECK, now).apply()
                if (release != null && release.tag != prefs.getString(KEY_SKIPPED_TAG, null)) {
                    showUpdateDialog(release)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Pas de réseau, quota GitHub atteint… : silencieux, nouvel essai au prochain démarrage.
                Log.w(TAG, "Vérification de mise à jour impossible", e)
            }
        }
    }

    /** À appeler dans onResume : reprend l'installation après l'autorisation « sources inconnues ». */
    fun onResume() {
        val apk = pendingApk ?: return
        if (activity.packageManager.canRequestPackageInstalls()) {
            pendingApk = null
            launchInstaller(apk)
        }
    }

    private fun showUpdateDialog(release: ReleaseInfo) {
        if (activity.isFinishing || activity.isDestroyed) return
        val version = release.tag.removePrefix("v")
        val notes = release.notes.take(MAX_NOTES_CHARS).ifBlank { null }
        AlertDialog.Builder(activity)
            .setTitle(activity.getString(R.string.update_available_title, version))
            .setMessage(
                buildString {
                    append(activity.getString(R.string.update_available_message, BuildConfig.VERSION_NAME, version))
                    if (notes != null) append("\n\n").append(notes)
                }
            )
            .setPositiveButton(R.string.update_install) { _, _ -> download(release) }
            .setNegativeButton(R.string.update_later, null)
            .setNeutralButton(R.string.update_skip) { _, _ ->
                prefs.edit().putString(KEY_SKIPPED_TAG, release.tag).apply()
            }
            .show()
    }

    private fun download(release: ReleaseInfo) {
        val progressBar = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            isIndeterminate = true
        }
        val label = TextView(activity).apply { text = activity.getString(R.string.update_downloading) }
        val padding = (24 * activity.resources.displayMetrics.density).toInt()
        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding, padding / 2, padding, 0)
            addView(label)
            addView(progressBar)
        }
        val dialog = AlertDialog.Builder(activity)
            .setTitle(R.string.update_install)
            .setView(content)
            .setCancelable(false)
            .setNegativeButton(android.R.string.cancel) { _, _ -> job?.cancel() }
            .show()

        val target = File(File(activity.cacheDir, "updates"), "endoscope-update.apk")
        job = activity.lifecycleScope.launch {
            try {
                target.delete()
                checker.download(release, target) { percent ->
                    if (percent >= 0) {
                        progressBar.isIndeterminate = false
                        progressBar.progress = percent
                        label.text = activity.getString(R.string.update_downloading_percent, percent)
                    }
                }
                dialog.dismiss()
                val problem = verify(target)
                if (problem != null) {
                    target.delete()
                    showError(problem)
                } else {
                    install(target)
                }
            } catch (e: CancellationException) {
                dialog.dismiss()
                target.delete()
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Échec du téléchargement de la mise à jour", e)
                dialog.dismiss()
                target.delete()
                showError(activity.getString(R.string.update_download_failed))
            }
        }
    }

    /** Retourne un message d'erreur si l'APK ne peut pas remplacer l'application installée. */
    private fun verify(apk: File): String? {
        val pm = activity.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val archive = pm.getPackageArchiveInfo(apk.path, flags)
            ?: return activity.getString(R.string.update_invalid_apk)
        if (archive.packageName != activity.packageName) {
            return activity.getString(R.string.update_invalid_apk)
        }
        val installed = pm.getPackageInfo(activity.packageName, flags)
        if (longVersionCode(archive) <= longVersionCode(installed)) {
            return activity.getString(R.string.update_not_newer)
        }
        // Android refuserait de toute façon un APK signé par une autre clé ;
        // ce contrôle donne simplement un message clair. Si le certificat de l'archive
        // n'est pas lisible sur cette version d'Android, on laisse l'installateur trancher.
        // Après une rotation de clé, l'historique signé de l'APK contient l'ancienne clé :
        // il suffit donc que la clé actuelle de l'application installée y figure.
        val remoteCerts = digests(archive.signingInfo?.let(::certificateHistory))
        val localCerts = digests(installed.signingInfo?.apkContentsSigners)
        if (remoteCerts.isNotEmpty() && localCerts.isNotEmpty() && !remoteCerts.containsAll(localCerts)) {
            return activity.getString(R.string.update_signature_mismatch)
        }
        return null
    }

    private fun install(apk: File) {
        if (!activity.packageManager.canRequestPackageInstalls()) {
            pendingApk = apk
            AlertDialog.Builder(activity)
                .setTitle(R.string.update_permission_title)
                .setMessage(R.string.update_permission_message)
                .setPositiveButton(R.string.update_open_settings) { _, _ ->
                    val intent = Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${activity.packageName}")
                    )
                    try {
                        activity.startActivity(intent)
                    } catch (e: ActivityNotFoundException) {
                        showError(activity.getString(R.string.update_permission_message))
                    }
                }
                .setNegativeButton(android.R.string.cancel) { _, _ -> pendingApk = null }
                .show()
            return
        }
        launchInstaller(apk)
    }

    private fun launchInstaller(apk: File) {
        val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.updates", apk)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, APK_MIME)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            activity.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            showError(activity.getString(R.string.update_download_failed))
        }
    }

    private fun showError(message: String) {
        if (activity.isFinishing || activity.isDestroyed) return
        AlertDialog.Builder(activity)
            .setTitle(R.string.update_error_title)
            .setMessage(message)
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun longVersionCode(info: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode
        else @Suppress("DEPRECATION") info.versionCode.toLong()

    /** Clé actuelle et clés précédentes attestées par une rotation. */
    private fun certificateHistory(info: SigningInfo): Array<Signature>? =
        if (info.hasMultipleSigners()) info.apkContentsSigners else info.signingCertificateHistory

    private fun digests(signatures: Array<Signature>?): Set<String> {
        val sha256 = MessageDigest.getInstance("SHA-256")
        return signatures.orEmpty().map { signature ->
            sha256.digest(signature.toByteArray()).joinToString("") { "%02x".format(it) }
        }.toSet()
    }

    companion object {
        private const val TAG = "AppUpdater"
        private const val PREFS = "app_updater"
        private const val KEY_LAST_CHECK = "last_check"
        private const val KEY_SKIPPED_TAG = "skipped_tag"
        private const val CHECK_INTERVAL_MS = 60L * 60 * 1000
        private const val MAX_NOTES_CHARS = 1500
        private const val APK_MIME = "application/vnd.android.package-archive"
    }
}
