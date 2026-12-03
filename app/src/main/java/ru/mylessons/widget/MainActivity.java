package ru.mylessons.widget;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.text.InputType;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final Locale RU = Locale.forLanguageTag("ru");
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("EEEE, d MMMM", RU);

    private final List<Lesson> items = new ArrayList<>();
    private List<int[]> bells = new ArrayList<>();
    private LocalDate date;
    private int base = 1;
    private boolean saved;

    private LessonAdapter adapter;
    private ItemTouchHelper touchHelper;
    private TextView dateLabel;
    private TextView hint;
    private Button saveBtn;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_main);

        dateLabel = findViewById(R.id.dateLabel);
        hint = findViewById(R.id.hint);
        saveBtn = findViewById(R.id.saveBtn);

        RecyclerView list = findViewById(R.id.list);
        list.setLayoutManager(new LinearLayoutManager(this));
        adapter = new LessonAdapter();
        list.setAdapter(adapter);

        touchHelper = new ItemTouchHelper(new ItemTouchHelper.SimpleCallback(
                ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0) {
            private boolean moved;

            @Override
            public boolean onMove(RecyclerView rv, RecyclerView.ViewHolder from, RecyclerView.ViewHolder to) {
                int a = from.getBindingAdapterPosition();
                int b = to.getBindingAdapterPosition();
                if (a < 0 || b < 0) return false;
                items.add(b, items.remove(a));
                adapter.notifyItemMoved(a, b);
                moved = true;
                return true;
            }

            @Override
            public void onSwiped(RecyclerView.ViewHolder vh, int direction) {
            }

            @Override
            public void clearView(RecyclerView rv, RecyclerView.ViewHolder vh) {
                super.clearView(rv, vh);
                if (moved) {
                    moved = false;
                    adapter.notifyDataSetChanged(); // перенумеровать
                    persist();
                }
            }
        });
        touchHelper.attachToRecyclerView(list);

        findViewById(R.id.prev).setOnClickListener(v -> load(date.minusDays(1)));
        findViewById(R.id.next).setOnClickListener(v -> load(date.plusDays(1)));
        saveBtn.setOnClickListener(v -> persist());
        findViewById(R.id.add).setOnClickListener(v -> editDialog(-1));
        findViewById(R.id.paste).setOnClickListener(v -> pasteDialog());
        findViewById(R.id.bells).setOnClickListener(v -> bellsDialog());

        date = LocalDate.now();
    }

    @Override
    protected void onResume() {
        super.onResume();
        load(date);
        WidgetUpdater.updateAll(this);
    }

    private void load(LocalDate d) {
        date = d;
        bells = Store.getBells(this, d);
        base = Store.firstNumber(this, d);
        items.clear();
        List<Lesson> s = Store.getSchedule(this, d);
        if (s != null) {
            items.addAll(s);
            saved = true;
        } else {
            List<Lesson> last = Store.latestOther(this, d);
            if (last != null) items.addAll(last);
            saved = false;
        }
        adapter.notifyDataSetChanged();
        updateHeader();
    }

    private void updateHeader() {
        LocalDate today = LocalDate.now();
        String rel;
        if (date.equals(today)) rel = "Сегодня";
        else if (date.equals(today.plusDays(1))) rel = "Завтра";
        else if (date.equals(today.minusDays(1))) rel = "Вчера";
        else rel = null;
        String d = date.format(DATE_FMT);
        dateLabel.setText(rel == null ? capitalize(d) : rel + ", " + d);

        if (items.isEmpty()) {
            hint.setText("Добавь уроки кнопкой «+ Урок» или вставь списком через «Текстом».");
            saveBtn.setVisibility(View.GONE);
        } else if (!saved) {
            hint.setText("Это порядок с прошлого раза. Перетащи уроки за ≡ или сохрани как есть.");
            saveBtn.setVisibility(View.VISIBLE);
        } else {
            hint.setText("Перетаскивай за ≡ · нажми на урок, чтобы изменить или удалить");
            saveBtn.setVisibility(View.GONE);
        }
    }

    private void persist() {
        Store.saveSchedule(this, date, items);
        saved = true;
        updateHeader();
        WidgetUpdater.updateAll(this);
    }

    // ---------- диалоги ----------

    private void editDialog(int pos) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        box.setPadding(pad, dp(8), pad, 0);

        AutoCompleteTextView name = new AutoCompleteTextView(this);
        name.setHint("Предмет (пусто — окно «—»)");
        name.setSingleLine(true);
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);

        EditText room = new EditText(this);
        room.setHint("Кабинет");
        room.setSingleLine(true);

        LinkedHashMap<String, String> subj = Store.subjects(this);
        ArrayAdapter<String> aa = new ArrayAdapter<>(this,
                android.R.layout.simple_dropdown_item_1line, new ArrayList<>(subj.keySet()));
        name.setAdapter(aa);
        name.setThreshold(1);
        name.setOnItemClickListener((parent, view, i, id) -> {
            String r = subj.get(aa.getItem(i));
            if (r != null) room.setText(r);
        });
        name.setOnClickListener(v -> {
            if (!subj.isEmpty()) name.showDropDown();
        });

        if (pos >= 0) {
            Lesson l = items.get(pos);
            name.setText(l.isEmpty() ? "" : l.name);
            room.setText(l.room);
        }
        box.addView(name);
        box.addView(room);

        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(pos < 0 ? "Новый урок" : "Урок " + (pos + base))
                .setView(box)
                .setPositiveButton("Готово", (d, w) -> {
                    Lesson l = new Lesson(name.getText().toString(), room.getText().toString());
                    if (pos < 0) items.add(l);
                    else items.set(pos, l);
                    adapter.notifyDataSetChanged();
                    persist();
                })
                .setNegativeButton("Отмена", null);
        if (pos >= 0) {
            b.setNeutralButton("Удалить", (d, w) -> {
                items.remove(pos);
                adapter.notifyDataSetChanged();
                persist();
            });
        }
        b.show();
        if (pos < 0 && !subj.isEmpty()) name.post(name::showDropDown);
    }

    private void pasteDialog() {
        EditText et = new EditText(this);
        et.setHint("Например:\n1. —\n2. Англ 10\n3. Рус.яз 4\n4. Матем 31\n\nили: англ, рус, матем");
        et.setMinLines(6);
        et.setGravity(android.view.Gravity.TOP);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        FrameWrap wrap = new FrameWrap(et, dp(20));

        new AlertDialog.Builder(this)
                .setTitle("Вставить расписание текстом")
                .setMessage("Скопируй текст с фото (Google Lens → «Текст») и вставь сюда. "
                        + "Сокращения сами подставятся из твоих предметов.")
                .setView(wrap.box)
                .setPositiveButton("Расставить", (d, w) -> {
                    List<Lesson> parsed = Parser.parse(et.getText().toString(), Store.subjects(this));
                    if (parsed.isEmpty()) {
                        Toast.makeText(this, "Не нашёл уроков в тексте", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    items.clear();
                    items.addAll(parsed);
                    adapter.notifyDataSetChanged();
                    persist();
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private static final String[] DAYS = {
            "Обычные дни", "Понедельник", "Вторник", "Среда", "Четверг", "Пятница", "Суббота"
    };

    private void bellsDialog() {
        String[] rows = new String[DAYS.length];
        for (int i = 0; i < DAYS.length; i++) {
            String zero = Store.hasZero(this, i) ? ", с 0 урока" : "";
            if (i == 0) rows[i] = DAYS[i] + zero;
            else rows[i] = DAYS[i] + (Store.hasOwnBells(this, i) ? " — свои" + zero : " — как обычно");
        }
        new AlertDialog.Builder(this)
                .setTitle("Звонки")
                .setItems(rows, (d, which) -> bellsEditor(which))
                .setNegativeButton("Закрыть", null)
                .show();
    }

    private void bellsEditor(int day) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);

        EditText et = new EditText(this);
        et.setText(Store.getBellsText(this, day));
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        et.setGravity(android.view.Gravity.TOP);

        CheckBox zero = new CheckBox(this);
        zero.setText("Есть нулевой урок (первая строка — урок 0)");
        zero.setChecked(Store.hasZero(this, day));

        box.addView(zero);
        box.addView(et, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(day == 0 ? "Звонки: обычные дни" : "Звонки: " + DAYS[day].toLowerCase(RU))
                .setMessage("Каждый урок с новой строки: начало-конец, например 08:00-08:40")
                .setView(box)
                .setPositiveButton("Сохранить", (d, w) -> {
                    String t = et.getText().toString();
                    if (Store.parseBells(t).isEmpty()) {
                        Toast.makeText(this, "Не понял время. Пример: 08:00-08:40", Toast.LENGTH_LONG).show();
                        return;
                    }
                    Store.setBells(this, day, t, zero.isChecked());
                    bellsChanged();
                })
                .setNegativeButton("Отмена", null);
        if (day == 0) {
            b.setNeutralButton("Стандартные", (d, w) -> {
                Store.setBells(this, 0, Store.DEFAULT_BELLS, false);
                bellsChanged();
            });
        } else if (Store.hasOwnBells(this, day)) {
            b.setNeutralButton("Как обычно", (d, w) -> {
                Store.clearOwnBells(this, day);
                bellsChanged();
            });
        }
        b.show();
    }

    private void bellsChanged() {
        bells = Store.getBells(this, date);
        base = Store.firstNumber(this, date);
        adapter.notifyDataSetChanged();
        WidgetUpdater.updateAll(this);
    }

    // ---------- вспомогательное ----------

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics());
    }

    private static String capitalize(String s) {
        return s.isEmpty() ? s : s.substring(0, 1).toUpperCase(RU) + s.substring(1);
    }

    /** Поле ввода с отступами внутри диалога. */
    private final class FrameWrap {
        final LinearLayout box;

        FrameWrap(View child, int pad) {
            box = new LinearLayout(MainActivity.this);
            box.setPadding(pad, dp(8), pad, 0);
            box.addView(child, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
    }

    private final class LessonAdapter extends RecyclerView.Adapter<LessonAdapter.Holder> {

        final class Holder extends RecyclerView.ViewHolder {
            final TextView num, time, name, room, handle;

            Holder(View v) {
                super(v);
                num = v.findViewById(R.id.num);
                time = v.findViewById(R.id.time);
                name = v.findViewById(R.id.name);
                room = v.findViewById(R.id.room);
                handle = v.findViewById(R.id.handle);
            }
        }

        @Override
        public Holder onCreateViewHolder(ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_lesson, parent, false);
            Holder h = new Holder(v);
            h.handle.setOnTouchListener((view, e) -> {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) touchHelper.startDrag(h);
                return false;
            });
            v.setOnClickListener(view -> {
                int p = h.getBindingAdapterPosition();
                if (p >= 0) editDialog(p);
            });
            return h;
        }

        @Override
        public void onBindViewHolder(Holder h, int i) {
            Lesson l = items.get(i);
            h.num.setText(String.valueOf(i + base));
            h.time.setText(i < bells.size() ? Store.formatBell(bells.get(i)) : "нет звонка");
            if (l.isEmpty()) {
                h.name.setText("— окно");
                h.name.setTextColor(0xFF636366);
            } else {
                h.name.setText(l.name);
                h.name.setTextColor(0xFFFFFFFF);
            }
            h.room.setText(l.room.isEmpty() ? "" : "каб. " + l.room);
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }
}
