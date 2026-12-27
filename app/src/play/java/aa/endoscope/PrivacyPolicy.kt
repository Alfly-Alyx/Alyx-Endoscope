package aa.endoscope

import android.view.Menu
import android.view.MenuItem
import androidx.appcompat.app.AlertDialog
import com.google.android.material.appbar.MaterialToolbar

/**
 * Politique de confidentialité consultable dans l'application, comme l'exige Google Play.
 * Le texte est embarqué : cette variante n'a pas accès à Internet.
 */
object PrivacyPolicy {
    fun addTo(toolbar: MaterialToolbar) {
        toolbar.menu.add(Menu.NONE, Menu.NONE, Menu.NONE, R.string.privacy_policy_title)
            .setShowAsActionFlags(MenuItem.SHOW_AS_ACTION_NEVER)
            .setOnMenuItemClickListener {
                AlertDialog.Builder(toolbar.context)
                    .setTitle(R.string.privacy_policy_title)
                    .setMessage(R.string.privacy_policy_text)
                    .setPositiveButton(android.R.string.ok, null)
                    .show()
                true
            }
    }
}
