package ru.mylessons.widget;

import android.Manifest;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.format.TextStyle;
import java.util.List;
import java.util.Locale;

/** Вечернее уведомление «ДЗ на завтра» одним сообщением. */
public final class Notify {
    public static final String ACTION = "ru.mylessons.widget.NOTIFY";
    private static final String CHANNEL = "homework";
    private static final Locale RU = Locale.forLanguageTag("ru");

    private Notify() {}

    private static PendingIntent alarmIntent(Context c) {
        Intent i = new Intent(c, NotifyReceiver.class).setAction(ACTION);
        return PendingIntent.getBroadcast(c, 2, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** Запланировать ближайшее уведомление (или снять, если выключено). */
    public static void schedule(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        PendingIntent pi = alarmIntent(c);
        am.cancel(pi);
        if (!Store.notifOn(c)) return;

        ZonedDateTime now = ZonedDateTime.now();
        ZonedDateTime at = now.toLocalDate().atStartOfDay(now.getZone()).plusMinutes(Store.notifTime(c));
        if (!at.isAfter(now)) at = at.plusDays(1);
        long ms = at.toInstant().toEpochMilli();

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, pi);
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, pi);
        }
    }

    /** Показать уведомление про ДЗ на завтра (если что-то задано). */
    public static void post(Context c) {
        if (!Store.notifOn(c)) return;
        if (Build.VERSION.SDK_INT >= 33
                && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) return;

        HwStore.reconcile(c); // невыполненное ДЗ уже переехало на следующий урок
        LocalDate tomorrow = LocalDate.now().plusDays(1);
        List<HwLogic.Homework> list = HwStore.forNotification(c, tomorrow);
        if (list.isEmpty()) return;

        StringBuilder body = new StringBuilder();
        for (HwLogic.Homework h : list) {
            if (body.length() > 0) body.append('\n');
            body.append(h.subject).append(": ");
            if (h.text.isEmpty()) body.append("см. фото");
            else body.append(h.text);
            if (!h.photos.isEmpty() && !h.text.isEmpty()) body.append(" 📷");
        }
        String day = tomorrow.getDayOfWeek().getDisplayName(TextStyle.FULL, RU);
        String title = "ДЗ на завтра, " + day;
        String shortText = list.size() == 1 ? body.toString()
                : list.size() + " " + plural(list.size()) + ": "
                + list.get(0).subject + (list.size() > 1 ? ", " + list.get(1).subject : "")
                + (list.size() > 2 ? "…" : "");

        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Домашнее задание",
                NotificationManager.IMPORTANCE_DEFAULT));

        Intent open = new Intent(c, MainActivity.class)
                .putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_HW)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(c, 3, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification n = new Notification.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.ic_notify)
                .setColor(0xFF0A84FF)
                .setContentTitle(title)
                .setContentText(shortText)
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build();
        nm.notify(1, n);
    }

    private static String plural(int n) {
        int m10 = n % 10, m100 = n % 100;
        if (m10 == 1 && m100 != 11) return "предмет";
        if (m10 >= 2 && m10 <= 4 && (m100 < 12 || m100 > 14)) return "предмета";
        return "предметов";
    }
}
