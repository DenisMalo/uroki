package ru.mylessons.widget;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Правила для домашки, без зависимостей от Android:
 * — ДЗ сдаётся на ближайший СЛЕДУЮЩИЙ день, где предмет стоит в настоящем расписании;
 * — если урок с этого дня убрали, ДЗ переезжает на следующий урок по предмету;
 * — когда урок, на который задано ДЗ, прошёл, ДЗ считается выполненным (можно снять вручную).
 */
public final class HwLogic {
    public static final int AUTO = 0, DONE = 1, NOT_DONE = 2;
    private static final int SEARCH_DAYS = 60;

    /** Откуда брать настоящее расписание и звонки на любой день. */
    public interface Source {
        List<Lesson> schedule(LocalDate d);

        List<int[]> bells(LocalDate d);
    }

    public static final class Homework {
        public String id = "";
        public String subject = "";
        public String text = "";
        public LocalDate from;      // день урока, на котором задали
        public LocalDate due;       // на когда; null — урока впереди нет
        public long created;        // когда записали впервые (не меняется)
        public int doneMode = AUTO;
        public final List<String> photos = new ArrayList<>();
    }

    private HwLogic() {}

    /** Номер (индекс) первого урока предмета в этот день, -1 если его нет. */
    public static int indexOf(Source src, LocalDate d, String subject) {
        List<Lesson> s = src.schedule(d);
        if (s == null) return -1;
        String k = Lesson.key(subject);
        for (int i = 0; i < s.size(); i++) {
            Lesson l = s.get(i);
            if (!l.isEmpty() && l.key().equals(k)) return i;
        }
        return -1;
    }

    public static LocalDate computeDue(Source src, String subject, LocalDate from, LocalDate today) {
        LocalDate start = from.plusDays(1);
        if (start.isBefore(today)) start = today;
        for (int i = 0; i < SEARCH_DAYS; i++) {
            LocalDate d = start.plusDays(i);
            if (indexOf(src, d, subject) >= 0) return d;
        }
        return null;
    }

    /** Ближайший урок по предмету, который ещё не закончился (сегодняшний — только если не прошёл). */
    public static LocalDate computeDueAfterNow(Source src, String subject, LocalDate today, long now, ZoneId zone) {
        for (int i = 0; i < SEARCH_DAYS; i++) {
            LocalDate d = today.plusDays(i);
            int idx = indexOf(src, d, subject);
            if (idx < 0) continue;
            if (i > 0) return d;
            long dayStart = d.atStartOfDay(zone).toInstant().toEpochMilli();
            List<int[]> bells = src.bells(d);
            long end = idx < bells.size() ? dayStart + bells.get(idx)[1] * 1000L : dayStart + 24 * 3_600_000L;
            if (end > now) return d;
        }
        return null;
    }

    /** Момент окончания урока, на который задано ДЗ. */
    public static long dueEnd(Source src, Homework h, ZoneId zone) {
        if (h.due == null) return Long.MAX_VALUE;
        long dayStart = h.due.atStartOfDay(zone).toInstant().toEpochMilli();
        int idx = indexOf(src, h.due, h.subject);
        List<int[]> bells = src.bells(h.due);
        if (idx >= 0 && idx < bells.size()) return dayStart + bells.get(idx)[1] * 1000L;
        return dayStart + 24 * 3_600_000L;
    }

    public static boolean autoDone(Source src, Homework h, long now, ZoneId zone) {
        return now >= dueEnd(src, h, zone);
    }

    public static boolean isDone(Source src, Homework h, long now, ZoneId zone) {
        if (h.doneMode == DONE) return true;
        if (h.doneMode == NOT_DONE) return false;
        return autoDone(src, h, now, zone);
    }

    /** Какой режим поставить, чтобы ДЗ стало (не)выполненным. */
    public static int modeFor(Source src, Homework h, boolean wantDone, long now, ZoneId zone) {
        boolean auto = autoDone(src, h, now, zone);
        if (wantDone == auto) return AUTO;
        return wantDone ? DONE : NOT_DONE;
    }

    /** Пересчитать даты сдачи для ещё не прошедших ДЗ. Возвращает true, если что-то поменялось. */
    public static boolean reconcile(Source src, List<Homework> list, LocalDate today, long now, ZoneId zone) {
        boolean changed = false;
        for (Homework h : list) {
            if (h.doneMode == DONE) continue;                            // отмечено выполненным — дата замораживается
            if (h.due != null && autoDone(src, h, now, zone)) {
                // урок прошёл, а ДЗ вручную оставлено невыполненным — едет на следующий урок
                if (h.doneMode == NOT_DONE) {
                    LocalDate nd = computeDueAfterNow(src, h.subject, today, now, zone);
                    if (!Objects.equals(nd, h.due)) {
                        h.due = nd;
                        changed = true;
                    }
                }
                continue;
            }
            LocalDate nd = computeDue(src, h.subject, h.from, today);
            if (!Objects.equals(nd, h.due)) {
                h.due = nd;
                changed = true;
            }
        }
        return changed;
    }
}
