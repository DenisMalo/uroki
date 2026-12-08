package ru.mylessons.widget;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.Bundle;
import android.widget.RemoteViews;

/** Обновляет виджеты на рабочем столе: рисует картинку нужного размера и планирует следующее обновление. */
public final class WidgetUpdater {
    public static final String ACTION_TICK = "ru.mylessons.widget.TICK";

    private WidgetUpdater() {}

    public static void updateAll(Context ctx) {
        AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
        int[] ids = mgr.getAppWidgetIds(new ComponentName(ctx, ScheduleWidget.class));
        if (ids == null || ids.length == 0) {
            cancel(ctx);
            return;
        }
        long now = System.currentTimeMillis();

        for (int id : ids) {
            // размер этого виджета (портрет): ширина = MIN_WIDTH, высота = MAX_HEIGHT
            Bundle o = mgr.getAppWidgetOptions(id);
            int w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0);
            int h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0);
            if (w <= 0 || h <= 0) {
                w = 300;
                h = 140;
            } else {
                Store.setMeasured(ctx, BgImages.category(w), w, h);
            }

            Bitmap bmp = WidgetRenderer.render(ctx, w, h, now);
            RemoteViews v = new RemoteViews(ctx.getPackageName(), R.layout.widget_layout);
            v.setImageViewBitmap(R.id.img, bmp);

            // нажатие на виджет — запись ДЗ (или список домашки вне уроков)
            Intent open = new Intent(ctx, HomeworkActivity.class)
                    .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
            v.setOnClickPendingIntent(R.id.root, PendingIntent.getActivity(ctx, 1, open,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
            mgr.updateAppWidget(id, v);
        }
        schedule(ctx, WidgetRenderer.nextUpdate(ctx, now));
    }

    // ---------- будильник для обновления ----------

    private static PendingIntent tickIntent(Context ctx) {
        Intent i = new Intent(ctx, ScheduleWidget.class).setAction(ACTION_TICK);
        return PendingIntent.getBroadcast(ctx, 0, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static void schedule(Context ctx, long at) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        PendingIntent pi = tickIntent(ctx);
        // RTC (не WAKEUP): телефон не будится ради виджета, обновление придёт при включении экрана
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()) {
            am.setExact(AlarmManager.RTC, at, pi);
        } else {
            am.set(AlarmManager.RTC, at, pi);
        }
    }

    public static void cancel(Context ctx) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am != null) am.cancel(tickIntent(ctx));
    }
}
