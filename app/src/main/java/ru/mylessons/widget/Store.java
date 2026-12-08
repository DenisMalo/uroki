package ru.mylessons.widget;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Хранение расписаний, звонков, предметов и оформления. */
public final class Store {
    private static final String PREFS = "data";
    private static final String KEY_BELLS = "bells";
    private static final String KEY_SCHED = "sched_";
    private static final String KEY_SUBJECTS = "subjects";
    private static final String KEY_WEEK = "week_";

    public static final String DEFAULT_BELLS =
            "08:00-08:40\n08:50-09:30\n09:40-10:20\n10:40-11:20\n"
                    + "11:40-12:20\n12:30-13:10\n13:20-14:00\n14:10-14:50";

    private static final Pattern BELL = Pattern.compile(
            "(\\d{1,2})[:.](\\d{2})\\s*[-–—]\\s*(\\d{1,2})[:.](\\d{2})");

    private Store() {}

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    // ---------- Звонки ----------

    // day: 0 — обычные дни, 1..7 — свой вариант для дня недели (1 = понедельник)
    private static String bellsKey(int day) {
        return day == 0 ? KEY_BELLS : KEY_BELLS + "_" + day;
    }

    public static boolean hasOwnBells(Context c, int day) {
        return day != 0 && prefs(c).contains(bellsKey(day));
    }

    /** Ключ, по которому реально берутся звонки этого дня. */
    private static String effectiveKey(Context c, int day) {
        return hasOwnBells(c, day) ? bellsKey(day) : KEY_BELLS;
    }

    public static String getBellsText(Context c, int day) {
        return prefs(c).getString(effectiveKey(c, day), DEFAULT_BELLS);
    }

    /** Есть ли нулевой урок (тогда первая строка звонков — урок 0). */
    public static boolean hasZero(Context c, int day) {
        return prefs(c).getBoolean(effectiveKey(c, day) + "_zero", false);
    }

    public static void setBells(Context c, int day, String text, boolean zero) {
        prefs(c).edit()
                .putString(bellsKey(day), text)
                .putBoolean(bellsKey(day) + "_zero", zero)
                .apply();
    }

    public static void clearOwnBells(Context c, int day) {
        prefs(c).edit().remove(bellsKey(day)).remove(bellsKey(day) + "_zero").apply();
    }

    public static List<int[]> getBells(Context c, LocalDate d) {
        return parseBells(getBellsText(c, d.getDayOfWeek().getValue()));
    }

    /** С какого номера считать уроки в этот день: 0 или 1. */
    public static int firstNumber(Context c, LocalDate d) {
        return hasZero(c, d.getDayOfWeek().getValue()) ? 0 : 1;
    }

    /** Каждый элемент: {начало, конец} в секундах от полуночи. */
    public static List<int[]> parseBells(String text) {
        List<int[]> out = new ArrayList<>();
        Matcher m = BELL.matcher(text == null ? "" : text);
        while (m.find()) {
            int s = (Integer.parseInt(m.group(1)) * 60 + Integer.parseInt(m.group(2))) * 60;
            int e = (Integer.parseInt(m.group(3)) * 60 + Integer.parseInt(m.group(4))) * 60;
            if (e > s) out.add(new int[]{s, e});
        }
        return out;
    }

    public static String formatBell(int[] b) {
        return String.format(Locale.US, "%d:%02d–%d:%02d",
                b[0] / 3600, (b[0] / 60) % 60, b[1] / 3600, (b[1] / 60) % 60);
    }

    // ---------- Расписания ----------
    // Недельное расписание: свой список на каждый день недели (1 = пн … 7 = вс).
    // Изменение на конкретную дату хранится отдельно и перекрывает недельное только в этот день.

    /** Что показывать в этот день: изменение на дату, иначе недельное, иначе null. */
    public static List<Lesson> getSchedule(Context c, LocalDate date) {
        List<Lesson> o = getOverride(c, date);
        if (o != null) return o;
        List<Lesson> w = getWeekly(c, date.getDayOfWeek().getValue());
        if (w != null) return w;
        // недельное расписание задано, а на этот день в нём пусто — значит, уроков нет
        return hasAnyWeekly(c) ? new ArrayList<>() : null;
    }

    public static boolean hasAnyWeekly(Context c) {
        for (String k : prefs(c).getAll().keySet()) if (k.startsWith(KEY_WEEK)) return true;
        return false;
    }

