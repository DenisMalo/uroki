package ru.mylessons.widget;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.util.SizeF;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Рисует виджет (большой 4×2 и компактный 2×2) и планирует следующее обновление. */
public final class WidgetUpdater {
    public static final String ACTION_TICK = "ru.mylessons.widget.TICK";

    private static final Locale RU = Locale.forLanguageTag("ru");
    /** Ширина (dp), начиная с которой показываем большой вариант со списком. */
    private static final int WIDE_DP = 240;

    private static final int[] LINES = {
            R.id.l0, R.id.l1, R.id.l2, R.id.l3, R.id.l4, R.id.l5, R.id.l6, R.id.l7, R.id.l8
    };

    /** Цвета, вычисленные из настроек оформления. */
    private static final class Pal {
        final int accent, brk, green, text, title, sub, dim, track;

        Pal(Store.Look l) {
            accent = l.accent;
            brk = l.brk;
            green = 0xFF30D158;
            if (l.darkText) {
                title = 0xFF000000;
                text = 0xFF1C1C1E;
                sub = 0xFF6C6C70;
                dim = 0xFFAEAEB2;
                track = 0x33000000;
            } else {
                title = 0xFFFFFFFF;
                text = 0xFFE5E5EA;
                sub = 0xFF8E8E93;
                dim = 0xFF636366;
                track = 0x40FFFFFF;
            }
        }
    }

    /** Всё, что нужно для отрисовки одного кадра. */
    private static final class Frame {
        Context ctx;
        LocalDate today;
        List<Lesson> lessons;
        List<int[]> bells;
        int base;
        Calc.State st;
        long dayStart, now;
        Store.Look look;
        Pal pal;
    }

    private WidgetUpdater() {}

    public static void updateAll(Context ctx) {
        AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
        int[] ids = mgr.getAppWidgetIds(new ComponentName(ctx, ScheduleWidget.class));
        if (ids == null || ids.length == 0) {
            cancel(ctx);
            return;
        }

        Frame f = new Frame();
        f.ctx = ctx;
        ZoneId zone = ZoneId.systemDefault();
        f.today = LocalDate.now(zone);
        f.dayStart = f.today.atStartOfDay(zone).toInstant().toEpochMilli();
        f.now = System.currentTimeMillis();
        f.lessons = Store.getSchedule(ctx, f.today);
        f.bells = Store.getBells(ctx, f.today);
        f.base = Store.firstNumber(ctx, f.today);
        f.st = Calc.compute(f.lessons, f.bells, f.dayStart, f.now);
        f.look = Store.getLook(ctx);
        f.pal = new Pal(f.look);

        for (int id : ids) {
            // реальный размер этого виджета (в портретной ориентации): ширина = MIN_WIDTH, высота = MAX_HEIGHT
            Bundle o = mgr.getAppWidgetOptions(id);
            int w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0);
            int h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0);
            int cat = BgImages.category(w > 0 ? w : 300);
            if (w > 0 && h > 0) Store.setMeasured(ctx, cat, w, h);
            int wideCat = Math.max(1, cat); // широкий вариант — кадр 3×2 или 4×2

