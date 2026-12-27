package aa.endoscope.update

import androidx.appcompat.app.AppCompatActivity

/**
 * Variante Google Play : les mises à jour passent uniquement par le Play Store, dont les
 * règles interdisent à une application de se mettre à jour par un autre moyen.
 */
@Suppress("UNUSED_PARAMETER")
class AppUpdater(activity: AppCompatActivity) {
    fun checkOnStartup() = Unit
    fun onResume() = Unit
}
