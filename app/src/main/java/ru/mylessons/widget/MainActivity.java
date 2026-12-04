package ru.mylessons.widget;

import android.Manifest;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.AbsoluteSizeSpan;
import android.text.style.ForegroundColorSpan;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.text.Collator;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class MainActivity extends BaseActivity {
    public static final String EXTRA_TAB = "tab";
    public static final int TAB_SCHEDULE = 0, TAB_HW = 1, TAB_SETTINGS = 2;

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("EEEE, d MMMM", RU);
    private static final int GREY = 0xFF8E8E93;
    private static final int ACCENT = 0xFF0A84FF;

    // ----- расписание -----
    private final List<Lesson> items = new ArrayList<>();
    private List<int[]> bells = new ArrayList<>();
    private LocalDate date;
    private int base = 1;
    private boolean saved;
    private boolean weekMode;
    private int weekday = 1;
    private boolean isOverride;
    private boolean hasWeekly;
    private Map<String, HwLogic.Homework> hwToday = new HashMap<>();

    private LessonAdapter adapter;
    private ItemTouchHelper touchHelper;
    private TextView dateLabel;
    private TextView hint;
    private Button saveBtn;

    // ----- домашка -----
    private final List<Object> hwRows = new ArrayList<>();
    private HwAdapter hwAdapter;
    private TextView hwEmpty;

    // ----- вкладки -----
    private int tab = TAB_SCHEDULE;
    private View[] panes;
    private TextView[] tabs;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_main);
        weekMode = this instanceof WeekActivity;

        dateLabel = findViewById(R.id.dateLabel);
        hint = findViewById(R.id.hint);
        saveBtn = findViewById(R.id.saveBtn);

        panes = new View[]{findViewById(R.id.paneSchedule), findViewById(R.id.paneHw),
                findViewById(R.id.paneSettings)};
        tabs = new TextView[]{findViewById(R.id.tabSchedule), findViewById(R.id.tabHw),
                findViewById(R.id.tabSettings)};
        for (int i = 0; i < tabs.length; i++) {
            int t = i;
            tabs[i].setOnClickListener(v -> showTab(t));
        }

        setupSchedule();
        setupHomework();
        setupSettings();

        date = LocalDate.now();
        weekday = date.getDayOfWeek().getValue();
        if (weekMode) {
            ((TextView) findViewById(R.id.screenTitle)).setText("Неделя");
            findViewById(R.id.nav).setVisibility(View.GONE);
            tab = TAB_SCHEDULE;
        } else {
            tab = getIntent().getIntExtra(EXTRA_TAB, TAB_SCHEDULE);
            askNotificationPermissionOnce();
        }
        showTab(tab);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (!weekMode && intent.hasExtra(EXTRA_TAB)) showTab(intent.getIntExtra(EXTRA_TAB, TAB_SCHEDULE));
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!weekMode) {
            date = date == null ? LocalDate.now() : date;
            HwStore.reconcile(this);
            Notify.schedule(this);
        }
        reload();
        refreshHw();
        WidgetUpdater.updateAll(this);
    }

    private void showTab(int t) {
        tab = t;
        for (int i = 0; i < panes.length; i++) {
            panes[i].setVisibility(i == t ? View.VISIBLE : View.GONE);
            tabs[i].setBackgroundResource(i == t ? R.drawable.tab_selected : 0);
            tabs[i].setTextColor(i == t ? ACCENT : GREY);
        }
        if (t == TAB_HW) refreshHw();
    }

    // =====================================================================
    // Расписание
    // =====================================================================

    private void setupSchedule() {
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
                    adapter.notifyDataSetChanged();
                    persist();
                }
            }
        });
        touchHelper.attachToRecyclerView(list);

        findViewById(R.id.prev).setOnClickListener(v -> shift(-1));
        findViewById(R.id.next).setOnClickListener(v -> shift(1));
        saveBtn.setOnClickListener(v -> {
            if (!saved) {
                persist();
            } else if (isOverride) {
                Store.clearOverride(this, date);
                scheduleChanged();
                reload();
            }
        });
        findViewById(R.id.add).setOnClickListener(v -> editDialog(-1));
        findViewById(R.id.paste).setOnClickListener(v -> pasteDialog());
    }

    private void shift(int delta) {
        if (weekMode) weekday = ((weekday - 1 + delta) % 7 + 7) % 7 + 1;
        else date = date.plusDays(delta);
        reload();
    }

    private void reload() {
        int dow = weekMode ? weekday : date.getDayOfWeek().getValue();
        bells = Store.parseBells(Store.getBellsText(this, dow));
        base = Store.hasZero(this, dow) ? 0 : 1;
        items.clear();

        if (weekMode) {
            List<Lesson> w = Store.getWeekly(this, weekday);
            if (w != null) items.addAll(w);
            saved = true;
            hwToday = new HashMap<>();
        } else {
            List<Lesson> o = Store.getOverride(this, date);
            List<Lesson> w = Store.getWeekly(this, dow);
            isOverride = o != null;
            hasWeekly = w != null;
            if (o != null) {
                items.addAll(o);
                saved = true;
            } else if (w != null) {
                items.addAll(w);
                saved = true;
            } else if (Store.hasAnyWeekly(this)) {
                saved = true; // по недельному в этот день уроков нет
            } else {
                List<Lesson> last = Store.latestOther(this, date);
                if (last != null) items.addAll(last);
                saved = false;
            }
            hwToday = HwStore.dueOn(this, date);
        }
        adapter.notifyDataSetChanged();
        updateHeader();
    }

    private static final String[] WEEKDAYS = {
            "Понедельник", "Вторник", "Среда", "Четверг", "Пятница", "Суббота", "Воскресенье"
    };

    private void updateHeader() {
        if (weekMode) {
            dateLabel.setText(WEEKDAYS[weekday - 1]);
            saveBtn.setVisibility(View.GONE);
            hint.setText(items.isEmpty()
                    ? "Задай обычный порядок уроков на этот день недели — он будет подставляться сам."
                    : "Подставляется каждую неделю. Перетаскивай за ≡, нажми на урок, чтобы изменить.");
            return;
        }

        LocalDate today = LocalDate.now();
        String rel;
        if (date.equals(today)) rel = "Сегодня";
        else if (date.equals(today.plusDays(1))) rel = "Завтра";
        else if (date.equals(today.minusDays(1))) rel = "Вчера";
        else rel = null;
        String d = date.format(DATE_FMT);
        dateLabel.setText(rel == null ? capitalize(d) : rel + ", " + d);

        if (items.isEmpty() && !isOverride) {
            hint.setText(Store.hasAnyWeekly(this)
                    ? "По недельному расписанию в этот день уроков нет. Можно добавить уроки только на этот день."
                    : "Добавь уроки или задай недельное расписание в «Настройки → Недельное расписание».");
            saveBtn.setVisibility(View.GONE);
        } else if (!saved) {
            hint.setText("Это порядок с прошлого раза. Перетащи уроки за ≡ или сохрани как есть.");
            saveBtn.setText("Сохранить на этот день");
            saveBtn.setVisibility(View.VISIBLE);
        } else if (isOverride) {
            hint.setText("Изменено только на этот день, недельное расписание не тронуто.");
            saveBtn.setText(hasWeekly ? "Вернуть недельное" : "Очистить этот день");
            saveBtn.setVisibility(View.VISIBLE);
        } else {
            hint.setText("Из недельного расписания. Если что-то поменять — только на этот день.");
            saveBtn.setVisibility(View.GONE);
        }
    }

    private void persist() {
        if (weekMode) {
            Store.saveWeekly(this, weekday, items);
        } else {
            Store.saveSchedule(this, date, items);
            isOverride = true;
        }
        saved = true;
        scheduleChanged();
        updateHeader();
    }

    /** Расписание поменялось: перенести ДЗ и обновить виджет. */
    private void scheduleChanged() {
        HwStore.reconcile(this);
        if (!weekMode) hwToday = HwStore.dueOn(this, date);
        adapter.notifyDataSetChanged();
        WidgetUpdater.updateAll(this);
    }

    private void editDialog(int pos) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);

        AutoCompleteTextView name = new AutoCompleteTextView(this);
        name.setHint("Предмет (пусто — окно «—»)");
        name.setSingleLine(true);
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        styleField(name);

        EditText room = new EditText(this);
        room.setHint("Кабинет");
        room.setSingleLine(true);
        styleField(room);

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
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        box.addView(room, lp);

        AlertDialog.Builder b = dialog()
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
        et.setHint("Например:\n1. Физика (209)\n2. Алгебра (210)\n3. —\n\nили: англ, рус, матем");
        et.setMinLines(6);
        et.setGravity(android.view.Gravity.TOP);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        styleField(et);

        dialog().setTitle("Вставить текстом")
                .setMessage("Скопируй расписание (например, с фото через Google Lens) и вставь сюда.")
                .setView(padded(et))
                .setPositiveButton("Расставить", (d, w) -> {
                    List<Lesson> parsed = Parser.parse(et.getText().toString(), Store.subjects(this));
                    if (parsed.isEmpty()) {
                        toast("Не нашёл уроков в тексте");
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

    private final class LessonAdapter extends RecyclerView.Adapter<LessonAdapter.Holder> {

        final class Holder extends RecyclerView.ViewHolder {
            final TextView num, time, name, room, handle, hw;

            Holder(View v) {
                super(v);
                num = v.findViewById(R.id.num);
                time = v.findViewById(R.id.time);
                name = v.findViewById(R.id.name);
                room = v.findViewById(R.id.room);
                handle = v.findViewById(R.id.handle);
                hw = v.findViewById(R.id.hw);
            }
        }

        @Override
        public Holder onCreateViewHolder(ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_lesson, parent, false);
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

            // ДЗ, которое сдаётся на этом уроке (только на первом уроке предмета в этот день)
            HwLogic.Homework hw = l.isEmpty() ? null : hwToday.get(l.key());
            boolean first = true;
            for (int j = 0; j < i; j++) if (items.get(j).key().equals(l.key())) first = false;
            if (hw != null && first) {
                boolean done = HwStore.isDone(MainActivity.this, hw);
                String t = hw.text.isEmpty() ? "фото" : hw.text;
                if (!hw.photos.isEmpty() && !hw.text.isEmpty()) t += "  📷";
                h.hw.setText((done ? "✓ ДЗ: " : "ДЗ: ") + t);
                h.hw.setTextColor(done ? 0xFF636366 : ACCENT);
                h.hw.setVisibility(View.VISIBLE);
                h.hw.setOnClickListener(v -> openHomework(hw, false, MainActivity.this::afterHwChange));
            } else {
                h.hw.setVisibility(View.GONE);
                h.hw.setOnClickListener(null);
            }
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }

    // =====================================================================
    // Домашка
    // =====================================================================

    private void setupHomework() {
        RecyclerView list = findViewById(R.id.hwList);
        list.setLayoutManager(new LinearLayoutManager(this));
        hwAdapter = new HwAdapter();
        list.setAdapter(hwAdapter);
        hwEmpty = findViewById(R.id.hwEmpty);
        findViewById(R.id.hwAdd).setOnClickListener(v -> addHomework());
    }

    private void afterHwChange() {
        refreshHw();
        if (!weekMode) hwToday = HwStore.dueOn(this, date);
        adapter.notifyDataSetChanged();
    }

    private void refreshHw() {
        if (hwAdapter == null) return;
        List<HwLogic.Homework> todo = new ArrayList<>();
        List<HwLogic.Homework> done = new ArrayList<>();
        for (HwLogic.Homework h : HwStore.all(this)) {
            if (HwStore.isDone(this, h)) done.add(h);
            else todo.add(h);
        }
        todo.sort((a, b) -> {
            if (a.due == null) return b.due == null ? 0 : 1;
            if (b.due == null) return -1;
            return a.due.compareTo(b.due);
        });
        done.sort((a, b) -> Long.compare(b.created, a.created));

        hwRows.clear();
        if (!todo.isEmpty()) {
            hwRows.add("Задано · " + todo.size());
            hwRows.addAll(todo);
        }
        if (!done.isEmpty()) {
            hwRows.add("Выполнено · " + done.size());
            hwRows.addAll(done);
        }
        hwEmpty.setVisibility(hwRows.isEmpty() ? View.VISIBLE : View.GONE);
        hwAdapter.notifyDataSetChanged();
    }

    /** Записать ДЗ вручную: выбрать предмет (сначала сегодняшние уроки). */
    private void addHomework() {
        LocalDate today = LocalDate.now();
        List<String> names = new ArrayList<>();
        List<String> keys = new ArrayList<>();
        List<Lesson> s = Store.getSchedule(this, today);
        if (s != null) {
            for (Lesson l : s) {
                if (!l.isEmpty() && !keys.contains(l.key())) {
                    names.add(l.name);
                    keys.add(l.key());
                }
            }
        }
        List<String> others = new ArrayList<>();
        for (String n : Store.activeSubjects(this).values()) {
            if (!keys.contains(Lesson.key(n))) {
                others.add(n);
                keys.add(Lesson.key(n));
            }
        }
        others.sort(Collator.getInstance(RU));
        names.addAll(others);
        if (names.isEmpty()) {
            toast("Сначала добавь уроки в расписание");
            return;
        }
        String[] arr = names.toArray(new String[0]);
        dialog().setTitle("ДЗ по какому предмету?")
                .setItems(arr, (d, w) -> {
                    HwLogic.Homework h = HwStore.find(this, arr[w], today);
                    boolean isNew = h == null;
                    if (isNew) h = HwStore.create(this, arr[w], today);
                    openHomework(h, isNew, this::afterHwChange);
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private final class HwAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        static final int HEADER = 0, ITEM = 1;

        final class ItemHolder extends RecyclerView.ViewHolder {
            final CheckBox check;
            final TextView subj, due, text, meta;

            ItemHolder(View v) {
                super(v);
                check = v.findViewById(R.id.hwCheck);
                subj = v.findViewById(R.id.hwSubj);
                due = v.findViewById(R.id.hwDue);
                text = v.findViewById(R.id.hwText);
                meta = v.findViewById(R.id.hwMeta);
            }
        }

        @Override
        public int getItemViewType(int position) {
            return hwRows.get(position) instanceof String ? HEADER : ITEM;
        }

        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            if (viewType == HEADER) {
                TextView t = new TextView(parent.getContext());
                t.setTextColor(GREY);
                t.setTextSize(13);
                t.setAllCaps(true);
                t.setLetterSpacing(0.06f);
                t.setPadding(dp(4), dp(14), 0, dp(8));
                t.setLayoutParams(new RecyclerView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                return new RecyclerView.ViewHolder(t) {
                };
            }
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_hw, parent, false);
            ItemHolder h = new ItemHolder(v);
            v.setOnClickListener(x -> {
                int p = h.getBindingAdapterPosition();
                if (p >= 0 && hwRows.get(p) instanceof HwLogic.Homework) {
                    openHomework((HwLogic.Homework) hwRows.get(p), false, MainActivity.this::afterHwChange);
                }
            });
            return h;
        }

        @Override
        public void onBindViewHolder(RecyclerView.ViewHolder holder, int position) {
            Object row = hwRows.get(position);
            if (row instanceof String) {
                ((TextView) holder.itemView).setText((String) row);
                return;
            }
            HwLogic.Homework hw = (HwLogic.Homework) row;
            ItemHolder h = (ItemHolder) holder;
            boolean done = HwStore.isDone(MainActivity.this, hw);

            h.subj.setText(hw.subject);
            h.subj.setTextColor(done ? GREY : 0xFFFFFFFF);
            h.due.setText(hw.due == null ? "нет урока" : "на " + dayLabel(hw.due));
            h.due.setTextColor(done ? 0xFF636366 : ACCENT);
            h.text.setText(hw.text.isEmpty() ? "(только фото)" : hw.text);
            h.text.setTextColor(done ? 0xFF636366 : 0xFFD1D1D6);
            String meta = "записано " + createdLabel(hw.created);
            if (!hw.photos.isEmpty()) meta += "  ·  📷 " + hw.photos.size();
            h.meta.setText(meta);

            h.check.setOnCheckedChangeListener(null);
            h.check.setChecked(done);
            h.check.setOnCheckedChangeListener((b, checked) -> {
                HwStore.setDone(MainActivity.this, hw, checked);
                b.post(MainActivity.this::afterHwChange);
            });
        }

        @Override
        public int getItemCount() {
            return hwRows.size();
        }
    }

    // =====================================================================
    // Настройки
    // =====================================================================

    private void setupSettings() {
        settingRow(R.id.setWeek, "Недельное расписание", "Обычный порядок уроков на каждый день недели",
                v -> startActivity(new Intent(this, WeekActivity.class)));
        settingRow(R.id.setBells, "Звонки", "Время уроков, свои звонки по дням, нулевой урок",
                v -> bellsDialog());
        settingRow(R.id.setLook, "Вид виджета", "Цвет фона, прозрачность, цвета урока и перемены",
                v -> lookDialog());
        settingRow(R.id.setNotif, "Уведомления о ДЗ", "Время, предметы, включить или выключить",
                v -> notifDialog());
    }

    private void settingRow(int id, String title, String sub, View.OnClickListener l) {
        TextView t = findViewById(id);
        SpannableStringBuilder b = new SpannableStringBuilder(title);
        int s = b.length();
        b.append("\n").append(sub);
        b.setSpan(new ForegroundColorSpan(GREY), s, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        b.setSpan(new AbsoluteSizeSpan(13, true), s, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        t.setText(b);
        t.setOnClickListener(l);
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
        dialog().setTitle("Звонки")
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
        styleField(et);

        CheckBox zero = new CheckBox(this);
        zero.setText("Есть нулевой урок (первая строка — урок 0)");
        zero.setChecked(Store.hasZero(this, day));

        box.addView(zero);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        box.addView(et, lp);

        AlertDialog.Builder b = dialog()
                .setTitle(day == 0 ? "Звонки: обычные дни" : "Звонки: " + DAYS[day].toLowerCase(RU))
                .setMessage("Каждый урок с новой строки: начало-конец, например 08:15-08:55")
                .setView(box)
                .setPositiveButton("Сохранить", (d, w) -> {
                    String t = et.getText().toString();
                    if (Store.parseBells(t).isEmpty()) {
                        toast("Не понял время. Пример: 08:15-08:55");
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
        reload();
        scheduleChanged();
    }

    // ----- уведомления -----

    private void askNotificationPermissionOnce() {
        if (Build.VERSION.SDK_INT < 33 || !Store.notifOn(this)) return;
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return;
        if (Store.flag(this, "asked_notif")) return;
        Store.setFlag(this, "asked_notif");
        requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 7);
    }

    private void notifDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), dp(8));

        Switch on = new Switch(this);
        on.setText("Присылать ДЗ на завтра");
        on.setTextSize(16);
        on.setChecked(Store.notifOn(this));
        box.addView(on);

        Button time = new Button(this, null, 0, R.style.Btn_Secondary);
        int tm = Store.notifTime(this);
        time.setText(String.format(Locale.US, "Время: %02d:%02d", tm / 60, tm % 60));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        box.addView(time, lp);
        time.setOnClickListener(v -> {
            int cur = Store.notifTime(this);
            new TimePickerDialog(this, R.style.AppDialog, (tp, h, m) -> {
                Store.setNotifTime(this, h * 60 + m);
                time.setText(String.format(Locale.US, "Время: %02d:%02d", h, m));
                Notify.schedule(this);
            }, cur / 60, cur % 60, true).show();
        });

        box.addView(label("Предметы в уведомлении"));

        // предметы по названию (кабинет не важен), по алфавиту
        LinkedHashMap<String, String> byKey = Store.activeSubjects(this);
        List<String> keys = new ArrayList<>(byKey.keySet());
        Collator col = Collator.getInstance(RU);
        keys.sort((a, b) -> col.compare(byKey.get(a), byKey.get(b)));

        Set<String> off = Store.notifOff(this);
        if (keys.isEmpty()) {
            TextView t = label("Предметы появятся, когда добавишь расписание.");
            box.addView(t);
        }
        for (String k : keys) {
            CheckBox cb = new CheckBox(this);
            cb.setText(byKey.get(k));
            cb.setChecked(!off.contains(k));
            cb.setOnCheckedChangeListener((b, checked) -> {
                Set<String> o = Store.notifOff(this);
                if (checked) o.remove(k);
                else o.add(k);
                Store.setNotifOff(this, o);
            });
            box.addView(cb);
        }

        TextView note = label("Приходит одним сообщением в выбранное время, если на завтра что-то задано. "
                + "В воскресенье — ДЗ на понедельник.");
        note.setTextSize(12);
        box.addView(note);

        on.setOnCheckedChangeListener((b, checked) -> {
            Store.setNotifOn(this, checked);
            Notify.schedule(this);
            if (checked && Build.VERSION.SDK_INT >= 33
                    && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 7);
            }
        });

        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        dialog().setTitle("Уведомления о ДЗ")
                .setView(scroll)
                .setPositiveButton("Готово", null)
                .show();
    }

    // ----- оформление виджета -----

    private static final int[] BG_COLORS = {
            0xFF000000, 0xFF1C1C1E, 0xFF3A3A3C, 0xFF0B1E3B, 0xFF14301F, 0xFF2B1B3D, 0xFF3B1420,
            0xFFFFFFFF, 0xFFF2F2F7, 0xFFDCEBFF
    };
    private static final int[] ACCENTS = {
            0xFF0A84FF, 0xFF64D2FF, 0xFF30D158, 0xFFFFD60A, 0xFFFF9F0A, 0xFFFF453A,
            0xFFFF375F, 0xFFBF5AF2, 0xFF5E5CE6, 0xFF8E8E93
    };

    private CheckBox lookDarkBox;
    private Store.Look lookState;

    private void lookDialog() {
        Store.Look look = Store.getLook(this);
        lookState = look;

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), dp(8));

        Runnable apply = () -> {
            Store.saveLook(this, look);
            WidgetUpdater.updateAll(this);
        };

        Button photo = new Button(this, null, 0, R.style.Btn_Secondary);
        photo.setText(look.photo ? "🖼  Фото на фоне — изменить" : "🖼  Поставить фото на фон");
        AlertDialog[] lookDlg = new AlertDialog[1];
        photo.setOnClickListener(v -> {
            if (lookDlg[0] != null) lookDlg[0].dismiss(); // редактор сам сохранит настройки
            startActivity(new Intent(this, BgEditorActivity.class));
        });
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.topMargin = dp(8);
        box.addView(photo, plp);

        box.addView(label(look.photo ? "Фон (выбор цвета уберёт фото)" : "Фон"));
        box.addView(swatches(BG_COLORS, look.photo ? 0 : look.bg, c -> {
            look.photo = false;
            look.bg = c;
            look.darkText = isLight(c); // на светлом фоне сразу тёмный текст
            apply.run();
        }));

        TextView alphaLabel = label("Непрозрачность фона: " + look.alpha + "%");
        box.addView(alphaLabel);
        SeekBar alpha = new SeekBar(this);
        alpha.setMax(100);
        alpha.setProgress(look.alpha);
        alpha.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int value, boolean fromUser) {
                alphaLabel.setText("Непрозрачность фона: " + value + "%");
                look.alpha = value;
            }

            @Override
            public void onStartTrackingTouch(SeekBar sb) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar sb) {
                apply.run();
            }
        });
        box.addView(alpha);

        box.addView(label("Цвет урока (кольцо и выделение)"));
        box.addView(swatches(ACCENTS, look.accent, c -> {
            look.accent = c;
            apply.run();
        }));

        box.addView(label("Цвет перемены"));
        box.addView(swatches(ACCENTS, look.brk, c -> {
            look.brk = c;
            apply.run();
        }));

        CheckBox dark = new CheckBox(this);
        dark.setText("Тёмный текст (для светлого фона)");
        dark.setChecked(look.darkText);
        dark.setOnCheckedChangeListener((b, checked) -> {
            look.darkText = checked;
            apply.run();
        });
        box.addView(dark);
        lookDarkBox = dark;

        TextView note = label("Изменения сразу видны на виджете.");
        note.setTextSize(12);
        box.addView(note);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        lookDlg[0] = dialog().setTitle("Вид виджета")
                .setView(scroll)
                .setPositiveButton("Готово", null)
                .setNeutralButton("Сбросить", (d, w) -> {
                    Store.saveLook(this, new Store.Look());
                    WidgetUpdater.updateAll(this);
                })
                .show();
    }

    private interface ColorPick {
        void pick(int color);
    }

    private View swatches(int[] colors, int selected, ColorPick onPick) {
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        List<View> dots = new ArrayList<>();
        for (int c : colors) {
            View dot = new View(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(36), dp(36));
            lp.setMarginEnd(dp(10));
            dot.setLayoutParams(lp);
            dot.setBackground(dotDrawable(c, (c | 0xFF000000) == (selected | 0xFF000000)));
            dot.setOnClickListener(v -> {
                for (int i = 0; i < dots.size(); i++) {
                    dots.get(i).setBackground(dotDrawable(colors[i], dots.get(i) == v));
                }
                onPick.pick(c);
                if (lookDarkBox != null && lookState != null) lookDarkBox.setChecked(lookState.darkText);
            });
            dots.add(dot);
            row.addView(dot);
        }
        hs.addView(row);
        return hs;
    }

    private android.graphics.drawable.GradientDrawable dotDrawable(int color, boolean selected) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        g.setColor(color);
        if (selected) g.setStroke(dp(3), 0xFFFFFFFF);
        else g.setStroke(dp(1), 0xFF48484A);
        return g;
    }

    private static boolean isLight(int c) {
        int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
        return (r * 299 + g * 587 + b * 114) / 1000 > 160;
    }

    // =====================================================================
    // вспомогательное
    // =====================================================================

    private TextView label(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(GREY);
        t.setTextSize(13);
        t.setPadding(0, dp(14), 0, dp(6));
        return t;
    }

    private void styleField(EditText e) {
        e.setBackgroundResource(R.drawable.field_bg);
        e.setPadding(dp(14), dp(12), dp(14), dp(12));
        e.setTextColor(0xFFFFFFFF);
        e.setHintTextColor(0xFF636366);
    }

    private View padded(View child) {
        LinearLayout box = new LinearLayout(this);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(child, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return box;
    }

    private static String capitalize(String s) {
        return s.isEmpty() ? s : s.substring(0, 1).toUpperCase(RU) + s.substring(1);
    }
}
