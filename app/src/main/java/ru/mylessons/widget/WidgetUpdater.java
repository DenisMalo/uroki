package ru.mylessons.widget;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.os.SystemClock;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.util.List;
import java.util.Locale;

/** Рисует виджет и планирует следующее обновление. */
public final class WidgetUpdater {
    public static final String ACTION_TICK = "ru.mylessons.widget.TICK";

    private static final int BLUE = Color.parseColor("#0A84FF");
    private static final int ORANGE = Color.parseColor("#FF9F0A");
    private static final int GREEN = Color.parseColor("#30D158");
    private static final int GREY = Color.parseColor("#8E8E93");
    private static final int DIM = Color.parseColor("#636366");
    private static final int TEXT = Color.parseColor("#E5E5EA");
    private static final Locale RU = Locale.forLanguageTag("ru");

    private static final int[] LINES = {
            R.id.l0, R.id.l1, R.id.l2, R.id.l3, R.id.l4, R.id.l5, R.id.l6, R.id.l7, R.id.l8
    };

    private WidgetUpdater() {}

    public static void updateAll(Context ctx) {
        AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
        int[] ids = mgr.getAppWidgetIds(new ComponentName(ctx, ScheduleWidget.class));
        if (ids == null || ids.length == 0) {
            cancel(ctx);
            return;
        }

        ZoneId zone = ZoneId.systemDefault();
        LocalDate today = LocalDate.now(zone);
        long dayStart = today.atStartOfDay(zone).toInstant().toEpochMilli();
        long now = System.currentTimeMillis();

        List<Lesson> lessons = Store.getSchedule(ctx, today);
        List<int[]> bells = Store.getBells(ctx, today);
        int base = Store.firstNumber(ctx, today);
        Calc.State st = Calc.compute(lessons, bells, dayStart, now);

        RemoteViews v = build(ctx, today, lessons, bells, base, st, dayStart, now);
        mgr.updateAppWidget(ids, v);
        schedule(ctx, st.nextUpdateAt);
    }

