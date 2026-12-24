package dev.link06.carcontrol;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public final class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if (KeyVault.preferences(context, "link06_settings").getBoolean("passive_enabled", false)
                && KeyProfile.getActive(context).isValid()) {
            BleKeyService.connect(context);
        }
    }
}
