package aa.endoscope

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.Executors

/**
 * Copie des réglages dans le dossier d'enregistrement choisi par l'utilisateur.
 *
 * Changer de version oblige à désinstaller quand la signature diffère (F-Droid signe avec sa
 * propre clé), ce qui efface les données internes. De même, jusqu'à la 0.14.0, l'application
 * avait un autre identifiant et ses données ne sont pas partagées. Ce fichier, lui, reste dans
 * le dossier ; il est relu quand le même dossier est choisi dans la nouvelle installation.
 */
object SettingsBackup {
    private const val TAG = "SettingsBackup"
    private const val FILE_NAME = "Endoscope_settings.json"
    private const val MIME_TYPE = "application/json"
    private const val FORMAT_VERSION = 1

    private enum class Type { INT, FLOAT, STRING }

    /**
     * Réglages sauvegardés, par fichier de préférences. Tout nouveau réglage est à ajouter ici.
     * Une clé vaut aussi pour ses variantes par caméra (« clé_vendeur_produit »).
     */
    private val SETTINGS = mapOf(
        "appearance" to mapOf("selected_appearance" to Type.INT),
        "user_settings" to mapOf(
            "capture_mode" to Type.INT,
            "radial_coefficient" to Type.FLOAT,
            "resolution_width" to Type.INT,
            "resolution_height" to Type.INT,
            "image_format" to Type.INT,
            "camera_vendor_id" to Type.INT,
            "camera_product_id" to Type.INT
        ),
        "capture_comments" to mapOf("current_comment" to Type.STRING)
    )

    /** Contenu du fichier : réglages par fichier de préférences, et clichés sans leur URI. */
    internal data class Content(
        val preferences: Map<String, Map<String, Any>>,
        val media: List<MediaRecord>
    )

    private val executor = Executors.newSingleThreadExecutor()
    private var savedFolder: Uri? = null
    private var savedFile: Uri? = null
    private var savedText: String? = null

    /** Enregistre la copie si elle a changé. Sans dossier choisi, ne fait rien. */
    fun saveInBackground(context: Context) {
        val appContext = context.applicationContext
        executor.execute {
            try {
                save(appContext)
            } catch (e: Exception) {
                Log.w(TAG, "Copie des réglages impossible", e)
            }
        }
    }

    @Synchronized
    private fun save(context: Context) {
        val folder = MediaRepository.selectedFolder(context) ?: return
        val text = encode(
            Content(
                SETTINGS.keys.associateWith { name ->
                    context.getSharedPreferences(name, 0).all
                        .mapNotNull { (key, value) -> value?.let { key to it } }.toMap()
                },
                MediaRepository.list(context)
            )
        )
        if (folder != savedFolder) forgetSavedFile()
        if (text == savedText) return
        val file = savedFile
            ?: children(context, folder)[FILE_NAME]
            ?: DocumentsContract.createDocument(
                context.contentResolver, folderDocument(folder), MIME_TYPE, FILE_NAME
            )
            ?: throw IOException("Création de $FILE_NAME refusée")
        // En cas d'échec (fichier supprimé, par exemple), la prochaine copie repart de zéro.
        forgetSavedFile()
        (context.contentResolver.openOutputStream(file, "wt")
            ?: throw IOException("Écriture de $FILE_NAME refusée"))
            .use { it.write(text.toByteArray()) }
        savedFolder = folder
        savedFile = file
        savedText = text
    }

    /**
     * Adopte [folder] comme dossier d'enregistrement et y reprend une copie éventuelle.
     *
     * Les réglages ne sont repris que pour le premier dossier choisi depuis l'installation :
     * ensuite, ceux de l'application font foi. Les commentaires des clichés que la galerie
     * ne connaît pas encore sont toujours repris. Renvoie vrai si des réglages sont repris.
     */
    @Synchronized
    fun adoptFolder(context: Context, folder: Uri): Boolean {
        val firstFolder = MediaRepository.selectedFolder(context) == null
        val files = children(context, folder)
        val content = files[FILE_NAME]?.let { file ->
            val stream = context.contentResolver.openInputStream(file)
                ?: throw IOException("Lecture de $FILE_NAME refusée")
            decode(stream.bufferedReader().use { it.readText() })
        }
        var restored = false
        if (content != null) {
            if (firstFolder) {
                content.preferences.forEach { (name, values) -> restore(context, name, values) }
                restored = content.preferences.values.any { it.isNotEmpty() }
            }
            MediaRepository.addMissing(context, content.media.mapNotNull { record ->
                files[record.displayName]?.let { record.copy(uri = it.toString()) }
            })
        }
        // En dernier : tant que le dossier n'est pas enregistré, la copie ne peut pas être écrasée.
        MediaRepository.selectFolder(context, folder)
        forgetSavedFile()
        return restored
    }

