package com.bateria.salud

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action == Intent.ACTION_BOOT_COMPLETED &&
            c.getSharedPreferences("cfg", Context.MODE_PRIVATE).getBoolean("screen", true)
        ) {
            ChargeService.start(c)
        }
    }
}
