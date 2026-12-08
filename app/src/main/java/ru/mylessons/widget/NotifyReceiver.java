package ru.mylessons.widget;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Срабатывает в назначенное время и после перезагрузки. */
public class NotifyReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        if (Notify.ACTION.equals(intent.getAction())) Notify.post(c);
        Notify.schedule(c);
    }
}
