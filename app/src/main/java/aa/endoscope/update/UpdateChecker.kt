package aa.endoscope.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Release GitHub contenant un APK plus récent que la version installée. */
data class ReleaseInfo(
    val tag: String,
    val notes: String,
    val apkName: String,
    val apkUrl: String,
    val apkSize: Long,
)

/**
 * Interroge l'API publique GitHub (sans jeton : 60 requêtes/heure par adresse IP,
 * largement suffisant pour une vérification au démarrage).
 */
class UpdateChecker(private val repo: String) {

    /** Retourne la dernière release si elle est plus récente que [currentVersion], sinon null. */
    suspend fun findUpdate(currentVersion: String): ReleaseInfo? = withContext(Dispatchers.IO) {
        val connection = open("https://api.github.com/repos/$repo/releases/latest").apply {
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        }
        try {
            // 404 : aucune release publiée pour l'instant.
            if (connection.responseCode == HttpURLConnection.HTTP_NOT_FOUND) return@withContext null
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                throw IOException("GitHub a répondu ${connection.responseCode}")
            }
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            parse(body, currentVersion)
        } finally {
            connection.disconnect()
        }
    }

    /** Télécharge l'APK dans [target] en signalant la progression (0..100, ou -1 si taille inconnue). */
    suspend fun download(release: ReleaseInfo, target: File, onProgress: (Int) -> Unit) =
        withContext(Dispatchers.IO) {
            target.parentFile?.mkdirs()
            val partial = File(target.path + ".part")
            // L'URL de l'asset redirige vers le stockage de GitHub ; HttpURLConnection suit
            // les redirections HTTPS → HTTPS.
            val connection = open(release.apkUrl).apply {
                setRequestProperty("Accept", "application/octet-stream")
            }
            try {
                if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                    throw IOException("Téléchargement refusé (${connection.responseCode})")
                }
                val total = connection.contentLengthLong.takeIf { it > 0 } ?: release.apkSize
                var done = 0L
                var lastPercent = -2
                connection.inputStream.use { input ->
                    partial.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            done += read
                            val percent = if (total > 0) (done * 100 / total).toInt() else -1
                            if (percent != lastPercent) {
                                lastPercent = percent
                                withContext(Dispatchers.Main) { onProgress(percent) }
                            }
                        }
                    }
                }
                if (total > 0 && done != total) throw IOException("Téléchargement incomplet")
                if (!partial.renameTo(target)) throw IOException("Impossible d'enregistrer l'APK")
            } finally {
                connection.disconnect()
                partial.delete()
            }
        }

    private fun open(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Endoscope-Android-Updater")
        }

    private fun parse(json: String, currentVersion: String): ReleaseInfo? {
        val release = JSONObject(json)
        if (release.optBoolean("draft") || release.optBoolean("prerelease")) return null
        val tag = release.optString("tag_name")
        if (!UpdateVersion.isNewer(tag, currentVersion)) return null
        val assets = release.optJSONArray("assets") ?: return null
        val byName = (0 until assets.length()).map { assets.getJSONObject(it) }
            .associateBy { it.optString("name") }
        val apkName = UpdateVersion.pickApk(byName.keys.toList()) ?: return null
        val asset = byName.getValue(apkName)
        return ReleaseInfo(
            tag = tag,
            notes = release.optString("body").trim(),
            apkName = apkName,
            apkUrl = asset.optString("browser_download_url"),
            apkSize = asset.optLong("size", -1L),
        )
    }
}
