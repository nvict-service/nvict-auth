package nl.nvict.auth

import android.content.Intent

/**
 * Koppeling met IDP lite op hetzelfde toestel. NVict Auth vraagt IDP lite om een klant te laten kiezen en
 * krijgt alleen de naam en de Klant-id terug; IDP lite kan NVict Auth openen met de codes van één klant.
 * Er gaan nooit codes of sleutels naar IDP lite.
 */
object IdpLink {
    /** IDP lite staat op dit toestel. Zonder IDP lite toont NVict Auth niets over klanten. */
    fun installed(context: android.content.Context): Boolean = try {
        context.packageManager.getPackageInfo(IDP_PACKAGE, 0)
        true
    } catch (e: Exception) {
        false
    }

    const val IDP_PACKAGE = "nl.nvict.idplite"

    /** IDP lite: klant kiezen (alleen voor NVict Auth); antwoord in [EXTRA_ID] en [EXTRA_NAME]. */
    const val ACTION_PICK = "nl.nvict.idplite.action.PICK_CLIENT"

    /** NVict Auth: de codes van één klant tonen ([EXTRA_ID], [EXTRA_NAME]). */
    const val ACTION_SHOW = "nl.nvict.auth.action.SHOW_CLIENT"

    const val EXTRA_ID = "client_id"
    const val EXTRA_NAME = "client_name"

    fun pickIntent(): Intent = Intent(ACTION_PICK).setPackage(IDP_PACKAGE)
}
