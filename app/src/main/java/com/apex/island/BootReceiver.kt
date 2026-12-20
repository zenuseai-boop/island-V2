package com.apex.island

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        S.init(c)
        if (i.action == Intent.ACTION_BOOT_COMPLETED && S.bool("enabled", false) && Settings.canDrawOverlays(c)) IslandService.start(c)
    }
}
