package ru.mylessons.widget;

import java.util.ArrayList;
import java.util.List;

/** Чистая логика: что сейчас идёт и сколько осталось. Без зависимостей от Android. */
public final class Calc {
    public static final int NONE = 0;    // уроков нет / расписание не задано
    public static final int BEFORE = 1;  // ещё до первого урока
    public static final int LESSON = 2;  // идёт урок
    public static final int BREAK = 3;   // перемена (или окно)
    public static final int AFTER = 4;   // уроки закончились

    private static final long HOUR = 3_600_000L;

    public static final class State {
        public int kind = NONE;
        /** Текущий урок (LESSON) или ближайший (BEFORE/BREAK). */
        public int index = -1;
        /** Урок после index, -1 если его нет. */
        public int nextIndex = -1;
        public long remainingMs;
        public long totalMs = 1;
        /** Перерыв включает пустой слот — это «окно», а не просто перемена. */
        public boolean window;
        /** Когда нужно перерисовать виджет. */
        public long nextUpdateAt;
    }

    private Calc() {}

    /**
     * @param lessons    уроки по порядку (может быть null)
     * @param bells      звонки: {начало, конец} в секундах от полуночи
     * @param dayStartMs полночь сегодняшнего дня, мс
     * @param nowMs      текущее время, мс
     */
    public static State compute(List<Lesson> lessons, List<int[]> bells, long dayStartMs, long nowMs) {
        State s = new State();
        long nextMinute = nowMs - (nowMs % 60_000L) + 60_000L;
        long nextMidnight = dayStartMs + 24 * HOUR + 5_000L;

        List<Integer> real = new ArrayList<>();
        if (lessons != null) {
            for (int i = 0; i < lessons.size() && i < bells.size(); i++) {
                if (!lessons.get(i).isEmpty()) real.add(i);
            }
        }
        if (real.isEmpty()) {
            s.kind = NONE;
            s.nextUpdateAt = nextMidnight;
            return s;
        }

        s.kind = AFTER;
        long boundary = nextMidnight;
        for (int k = 0; k < real.size(); k++) {
            int i = real.get(k);
            long st = dayStartMs + bells.get(i)[0] * 1000L;
            long en = dayStartMs + bells.get(i)[1] * 1000L;
            int after = k + 1 < real.size() ? real.get(k + 1) : -1;

            if (nowMs < st) {
                s.index = i;
                s.nextIndex = after;
                s.remainingMs = st - nowMs;
                if (k == 0) {
                    s.kind = BEFORE;
                    s.totalMs = HOUR;
                } else {
                    int prev = real.get(k - 1);
                    long prevEnd = dayStartMs + bells.get(prev)[1] * 1000L;
                    s.kind = BREAK;
                    s.totalMs = Math.max(1, st - prevEnd);
                    s.window = i - prev > 1;
                }
                boundary = st;
                break;
            }
            if (nowMs < en) {
                s.kind = LESSON;
                s.index = i;
                s.nextIndex = after;
                s.remainingMs = en - nowMs;
                s.totalMs = Math.max(1, en - st);
                boundary = en;
                break;
            }
        }

        s.nextUpdateAt = s.kind == AFTER ? nextMidnight : Math.min(boundary, nextMinute);
        return s;
    }

    /** Доля оставшегося времени, 0..1000 — для кольца. */
    public static int ringProgress(State s) {
        long rem = Math.min(s.remainingMs, s.totalMs);
        return (int) Math.max(0, Math.min(1000, rem * 1000 / s.totalMs));
    }
}
