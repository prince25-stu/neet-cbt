package io.github.prince25stu.bephaedra

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent

/**
 * Device admin with no policies. While it is active Android won't uninstall the app; admin must be
 * switched off first (Settings → Security → Device admin apps), and Focus mode blocks that page.
 */
class AdminReceiver : DeviceAdminReceiver() {
    companion object {
        fun component(c: Context) = ComponentName(c, AdminReceiver::class.java)
        fun on(c: Context) = (c.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager).isAdminActive(component(c))
    }

    override fun onDisableRequested(context: Context, intent: Intent): CharSequence =
        "Device admin band karne par Be Phaedra uninstall ho sakta hai aur Focus mode ki suraksha kam ho jayegi."
}