    /** Предметы, которые реально есть в расписании: недельное + изменения с сегодняшнего дня. Ключ → название. */
    public static LinkedHashMap<String, String> activeSubjects(Context c) {
        LinkedHashMap<String, String> out = new LinkedHashMap<>();
        for (int d = 1; d <= 7; d++) addSubjects(out, getWeekly(c, d));
        LocalDate today = LocalDate.now();
        for (String k : prefs(c).getAll().keySet()) {
            if (!k.startsWith(KEY_SCHED)) continue;
            try {
                LocalDate d = LocalDate.parse(k.substring(KEY_SCHED.length()));
                if (!d.isBefore(today)) addSubjects(out, getOverride(c, d));
            } catch (Exception ignored) {
            }
        }
        return out;
    }

    private static void addSubjects(LinkedHashMap<String, String> out, List<Lesson> list) {
        if (list == null) return;
        for (Lesson l : list) if (!l.isEmpty() && !out.containsKey(l.key())) out.put(l.key(), l.name);
    }

    /** Изменение именно на эту дату (null — если его нет). */
    public static List<Lesson> getOverride(Context c, LocalDate date) {
        String s = prefs(c).getString(KEY_SCHED + date, null);
        return s == null ? null : fromJson(s);
    }

    public static void clearOverride(Context c, LocalDate date) {
        prefs(c).edit().remove(KEY_SCHED + date).apply();
    }

    public static List<Lesson> getWeekly(Context c, int dow) {
        String s = prefs(c).getString(KEY_WEEK + dow, null);
        return s == null ? null : fromJson(s);
    }

    public static void saveWeekly(Context c, int dow, List<Lesson> list) {
        SharedPreferences.Editor e = prefs(c).edit();
        if (list.isEmpty()) e.remove(KEY_WEEK + dow);
        else e.putString(KEY_WEEK + dow, toJson(list));
        rememberSubjects(c, e, list);
        e.apply();
    }

    public static void saveSchedule(Context c, LocalDate date, List<Lesson> list) {
        SharedPreferences p = prefs(c);
        SharedPreferences.Editor e = p.edit();
        e.putString(KEY_SCHED + date, toJson(list));
        rememberSubjects(c, e, list);

        // чистим старые дни
        LocalDate old = LocalDate.now().minusDays(14);
        for (String k : p.getAll().keySet()) {
            if (!k.startsWith(KEY_SCHED)) continue;
            try {
                if (LocalDate.parse(k.substring(KEY_SCHED.length())).isBefore(old)) e.remove(k);
            } catch (Exception ignored) {
            }
        }
        e.apply();
    }

    /** Запоминаем предметы и кабинеты для подсказок. */
    private static void rememberSubjects(Context c, SharedPreferences.Editor e, List<Lesson> list) {
        try {
            JSONObject subj = new JSONObject(prefs(c).getString(KEY_SUBJECTS, "{}"));
            for (Lesson l : list) {
                if (!l.isEmpty()) subj.put(l.name, l.room);
            }
            e.putString(KEY_SUBJECTS, subj.toString());
        } catch (JSONException ignored) {
        }
    }

    /** Самое свежее сохранённое расписание (кроме указанного дня) — для автозаполнения. */
    public static List<Lesson> latestOther(Context c, LocalDate except) {
        LocalDate best = null;
        for (String k : prefs(c).getAll().keySet()) {
            if (!k.startsWith(KEY_SCHED)) continue;
            try {
                LocalDate d = LocalDate.parse(k.substring(KEY_SCHED.length()));
                if (d.equals(except)) continue;
                if (best == null || d.isAfter(best)) best = d;
            } catch (Exception ignored) {
            }
        }
        return best == null ? null : getOverride(c, best);
    }

    /** Все предметы, которые когда-либо вводились: название → кабинет. */
    public static LinkedHashMap<String, String> subjects(Context c) {
        LinkedHashMap<String, String> out = new LinkedHashMap<>();
        try {
            JSONObject o = new JSONObject(prefs(c).getString(KEY_SUBJECTS, "{}"));
            Iterator<String> it = o.keys();
            while (it.hasNext()) {
                String k = it.next();
                out.put(k, o.optString(k, ""));
            }
        } catch (JSONException ignored) {
        }
        return out;
    }

    // ---------- Оформление виджета ----------