            RemoteViews v;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                // Android 12+: система сама выбирает вариант по размеру виджета
                Map<SizeF, RemoteViews> m = new HashMap<>();
                m.put(new SizeF(100f, 80f), build(f, false, 0));
                m.put(new SizeF(WIDE_DP, 80f), build(f, true, wideCat));
                v = new RemoteViews(m);
            } else {
                boolean wide = (w > 0 ? w : 300) >= WIDE_DP;
                v = build(f, wide, wide ? wideCat : 0);
            }
            mgr.updateAppWidget(id, v);
        }
        schedule(ctx, f.st.nextUpdateAt);
    }

    private static RemoteViews build(Frame f, boolean wide, int photoCat) {
        Context ctx = f.ctx;
        Calc.State st = f.st;
        List<Lesson> lessons = f.lessons;
        Pal c = f.pal;

        RemoteViews v = new RemoteViews(ctx.getPackageName(),
                wide ? R.layout.widget_layout : R.layout.widget_small);

        // нажатие на виджет — запись ДЗ (или список домашки вне уроков)
        Intent open = new Intent(ctx, HomeworkActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        v.setOnClickPendingIntent(R.id.root, PendingIntent.getActivity(ctx, 1, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));

        // фон: фото с затемнением или сплошной цвет
        int pc = f.look.photo ? BgImages.available(ctx, photoCat) : -1;
        if (pc >= 0) {
            v.setViewVisibility(R.id.bgPhoto, View.VISIBLE);
            v.setImageViewUri(R.id.bgPhoto, BgImages.uri(ctx, pc, f.look.photoVer));
            v.setInt(R.id.bg, "setColorFilter", 0xFF000000);
            v.setInt(R.id.bg, "setImageAlpha", Math.round(f.look.dim * 255 / 100f));
        } else {
            v.setViewVisibility(R.id.bgPhoto, View.GONE);
            v.setInt(R.id.bg, "setColorFilter", f.look.bg | 0xFF000000);
            v.setInt(R.id.bg, "setImageAlpha", Math.round(f.look.alpha * 255 / 100f));
        }

        v.setTextViewText(R.id.day,
                f.today.getDayOfWeek().getDisplayName(TextStyle.FULL_STANDALONE, RU).toUpperCase(RU));
        v.setTextColor(R.id.day, c.sub);
        v.setTextColor(R.id.title, c.title);
        v.setTextColor(R.id.caption, c.sub);
        v.setTextColor(R.id.value, c.title);
        v.setTextColor(R.id.timer, c.title);

        SpannableStringBuilder info = new SpannableStringBuilder();
        String title;
        String caption = "";
        String value = "";
        boolean ring = true;

        switch (st.kind) {
            case Calc.LESSON: {
                Lesson cur = lessons.get(st.index);
                if (!cur.room.isEmpty()) append(info, "каб. " + cur.room + "  ", c.sub, false);
                append(info, "УРОК " + (st.index + f.base), c.accent, true);
                title = cur.name;
                caption = "Далее:";
                value = st.nextIndex >= 0 ? lessons.get(st.nextIndex).label() : "Последний урок";
                break;
            }
            case Calc.BREAK:
            case Calc.BEFORE: {
                Lesson up = lessons.get(st.index);
                if (st.kind == Calc.BEFORE) {
                    append(info, wide ? "ДО ПЕРВОГО УРОКА" : "ДО УРОКОВ", c.green, true);
                } else {
                    append(info, st.window ? "ОКНО" : (wide ? "ПЕРЕМЕНА" : "ПЕРЕМ."), c.brk, true);
                }
                String where = "  " + (wide ? "урок " : "") + (st.index + f.base)
                        + (up.room.isEmpty() ? "" : " · каб. " + up.room);
                append(info, where, c.sub, false);
                title = up.name;
                caption = "Потом:";
                value = st.nextIndex >= 0 ? lessons.get(st.nextIndex).label() : "Последний урок";
                break;
            }
            case Calc.AFTER: {
                append(info, wide ? "УРОКИ ЗАКОНЧИЛИСЬ" : "ВСЁ НА СЕГОДНЯ", c.green, true);
                title = "Свободен!";
                ring = false;
                Lesson first = firstReal(Store.getSchedule(ctx, f.today.plusDays(1)));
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
                    append(info, "НЕ ЗАДАНО", c.sub, true);
                    title = "Нет расписания";
                    value = "Нажми, чтобы расставить";
                } else {
                    append(info, "СЕГОДНЯ", c.sub, true);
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
            boolean isBreak = st.kind == Calc.BREAK;
            int bar = isBreak ? R.id.ringOrange : R.id.ringBlue;
            v.setViewVisibility(R.id.ringBlue, isBreak ? View.GONE : View.VISIBLE);
            v.setViewVisibility(R.id.ringOrange, isBreak ? View.VISIBLE : View.GONE);
            v.setProgressBar(bar, 1000, Calc.ringProgress(st), false);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                v.setColorStateList(bar, "setProgressTintList",
                        ColorStateList.valueOf(isBreak ? c.brk : c.accent));
                v.setColorStateList(bar, "setProgressBackgroundTintList",
                        ColorStateList.valueOf(c.track));
            }
            v.setChronometer(R.id.timer, SystemClock.elapsedRealtime() + st.remainingMs, null, true);
            v.setChronometerCountDown(R.id.timer, true);
            float big = wide ? 13 : 11;
            v.setTextViewTextSize(R.id.timer, TypedValue.COMPLEX_UNIT_SP,
                    st.remainingMs >= 3_600_000L ? big - 4 : big);
        } else {
            v.setViewVisibility(R.id.ringBox, View.GONE);
            v.setChronometer(R.id.timer, SystemClock.elapsedRealtime(), null, false);
        }

        if (wide) {
            int n = lessons == null ? 0 : lessons.size();
            float size = n <= 6 ? 13 : (n <= 8 ? 12 : 11);
            for (int i = 0; i < LINES.length; i++) {
                if (i >= n) {
                    v.setViewVisibility(LINES[i], View.GONE);
                    continue;
                }
                v.setViewVisibility(LINES[i], View.VISIBLE);
                v.setTextViewTextSize(LINES[i], TypedValue.COMPLEX_UNIT_SP, size);
                v.setTextViewText(LINES[i], line(f, lessons.get(i), i));
            }
        }
        return v;
    }

    private static CharSequence line(Frame f, Lesson l, int i) {
        Calc.State st = f.st;
        Pal c = f.pal;
        boolean current = st.kind == Calc.LESSON && st.index == i;
        boolean upcoming = (st.kind == Calc.BREAK || st.kind == Calc.BEFORE) && st.index == i;
        boolean past = i >= f.bells.size() || f.now >= f.dayStart + f.bells.get(i)[1] * 1000L;

        int numColor = current ? c.accent : (past ? c.dim : c.sub);
        int nameColor = current ? c.accent : (past ? c.dim : c.text);

        SpannableStringBuilder b = new SpannableStringBuilder();
        append(b, (i + f.base) + ".", numColor, false);
        append(b, l.isEmpty() ? "—" : l.name, nameColor, current || upcoming);
        if (!l.room.isEmpty() && !l.isEmpty()) {
            int s = b.length();
            b.append(" (").append(l.room).append(")");
            b.setSpan(new ForegroundColorSpan(past ? c.dim : c.sub), s, b.length(),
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
