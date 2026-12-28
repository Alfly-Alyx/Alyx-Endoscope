package aa.endoscope.update

/**
 * Logique pure (sans dépendance Android) pour comparer les versions et choisir
 * le fichier APK d'une release GitHub. Testée dans UpdateVersionTest.
 */
object UpdateVersion {

    /**
     * Transforme « v0.13.0 », « 0.13 » ou « 0.13.0-beta » en liste d'entiers.
     * Retourne null si la chaîne ne commence pas par un numéro de version.
     */
    fun parse(raw: String): List<Int>? {
        val cleaned = raw.trim().removePrefix("v").removePrefix("V")
        val core = cleaned.takeWhile { it.isDigit() || it == '.' }.trimEnd('.')
        if (core.isEmpty()) return null
        val parts = core.split('.')
        if (parts.any { it.isEmpty() }) return null
        return parts.map { it.toIntOrNull() ?: return null }
    }

    /** Compare deux versions déjà analysées ; les composantes absentes valent 0. */
    fun compare(a: List<Int>, b: List<Int>): Int {
        val size = maxOf(a.size, b.size)
        for (i in 0 until size) {
            val diff = a.getOrElse(i) { 0 }.compareTo(b.getOrElse(i) { 0 })
            if (diff != 0) return diff
        }
        return 0
    }

    /** Vrai seulement si [remote] est strictement plus récente que [current]. */
    fun isNewer(remote: String, current: String): Boolean {
        val r = parse(remote) ?: return false
        val c = parse(current) ?: return false
        return compare(r, c) > 0
    }

    /**
     * Choisit le premier fichier .apk parmi les noms d'assets d'une release, en écartant
     * celui des boutiques (« Endoscope-store-X.Y.Z.apk »), qui n'a pas la mise à jour intégrée.
     */
    fun pickApk(assetNames: List<String>): String? =
        assetNames.firstOrNull {
            it.endsWith(".apk", ignoreCase = true) && !it.contains("-store-", ignoreCase = true)
        }
}
