package ru.mylessons.widget;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;

public class ScheduleWidget extends AppWidgetProvider {

    @Override
    public void onUpdate(Context ctx, AppWidgetManager mgr, int[] ids) {
        WidgetUpdater.updateAll(ctx);
    }

    @Override
    public void onReceive(Context ctx, Intent intent) {
        super.onReceive(ctx, intent);
        String a = intent.getAction();
        if (a == null) return;
        switch (a) {
            case WidgetUpdater.ACTION_TICK:
            case Intent.ACTION_BOOT_COMPLETED:
            case Intent.ACTION_TIME_CHANGED:
            case Intent.ACTION_TIMEZONE_CHANGED:
            case Intent.ACTION_MY_PACKAGE_REPLACED:
                WidgetUpdater.updateAll(ctx);
                break;
            default:
                break;
        }
    }

    @Override
    public void onAppWidgetOptionsChanged(Context ctx, AppWidgetManager mgr, int id, android.os.Bundle opts) {
        // размер виджета изменили — перерисовать в нужном варианте
        WidgetUpdater.updateAll(ctx);
    }

    @Override
    public void onDisabled(Context ctx) {
        WidgetUpdater.cancel(ctx);
    }
}
