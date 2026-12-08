package ru.mylessons.widget;

import android.content.Intent;
import android.os.Bundle;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;

/**
 * Открывается по нажатию на виджет (прозрачное окно поверх рабочего стола).
 * Идёт урок → спрашиваем: ДЗ за этот урок или за прошлый.
 * Перемена → сразу ДЗ за урок, который только что закончился.
 * После уроков до 16:00 → ДЗ за последний урок дня.
 * Утром, вечером после 16:00 и в выходные → открываем вкладку с домашкой.
 */
public class HomeworkActivity extends BaseActivity {
    private static final int RECORD_UNTIL = 16 * 60; // после уроков записываем ДЗ до 16:00

    private LocalDate today;
    private List<Lesson> lessons;
    private List<int[]> bells;
    private int base;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        HwStore.reconcile(this);
        ZoneId zone = ZoneId.systemDefault();
        today = LocalDate.now(zone);
        long dayStart = today.atStartOfDay(zone).toInstant().toEpochMilli();
        lessons = Store.getSchedule(this, today);
        bells = Store.getBells(this, today);
        base = Store.firstNumber(this, today);
        Calc.State st = Calc.compute(lessons, bells, dayStart, System.currentTimeMillis());
        int minute = LocalTime.now(zone).toSecondOfDay() / 60;

        switch (st.kind) {
            case Calc.LESSON: {
                int prev = prevReal(st.index);
                if (prev < 0) edit(st.index);
                else choose(st.index, prev);
                break;
            }
            case Calc.BREAK: {
                int prev = prevReal(st.index);
                if (prev >= 0) edit(prev);
                else openList();
                break;
            }
            case Calc.AFTER: {
                int last = prevReal(Math.min(lessons.size(), bells.size()));
                if (minute < RECORD_UNTIL && last >= 0) edit(last);
                else openList();
                break;
            }
            default:
                openList();
        }
    }

    /** Ближайший настоящий урок перед индексом idx (не окно). */
    private int prevReal(int idx) {
        for (int i = Math.min(idx, Math.min(lessons.size(), bells.size())) - 1; i >= 0; i--) {
            if (!lessons.get(i).isEmpty()) return i;
        }
        return -1;
    }

    private void choose(int cur, int prev) {
        Lesson c = lessons.get(cur);
        Lesson p = lessons.get(prev);
        String[] rows = {
                "Сейчас: " + c.name + "  (урок " + (cur + base) + ")",
                "Прошлый: " + p.name + "  (урок " + (prev + base) + ")"
        };
        dialog().setTitle("ДЗ за какой урок?")
                .setItems(rows, (d, w) -> edit(w == 0 ? cur : prev))
                .setOnCancelListener(d -> close())
                .show();
    }

    private void edit(int index) {
        String subject = lessons.get(index).name;
        HwLogic.Homework h = HwStore.find(this, subject, today);
        boolean isNew = h == null;
        if (isNew) h = HwStore.create(this, subject, today);
        openHomework(h, isNew, this::close);
    }

    private void openList() {
        startActivity(new Intent(this, MainActivity.class)
                .putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_HW)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
        close();
    }

    private void close() {
        finish();
        overridePendingTransition(0, 0);
    }
}
