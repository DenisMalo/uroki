package ru.mylessons.widget;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Хранение домашки (обёртка над HwLogic для Android). */
public final class HwStore {
    private static final String PREFS = "hw";
    private static final String KEY = "list";

    private HwStore() {}

    public static HwLogic.Source source(Context c) {
        Context app = c.getApplicationContext();
        return new HwLogic.Source() {
            @Override
            public List<Lesson> schedule(LocalDate d) {
                return Store.getSchedule(app, d);
            }

            @Override
            public List<int[]> bells(LocalDate d) {
                return Store.getBells(app, d);
            }
        };
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static List<HwLogic.Homework> all(Context c) {
        List<HwLogic.Homework> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString(KEY, "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                HwLogic.Homework h = new HwLogic.Homework();
                h.id = o.optString("id");
                h.subject = o.optString("s");
                h.text = o.optString("t");
                h.from = LocalDate.parse(o.optString("f"));
                String d = o.optString("d", "");
                h.due = d.isEmpty() ? null : LocalDate.parse(d);
                h.created = o.optLong("c");
                h.doneMode = o.optInt("m", HwLogic.AUTO);
                JSONArray p = o.optJSONArray("p");
                if (p != null) for (int j = 0; j < p.length(); j++) h.photos.add(p.getString(j));
                out.add(h);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private static void writeAll(Context c, List<HwLogic.Homework> list) {
        JSONArray a = new JSONArray();
        try {
            for (HwLogic.Homework h : list) {
                JSONObject o = new JSONObject();
                o.put("id", h.id);
                o.put("s", h.subject);
                o.put("t", h.text);
                o.put("f", h.from.toString());
                o.put("d", h.due == null ? "" : h.due.toString());
                o.put("c", h.created);
                o.put("m", h.doneMode);
                JSONArray p = new JSONArray();
                for (String s : h.photos) p.put(s);
                o.put("p", p);
                a.put(o);
            }
        } catch (JSONException ignored) {
        }
        prefs(c).edit().putString(KEY, a.toString()).apply();
    }

    /** ДЗ по этому предмету, записанное на уроке этого дня (если уже есть). */
    public static HwLogic.Homework find(Context c, String subject, LocalDate from) {
        String k = Lesson.key(subject);
        for (HwLogic.Homework h : all(c)) {
            if (from.equals(h.from) && Lesson.key(h.subject).equals(k)) return h;
        }
        return null;
    }

    public static HwLogic.Homework create(Context c, String subject, LocalDate from) {
        HwLogic.Homework h = new HwLogic.Homework();
        h.id = UUID.randomUUID().toString();
        h.subject = subject;
        h.from = from;
        h.created = System.currentTimeMillis();
        h.due = HwLogic.computeDue(source(c), subject, from, LocalDate.now());
        return h;
    }

    public static void save(Context c, HwLogic.Homework h) {
        List<HwLogic.Homework> list = all(c);
        boolean found = false;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id.equals(h.id)) {
                list.set(i, h);
                found = true;
                break;
            }
        }
        if (!found) list.add(h);
        writeAll(c, list);
    }

    public static void delete(Context c, HwLogic.Homework h) {
        List<HwLogic.Homework> list = all(c);
        for (int i = list.size() - 1; i >= 0; i--) {
            if (list.get(i).id.equals(h.id)) list.remove(i);
        }
        for (String p : h.photos) Photos.delete(c, p);
        writeAll(c, list);
    }

    public static boolean isDone(Context c, HwLogic.Homework h) {
        return HwLogic.isDone(source(c), h, System.currentTimeMillis(), ZoneId.systemDefault());
    }

    public static void setDone(Context c, HwLogic.Homework h, boolean done) {
        h.doneMode = HwLogic.modeFor(source(c), h, done, System.currentTimeMillis(), ZoneId.systemDefault());
        save(c, h);
    }

    /** После изменения расписания: перенести ДЗ, если урок пропал или появился раньше. */
    public static void reconcile(Context c) {
        List<HwLogic.Homework> list = all(c);
        if (HwLogic.reconcile(source(c), list, LocalDate.now(), System.currentTimeMillis(),
                ZoneId.systemDefault())) {
            writeAll(c, list);
        }
    }

    /** ДЗ, которые сдаются в этот день: ключ предмета → ДЗ. */
    public static Map<String, List<HwLogic.Homework>> dueOn(Context c, LocalDate d) {
        Map<String, List<HwLogic.Homework>> out = new HashMap<>();
        for (HwLogic.Homework h : all(c)) {
            if (!d.equals(h.due)) continue;
            List<HwLogic.Homework> l = out.get(Lesson.key(h.subject));
            if (l == null) {
                l = new ArrayList<>();
                out.put(Lesson.key(h.subject), l);
            }
            l.add(h);
        }
        for (List<HwLogic.Homework> l : out.values()) l.sort((a, b) -> Long.compare(a.created, b.created));
        return out;
    }

    /** Невыполненное ДЗ на день для уведомления, без выключенных предметов, по порядку уроков. */
    public static List<HwLogic.Homework> forNotification(Context c, LocalDate d) {
        Set<String> off = Store.notifOff(c);
        HwLogic.Source src = source(c);
        List<HwLogic.Homework> out = new ArrayList<>();
        for (HwLogic.Homework h : all(c)) {
            if (d.equals(h.due) && !isDone(c, h) && !off.contains(Lesson.key(h.subject))) out.add(h);
        }
        out.sort((a, b) -> {
            int c1 = Integer.compare(HwLogic.indexOf(src, d, a.subject), HwLogic.indexOf(src, d, b.subject));
            return c1 != 0 ? c1 : Long.compare(a.created, b.created);
        });
        return out;
    }
}
