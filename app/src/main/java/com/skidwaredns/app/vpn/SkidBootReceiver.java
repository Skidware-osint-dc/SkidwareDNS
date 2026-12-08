package com.skidwaredns.app.vpn;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Boot only — script-control broadcasts live on {@link SkidAutomationReceiver} with a signature permission. */
public final class SkidBootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        new SkidAutomationReceiver().onReceive(context, intent);
    }
}
