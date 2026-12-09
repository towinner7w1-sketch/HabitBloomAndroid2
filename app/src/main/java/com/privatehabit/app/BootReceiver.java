package com.privatehabit.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Restores every reminder after the device restarts or the app is updated.
 *
 * Alarms live only in the AlarmManager, which the system clears on reboot, so the app has to
 * register them again without waiting for the user to open it.
 */
public class BootReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context c, Intent i) {
        if (c == null || i == null) return;
        String action = i.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            HabitStore.rescheduleAll(c);
            HabitWidget.refresh(c);
        }
    }
}
