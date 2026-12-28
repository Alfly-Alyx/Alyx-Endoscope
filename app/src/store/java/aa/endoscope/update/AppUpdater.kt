package aa.endoscope.update

import androidx.appcompat.app.AppCompatActivity

/**
 * Variante boutiques : les mises à jour passent uniquement par la boutique. Google Play
 * interdit à une application de se mettre à jour par un autre moyen.
 */
@Suppress("UNUSED_PARAMETER")
class AppUpdater(activity: AppCompatActivity) {
    fun checkOnStartup() = Unit
    fun onResume() = Unit
}