    private static RemoteViews build(Context ctx, LocalDate today, List<Lesson> lessons,
                                     List<int[]> bells, int base, Calc.State st, long dayStart, long now) {
        RemoteViews v = new RemoteViews(ctx.getPackageName(), R.layout.widget_layout);

        Intent open = new Intent(ctx, MainActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        v.setOnClickPendingIntent(R.id.root, PendingIntent.getActivity(ctx, 1, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));

        v.setTextViewText(R.id.day,
                today.getDayOfWeek().getDisplayName(TextStyle.FULL_STANDALONE, RU).toUpperCase(RU));

        SpannableStringBuilder info = new SpannableStringBuilder();
        String title;
        String caption = "";
        String value = "";
        boolean ring = true;

        switch (st.kind) {
            case Calc.LESSON: {
                Lesson cur = lessons.get(st.index);
                if (!cur.room.isEmpty()) append(info, "каб. " + cur.room + "  ", GREY, false);
                append(info, "УРОК " + (st.index + base), BLUE, true);
                title = cur.name;
                caption = "Далее:";
                value = st.nextIndex >= 0 ? lessons.get(st.nextIndex).label() : "Последний урок";
                break;
            }
            case Calc.BREAK:
            case Calc.BEFORE: {
                Lesson up = lessons.get(st.index);
                if (st.kind == Calc.BEFORE) {
                    append(info, "ДО ПЕРВОГО УРОКА", GREEN, true);
                } else {
                    append(info, st.window ? "ОКНО" : "ПЕРЕМЕНА", ORANGE, true);
                }
                String where = "  урок " + (st.index + base)
                        + (up.room.isEmpty() ? "" : " · каб. " + up.room);
                append(info, where, GREY, false);
                title = up.name;
                caption = "Потом:";
                value = st.nextIndex >= 0 ? lessons.get(st.nextIndex).label() : "Последний урок";
                break;
            }
            case Calc.AFTER: {
                append(info, "УРОКИ ЗАКОНЧИЛИСЬ", GREEN, true);
                title = "Свободен!";
                ring = false;
                List<Lesson> tmr = Store.getSchedule(ctx, today.plusDays(1));
                Lesson first = firstReal(tmr);
                if (first != null) {
                    caption = "Завтра первым:";
                    value = first.label();
                } else {
                    value = "Отдыхай";
                }
                break;
            }
            default: {
                ring = false;
                if (lessons == null) {
                    append(info, "НЕ ЗАДАНО", GREY, true);
                    title = "Нет расписания";
                    value = "Нажми, чтобы расставить";
                } else {
                    append(info, "СЕГОДНЯ", GREY, true);
                    title = "Уроков нет";
                    value = "Отдыхай";
                }
            }
        }

        v.setTextViewText(R.id.info, info);
        v.setTextViewText(R.id.title, title);
        v.setTextViewText(R.id.caption, caption);
        v.setViewVisibility(R.id.caption, caption.isEmpty() ? View.GONE : View.VISIBLE);
        v.setTextViewText(R.id.value, value);

        if (ring) {
            v.setViewVisibility(R.id.ringBox, View.VISIBLE);
            boolean orange = st.kind == Calc.BREAK;
            int p = Calc.ringProgress(st);
            v.setViewVisibility(R.id.ringBlue, orange ? View.GONE : View.VISIBLE);
            v.setViewVisibility(R.id.ringOrange, orange ? View.VISIBLE : View.GONE);
            v.setProgressBar(orange ? R.id.ringOrange : R.id.ringBlue, 1000, p, false);
            v.setChronometer(R.id.timer, SystemClock.elapsedRealtime() + st.remainingMs, null, true);
            v.setChronometerCountDown(R.id.timer, true);
            v.setTextViewTextSize(R.id.timer, TypedValue.COMPLEX_UNIT_SP,
                    st.remainingMs >= 3_600_000L ? 9 : 13);
        } else {
            v.setViewVisibility(R.id.ringBox, View.GONE);
            v.setChronometer(R.id.timer, SystemClock.elapsedRealtime(), null, false);
        }

        // список уроков справа
        int n = lessons == null ? 0 : lessons.size();
        float size = n <= 6 ? 13 : (n <= 8 ? 12 : 11);
        for (int i = 0; i < LINES.length; i++) {
            if (i >= n) {
                v.setViewVisibility(LINES[i], View.GONE);
                continue;
            }
            v.setViewVisibility(LINES[i], View.VISIBLE);
            v.setTextViewTextSize(LINES[i], TypedValue.COMPLEX_UNIT_SP, size);
            v.setTextViewText(LINES[i], line(lessons.get(i), i, base, bells, st, dayStart, now));
        }
        return v;
    }

    private static CharSequence line(Lesson l, int i, int base, List<int[]> bells, Calc.State st,
                                     long dayStart, long now) {
        boolean current = st.kind == Calc.LESSON && st.index == i;
        boolean upcoming = (st.kind == Calc.BREAK || st.kind == Calc.BEFORE) && st.index == i;
        boolean past = i >= bells.size() || now >= dayStart + bells.get(i)[1] * 1000L;

        int numColor = current ? BLUE : (past ? DIM : GREY);
        int nameColor = current ? BLUE : (past ? DIM : TEXT);

        SpannableStringBuilder b = new SpannableStringBuilder();
        append(b, (i + base) + ".", numColor, false);
        append(b, l.isEmpty() ? "—" : l.name, nameColor, current || upcoming);
        if (!l.room.isEmpty() && !l.isEmpty()) {
            int s = b.length();
            b.append(" (").append(l.room).append(")");
            b.setSpan(new ForegroundColorSpan(past ? DIM : GREY), s, b.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            b.setSpan(new RelativeSizeSpan(0.85f), s, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return b;
    }

    private static void append(SpannableStringBuilder b, String text, int color, boolean bold) {
        int s = b.length();
        b.append(text);
        b.setSpan(new ForegroundColorSpan(color), s, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (bold) b.setSpan(new StyleSpan(Typeface.BOLD), s, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private static Lesson firstReal(List<Lesson> list) {
        if (list == null) return null;
        for (Lesson l : list) if (!l.isEmpty()) return l;
        return null;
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