    public static final class Look {
        public String prefix = "";       // "" — общий вид, "s_" — отдельный вид для 2×2
        public int bg = 0xFF000000;
        public int alpha = 100;          // непрозрачность фона, %
        public int accent = 0xFF0A84FF;  // урок
        public int brk = 0xFFFF9F0A;     // перемена
        public boolean darkText = false;
        public int scale = 100;          // размер текста, %
        public int radius = 24;          // скругление углов, dp
        public boolean showList = true;  // список уроков справа
        public boolean showRoom = true;  // кабинет
        public boolean showNext = true;  // «Далее»
        public int ringStyle = 0;        // 0 кольцо, 1 полоска, 2 только цифры
        public int ringThick = 8;        // толщина, % диаметра
        public int timerFmt = 0;         // 0 «12», 1 «12 мин», 2 время конца «08:55»
        public int font = 0;             // см. Fonts
        public boolean subjColors = false; // цвет по предмету
        // фото на фоне — общее для всех видов
        public boolean photo = false;
        public int dim = 35;             // затемнение фото, %
        public long photoVer = 0;
    }

    /** Вид для виджета данного размера: отдельный для 2×2, если включён, иначе общий. */
    public static Look getLook(Context c, boolean small) {
        if (small && prefs(c).getBoolean("s_look_on", false)) return getLookRaw(c, "s_");
        return getLookRaw(c, "");
    }

    public static Look getLook(Context c) {
        return getLookRaw(c, "");
    }

    public static boolean smallLookOn(Context c) {
        return prefs(c).getBoolean("s_look_on", false);
    }

    public static void setSmallLookOn(Context c, boolean on) {
        SharedPreferences p = prefs(c);
        // при первом включении копируем общий вид как заготовку
        if (on && !p.contains("s_look_bg")) {
            Look l = getLookRaw(c, "");
            l.prefix = "s_";
            saveLook(c, l);
        }
        p.edit().putBoolean("s_look_on", on).apply();
    }

    public static Look getLookRaw(Context c, String pre) {
        SharedPreferences p = prefs(c);
        Look l = new Look();
        l.prefix = pre;
        l.bg = p.getInt(pre + "look_bg", l.bg);
        l.alpha = p.getInt(pre + "look_alpha", l.alpha);
        l.accent = p.getInt(pre + "look_accent", l.accent);
        l.brk = p.getInt(pre + "look_break", l.brk);
        l.darkText = p.getBoolean(pre + "look_dark", l.darkText);
        l.scale = p.getInt(pre + "look_scale", l.scale);
        l.radius = p.getInt(pre + "look_radius", l.radius);
        l.showList = p.getBoolean(pre + "look_list", l.showList);
        l.showRoom = p.getBoolean(pre + "look_room", l.showRoom);
        l.showNext = p.getBoolean(pre + "look_next", l.showNext);
        l.ringStyle = p.getInt(pre + "look_ring", l.ringStyle);
        l.ringThick = p.getInt(pre + "look_thick", l.ringThick);
        l.timerFmt = p.getInt(pre + "look_tfmt", l.timerFmt);
        l.font = p.getInt(pre + "look_font", l.font);
        l.subjColors = p.getBoolean(pre + "look_subj", l.subjColors);
        l.photo = p.getBoolean("look_photo", l.photo);
        l.dim = p.getInt("look_dim", l.dim);
        l.photoVer = p.getLong("look_photo_ver", l.photoVer);
        return l;
    }

    public static void saveLook(Context c, Look l) {
        String pre = l.prefix == null ? "" : l.prefix;
        prefs(c).edit()
                .putInt(pre + "look_bg", l.bg)
                .putInt(pre + "look_alpha", l.alpha)
                .putInt(pre + "look_accent", l.accent)
                .putInt(pre + "look_break", l.brk)
                .putBoolean(pre + "look_dark", l.darkText)
                .putInt(pre + "look_scale", l.scale)
                .putInt(pre + "look_radius", l.radius)
                .putBoolean(pre + "look_list", l.showList)
                .putBoolean(pre + "look_room", l.showRoom)
                .putBoolean(pre + "look_next", l.showNext)
                .putInt(pre + "look_ring", l.ringStyle)
                .putInt(pre + "look_thick", l.ringThick)
                .putInt(pre + "look_tfmt", l.timerFmt)
                .putInt(pre + "look_font", l.font)
                .putBoolean(pre + "look_subj", l.subjColors)
                .putBoolean("look_photo", l.photo)
                .putInt("look_dim", l.dim)
                .putLong("look_photo_ver", l.photoVer)
                .apply();
    }

