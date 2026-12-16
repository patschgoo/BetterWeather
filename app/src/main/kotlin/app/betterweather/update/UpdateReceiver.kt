package app.betterweather.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Android's answer to an update install, and "this app was just updated". */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) Updater.onUpdated(context)
        else Updater.onInstallStatus(context, intent)
    }
}