    private fun restore(context: Context, name: String, values: Map<String, Any>) {
        val editor = context.getSharedPreferences(name, 0).edit()
        values.forEach { (key, value) ->
            when (value) {
                is Int -> editor.putInt(key, value)
                is Float -> editor.putFloat(key, value)
                is String -> editor.putString(key, value)
            }
        }
        editor.commit()
    }

    private fun forgetSavedFile() {
        savedFolder = null
        savedFile = null
        savedText = null
    }

    private fun folderDocument(folder: Uri): Uri =
        DocumentsContract.buildDocumentUriUsingTree(folder, DocumentsContract.getTreeDocumentId(folder))

    /** Fichiers du dossier, par nom, lus en une seule requête. */
    private fun children(context: Context, folder: Uri): Map<String, Uri> {
        val query = DocumentsContract.buildChildDocumentsUriUsingTree(
            folder, DocumentsContract.getTreeDocumentId(folder)
        )
        val columns = arrayOf(
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_DOCUMENT_ID
        )
        val cursor = context.contentResolver.query(query, columns, null, null, null)
            ?: throw IOException("Dossier inaccessible")
        return cursor.use {
            buildMap {
                while (it.moveToNext()) {
                    val name = it.getString(0) ?: continue
                    put(name, DocumentsContract.buildDocumentUriUsingTree(folder, it.getString(1)))
                }
            }
        }
    }

    internal fun encode(content: Content): String {
        val preferences = JSONObject()
        SETTINGS.forEach { (name, types) ->
            val values = JSONObject()
            content.preferences[name].orEmpty().toSortedMap().forEach { (key, value) ->
                if (typeOf(types, key) != null) values.put(key, value)
            }
            preferences.put(name, values)
        }
        val media = JSONArray()
        content.media.forEach { record ->
            media.put(
                JSONObject()
                    .put("name", record.displayName)
                    .put("mimeType", record.mimeType)
                    .put("capturedAt", record.capturedAt)
                    .put("comment", record.comment)
                    .put("hasEmbeddedStamp", record.hasEmbeddedStamp)
                    .put("embeddedComment", record.embeddedComment)
            )
        }
        return JSONObject()
            .put("version", FORMAT_VERSION)
            .put("preferences", preferences)
            .put("media", media)
            .toString()
    }

    /** Null si le texte n'est pas une copie lisible. Les valeurs inattendues sont ignorées. */
    internal fun decode(text: String): Content? = runCatching {
        val root = JSONObject(text)
        if (root.getInt("version") != FORMAT_VERSION) return null
        val stored = root.getJSONObject("preferences")
        val preferences = SETTINGS.mapValues { (name, types) ->
            val values = stored.optJSONObject(name) ?: JSONObject()
            buildMap<String, Any> {
                values.keys().forEach { key ->
                    val value = values.get(key)
                    when (typeOf(types, key)) {
                        Type.INT -> (value as? Number)?.let { put(key, it.toInt()) }
                        Type.FLOAT -> (value as? Number)?.let { put(key, it.toFloat()) }
                        Type.STRING -> (value as? String)?.let { put(key, it) }
                        null -> Unit
                    }
                }
            }
        }
        val media = root.optJSONArray("media") ?: JSONArray()
        Content(preferences, (0 until media.length()).map { index ->
            val item = media.getJSONObject(index)
            MediaRecord(
                uri = "",
                mimeType = item.getString("mimeType"),
                capturedAt = item.getLong("capturedAt"),
                displayName = item.getString("name"),
                comment = item.optString("comment", ""),
                hasEmbeddedStamp = item.optBoolean("hasEmbeddedStamp", false),
                embeddedComment = item.optString("embeddedComment", "")
            )
        })
    }.getOrNull()

    private fun typeOf(types: Map<String, Type>, key: String): Type? =
        types.entries.firstOrNull { key == it.key || key.startsWith(it.key + "_") }?.value
}