    // ---------- Сокращения предметов для виджета ----------

    public static String abbr(Context c, String name) {
        try {
            return new JSONObject(prefs(c).getString("abbr", "{}")).optString(Lesson.key(name), "");
        } catch (JSONException e) {
            return "";
        }
    }

    public static void setAbbr(Context c, String name, String short_) {
        try {
            JSONObject o = new JSONObject(prefs(c).getString("abbr", "{}"));
            if (short_ == null || short_.trim().isEmpty()) o.remove(Lesson.key(name));
            else o.put(Lesson.key(name), short_.trim());
            prefs(c).edit().putString("abbr", o.toString()).apply();
        } catch (JSONException ignored) {
        }
    }

    // ---------- Свои тексты виджета ----------

    public static final String T_AFTER = "after", T_NONE = "none", T_UNSET = "unset", T_MORNING = "morning";

    public static String getPhrases(Context c, String key) {
        return prefs(c).getString("txt_" + key, "");
    }

    public static void setPhrases(Context c, String key, String text) {
        prefs(c).edit().putString("txt_" + key, text).apply();
    }

    /** Случайная фраза из списка (по строке), но один раз в день: пока дата та же, фраза не меняется. */
    public static String pickPhrase(Context c, String key, String fallback, LocalDate day) {
        List<String> opts = new ArrayList<>();
        for (String s : getPhrases(c, key).split("\\n")) if (!s.trim().isEmpty()) opts.add(s.trim());
        if (opts.isEmpty()) return fallback;
        int h = Math.abs((day.toString() + key).hashCode());
        return opts.get(h % opts.size());
    }

    // ---------- Реальные размеры виджета (dp) для каждого варианта: 0 = 2×2, 1 = 3×2, 2 = 4×2 ----------

    private static final int[][] DEFAULT_SIZE = {{180, 180}, {270, 180}, {360, 180}};

    public static int[] getMeasured(Context c, int cat) {
        SharedPreferences p = prefs(c);
        return new int[]{p.getInt("size_w_" + cat, DEFAULT_SIZE[cat][0]),
                p.getInt("size_h_" + cat, DEFAULT_SIZE[cat][1])};
    }

    public static void setMeasured(Context c, int cat, int w, int h) {
        int[] old = getMeasured(c, cat);
        if (old[0] == w && old[1] == h) return;
        prefs(c).edit().putInt("size_w_" + cat, w).putInt("size_h_" + cat, h).apply();
    }

    // ---------- Уведомления о ДЗ ----------

    public static boolean notifOn(Context c) {
        return prefs(c).getBoolean("notif_on", true);
    }

    public static void setNotifOn(Context c, boolean on) {
        prefs(c).edit().putBoolean("notif_on", on).apply();
    }

    /** Время уведомления, минуты от полуночи (по умолчанию 20:00). */
    public static int notifTime(Context c) {
        return prefs(c).getInt("notif_time", 20 * 60);
    }

    public static void setNotifTime(Context c, int minutes) {
        prefs(c).edit().putInt("notif_time", minutes).apply();
    }

    /** Ключи предметов, для которых уведомления выключены. */
    public static java.util.Set<String> notifOff(Context c) {
        return new java.util.HashSet<>(prefs(c).getStringSet("notif_off", new java.util.HashSet<>()));
    }

    public static void setNotifOff(Context c, java.util.Set<String> keys) {
        prefs(c).edit().putStringSet("notif_off", new java.util.HashSet<>(keys)).apply();
    }

    public static boolean flag(Context c, String name) {
        return prefs(c).getBoolean("flag_" + name, false);
    }

    public static void setFlag(Context c, String name) {
        prefs(c).edit().putBoolean("flag_" + name, true).apply();
    }

    private static String toJson(List<Lesson> list) {
        JSONArray a = new JSONArray();
        for (Lesson l : list) {
            JSONObject o = new JSONObject();
            try {
                o.put("n", l.name);
                o.put("r", l.room);
            } catch (JSONException ignored) {
            }
            a.put(o);
        }
        return a.toString();
    }

    private static List<Lesson> fromJson(String s) {
        List<Lesson> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(s);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                out.add(new Lesson(o.optString("n", ""), o.optString("r", "")));
            }
        } catch (JSONException ignored) {
        }
        return out;
    }
}
