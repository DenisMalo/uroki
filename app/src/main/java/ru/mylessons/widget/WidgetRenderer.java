package ru.mylessons.widget;

import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.DisplayMetrics;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Рисует виджет в картинку (так работают шрифты, размеры, форма кольца и фото на фоне).
 * Одна и та же отрисовка используется на рабочем столе и в предпросмотре внутри приложения.
 */
public final class WidgetRenderer {
    private static final Locale RU = Locale.forLanguageTag("ru");
    public static final int WIDE_DP = 240;

    // ---------- шрифты ----------

    public static final String[] FONT_NAMES = {
            "Системный", "Inter", "Fira Sans", "Carlito", "Comic Relief", "С засечками", "Моноширинный"
    };
    private static final String[][] FONT_FILES = {
            null,
            {"inter_r.otf", "inter_b.otf"},
            {"fira_r.ttf", "fira_b.ttf"},
            {"carlito_r.ttf", "carlito_b.ttf"},
            {"comic_r.ttf", "comic_b.ttf"},
            {"serif_r.ttf", "serif_b.ttf"},
            {"mono_r.ttf", "mono_b.ttf"}
    };
    private static final Typeface[][] FONT_CACHE = new Typeface[FONT_FILES.length][];

    /** {обычный, жирный} */
    public static synchronized Typeface[] fonts(Context c, int idx) {
        Typeface[] def = {Typeface.DEFAULT, Typeface.DEFAULT_BOLD};
        if (idx <= 0 || idx >= FONT_FILES.length) return def;
        if (FONT_CACHE[idx] == null) {
            try {
                AssetManager am = c.getApplicationContext().getAssets();
                FONT_CACHE[idx] = new Typeface[]{
                        Typeface.createFromAsset(am, "fonts/" + FONT_FILES[idx][0]),
                        Typeface.createFromAsset(am, "fonts/" + FONT_FILES[idx][1])};
            } catch (Exception e) {
                return def;
            }
        }
        return FONT_CACHE[idx];
    }

    // ---------- цвета ----------

    private static final int[] SUBJ = {
            0xFF0A84FF, 0xFF30D158, 0xFFFF9F0A, 0xFFBF5AF2, 0xFFFF375F,
            0xFF64D2FF, 0xFFFFD60A, 0xFF5E5CE6, 0xFFFF453A, 0xFF66D4CF
    };

    public static int subjectColor(String name) {
        return SUBJ[Math.abs(Lesson.key(name).hashCode()) % SUBJ.length];
    }

    private static final class Pal {
        final int title, text, sub, dim, track, green = 0xFF30D158;

        Pal(Store.Look l) {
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

    // ---------- модель: что показывать ----------

    public static final class Row {
        public String num = "", name = "", room = "";
        public int state;      // 0 прошёл, 1 идёт сейчас, 2 следующий, 3 впереди
        public int color;      // цвет предмета
    }

    public static final class Model {
        public String day = "", room = "", tag = "";
        public int tagKind;              // 0 урок, 1 перемена, 2 зелёный, 3 серый
        public int accentOverride;       // цвет предмета (0 — нет)
        public String title = "", titleShort = "";
        public int ring;                 // 0 нет, 1 урок, 2 перемена, 3 до уроков
        public float frac;
        public String timerMain = "", timerSub = "";
        public String cap = "", val = "";
        public boolean capIsNext;        // «Далее:» — его можно скрыть в настройках
        public final List<Row> rows = new ArrayList<>();
        public long nextUpdateAt;
    }

    private static String disp(Context c, Lesson l) {
        if (l.isEmpty()) return "—";
        String a = Store.abbr(c, l.name);
        return a.isEmpty() ? l.name : a;
    }

    private static String label(Context c, Lesson l, boolean room) {
        String n = disp(c, l);
        return room && !l.room.isEmpty() && !l.isEmpty() ? n + " (" + l.room + ")" : n;
    }

    private static String clock(long ms, ZoneId zone) {
        ZonedDateTime t = Instant.ofEpochMilli(ms).atZone(zone);
        return String.format(Locale.US, "%d:%02d", t.getHour(), t.getMinute());
    }

    private static void timer(Model m, Store.Look look, long remMs, long now, ZoneId zone) {
        long min = Math.max(1, (remMs + 59_999L) / 60_000L);
        if (look.timerFmt == 2) {
            m.timerMain = clock(now + remMs, zone);
            m.timerSub = "";
            return;
        }
        m.timerMain = min >= 60 ? (min / 60) + ":" + String.format(Locale.US, "%02d", min % 60) : String.valueOf(min);
        m.timerSub = look.timerFmt == 1 && min < 60 ? "мин" : "";
    }

    public static Model build(Context c, LocalDate today, long now, Store.Look look, ZoneId zone) {
        long dayStart = today.atStartOfDay(zone).toInstant().toEpochMilli();
        List<Lesson> lessons = Store.getSchedule(c, today);
        List<int[]> bells = Store.getBells(c, today);
        int base = Store.firstNumber(c, today);
        Calc.State st = Calc.compute(lessons, bells, dayStart, now);

        Model m = new Model();
        m.nextUpdateAt = st.nextUpdateAt;
        m.day = today.getDayOfWeek().getDisplayName(TextStyle.FULL_STANDALONE, RU).toUpperCase(RU);

        if (lessons != null) {
            for (int i = 0; i < lessons.size(); i++) {
                Lesson l = lessons.get(i);
                Row r = new Row();
                r.num = String.valueOf(i + base);
                r.name = disp(c, l);
                r.room = l.isEmpty() ? "" : l.room;
                r.color = l.isEmpty() ? 0 : subjectColor(l.name);
                boolean past = i >= bells.size() || now >= dayStart + bells.get(i)[1] * 1000L;
                if (st.kind == Calc.LESSON && st.index == i) r.state = 1;
                else if ((st.kind == Calc.BREAK || st.kind == Calc.BEFORE) && st.index == i) r.state = 2;
                else r.state = past ? 0 : 3;
                m.rows.add(r);
            }
        }

        switch (st.kind) {
            case Calc.LESSON: {
                Lesson cur = lessons.get(st.index);
                m.room = cur.room.isEmpty() ? "" : "каб. " + cur.room;
                m.tag = "УРОК " + (st.index + base);
                m.tagKind = 0;
                if (look.subjColors) m.accentOverride = subjectColor(cur.name);
                m.title = cur.name;
                m.titleShort = disp(c, cur);
                m.ring = 1;
                m.frac = Calc.ringProgress(st) / 1000f;
                timer(m, look, st.remainingMs, now, zone);
                m.cap = "Далее:";
                m.capIsNext = true;
                m.val = st.nextIndex >= 0 ? label(c, lessons.get(st.nextIndex), look.showRoom) : "Последний урок";
                break;
            }
            case Calc.BREAK: {
                Lesson up = lessons.get(st.index);
                m.tag = (st.window ? "ОКНО" : "ПЕРЕМЕНА") + " · урок " + (st.index + base);
                m.tagKind = 1;
                m.room = up.room.isEmpty() ? "" : "каб. " + up.room;
                m.title = up.name;
                m.titleShort = disp(c, up);
                m.ring = 2;
                m.frac = Calc.ringProgress(st) / 1000f;
                timer(m, look, st.remainingMs, now, zone);
                m.cap = "Начало в";
                m.val = clock(now + st.remainingMs, zone);
                break;
            }
            case Calc.BEFORE: {
                Lesson first = lessons.get(st.index);
                m.tag = "ДО УРОКОВ";
                m.tagKind = 2;
                String start = clock(now + st.remainingMs, zone);
                if (st.remainingMs < 3_600_000L) {
                    m.title = first.name;
                    m.titleShort = disp(c, first);
                    m.room = first.room.isEmpty() ? "" : "каб. " + first.room;
                    m.ring = 3;
                    m.frac = Calc.ringProgress(st) / 1000f;
                    timer(m, look, st.remainingMs, now, zone);
                    m.cap = "Начало в";
                    m.val = start;
                } else {
                    String morning = Store.pickPhrase(c, Store.T_MORNING, "", today);
                    if (morning.isEmpty()) {
                        m.title = "Начало в " + start;
                        m.cap = "Первый урок:";
                    } else {
                        m.title = morning;
                        m.cap = "Начало в " + start + ":";
                    }
                    m.titleShort = m.title;
                    m.val = label(c, first, look.showRoom);
                }
                break;
            }
            case Calc.AFTER: {
                m.tag = "УРОКИ ЗАКОНЧИЛИСЬ";
                m.tagKind = 2;
                m.title = Store.pickPhrase(c, Store.T_AFTER, "Свободен!", today);
                m.titleShort = m.title;
                List<Lesson> tmr = Store.getSchedule(c, today.plusDays(1));
                Lesson first = null;
                if (tmr != null) for (Lesson l : tmr) if (!l.isEmpty()) {
                    first = l;
                    break;
                }
                if (first != null) {
                    m.cap = "Завтра первым:";
                    m.val = label(c, first, look.showRoom);
                } else {
                    m.val = "Отдыхай";
                }
                break;
            }
            default: {
                m.tagKind = 3;
                if (lessons == null) {
                    m.tag = "НЕ ЗАДАНО";
                    m.title = Store.pickPhrase(c, Store.T_UNSET, "Нет расписания", today);
                    m.val = "Нажми, чтобы расставить";
                } else {
                    m.tag = "СЕГОДНЯ";
                    m.title = Store.pickPhrase(c, Store.T_NONE, "Уроков нет", today);
                    m.val = "Отдыхай";
                }
                m.titleShort = m.title;
            }
        }
        return m;
    }

    /** Примерная картинка для предпросмотра: идёт урок. Берёт настоящие уроки на сегодня, если они есть. */
    public static Model sample(Context c, Store.Look look) {
        Model m = new Model();
        m.day = LocalDate.now().getDayOfWeek().getDisplayName(TextStyle.FULL_STANDALONE, RU).toUpperCase(RU);
        List<Lesson> ls = Store.getSchedule(c, LocalDate.now());
        List<String> names = new ArrayList<>();
        List<String> rooms = new ArrayList<>();
        if (ls != null) for (Lesson l : ls) {
            names.add(l.isEmpty() ? "—" : (Store.abbr(c, l.name).isEmpty() ? l.name : Store.abbr(c, l.name)));
            rooms.add(l.room);
        }
        if (names.size() < 3) {
            names.clear();
            rooms.clear();
            String[] n = {"—", "Алгебра", "Физика", "Литература", "Англ. яз", "История", "Геометрия"};
            String[] r = {"", "210", "209", "312", "305", "201", "210"};
            for (int i = 0; i < n.length; i++) {
                names.add(n[i]);
                rooms.add(r[i]);
            }
        }
        int cur = Math.min(3, names.size() - 1);
        int base = Store.firstNumber(c, LocalDate.now());
        for (int i = 0; i < names.size(); i++) {
            Row r = new Row();
            r.num = String.valueOf(i + base);
            r.name = names.get(i);
            r.room = rooms.get(i);
            r.color = subjectColor(r.name);
            r.state = i < cur ? 0 : (i == cur ? 1 : 3);
            m.rows.add(r);
        }
        Row cr = m.rows.get(cur);
        m.room = cr.room.isEmpty() ? "" : "каб. " + cr.room;
        m.tag = "УРОК " + cr.num;
        if (look.subjColors) m.accentOverride = subjectColor(cr.name);
        m.title = cr.name;
        m.titleShort = cr.name;
        m.ring = 1;
        m.frac = 0.62f;
        long min = 17;
        m.timerMain = look.timerFmt == 2 ? "11:23" : String.valueOf(min);
        m.timerSub = look.timerFmt == 1 ? "мин" : "";
        m.cap = "Далее:";
        m.capIsNext = true;
        if (cur + 1 < m.rows.size()) {
            Row nx = m.rows.get(cur + 1);
            m.val = nx.name + (look.showRoom && !nx.room.isEmpty() ? " (" + nx.room + ")" : "");
        } else {
            m.val = "Последний урок";
        }
        return m;
    }

    // ---------- фон ----------

    public static void drawBackground(Context c, Canvas cv, RectF a, float radius, Store.Look look, int cat) {
        Path clip = new Path();
        clip.addRoundRect(a, radius, radius, Path.Direction.CW);
        cv.save();
        cv.clipPath(clip);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        boolean drawn = false;
        if (look.photo) {
            int pc = BgImages.available(c, cat);
            if (pc >= 0) {
                Bitmap b = BitmapFactory.decodeFile(BgImages.crop(c, pc).getAbsolutePath());
                if (b != null) {
                    // заполнить рамку по центру без искажений
                    float s = Math.max(a.width() / b.getWidth(), a.height() / b.getHeight());
                    float sw = a.width() / s, sh = a.height() / s;
                    Rect src = new Rect(Math.round((b.getWidth() - sw) / 2f), Math.round((b.getHeight() - sh) / 2f),
                            Math.round((b.getWidth() + sw) / 2f), Math.round((b.getHeight() + sh) / 2f));
                    cv.drawBitmap(b, src, a, p);
                    b.recycle();
                    p.setColor(android.graphics.Color.argb(Math.round(look.dim * 2.55f), 0, 0, 0));
                    cv.drawRect(a, p);
                    drawn = true;
                }
            }
        }
        if (!drawn) {
            p.setColor((look.bg & 0x00FFFFFF) | (Math.round(look.alpha * 2.55f) << 24));
            cv.drawRect(a, p);
        }
        cv.restore();
    }

    // ---------- содержимое ----------

    public static void drawContent(Context c, Canvas cv, RectF a, float u, Model m, Store.Look look, boolean wide) {
        Typeface[] tf = fonts(c, look.font);
        Pal pal = new Pal(look);
        boolean list = wide && look.showList && !m.rows.isEmpty();
        float sc = look.scale / 100f;
        float pad = 14 * u;
        float leftW = (list ? a.width() * 0.56f : a.width()) - pad - (list ? 4 * u : pad);

        // подгоняем масштаб, чтобы всё влезло по высоте
        float uu = u * sc;
        float need = left(cv, false, c, pad, 0, leftW, uu, m, look, wide, pal, tf, a.left);
        float availH = a.height() - 2 * 8 * u;
        if (need > availH) {
            uu *= availH / need;                       // не влезает по высоте — уменьшаем
        } else if (need > 0) {
            // остаётся место (высокий виджет) — увеличиваем, чтобы заполнить высоту, но не больше 1.6×
            float grow = Math.min(1.6f, availH * 0.9f / need);
            if (grow > 1f) uu *= grow;
        }
        need = left(cv, false, c, pad, 0, leftW, uu, m, look, wide, pal, tf, a.left);
        float top = a.top + (a.height() - need) / 2f;
        left(cv, true, c, a.left + pad, top, leftW, uu, m, look, wide, pal, tf, a.left);

        if (list) drawList(c, cv, a, u, Math.min(1.5f, uu / u), m, look, pal, tf);
    }

    private static TextPaint paint(Typeface tf, float size, int color) {
        TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        tp.setTypeface(tf);
        tp.setTextSize(size);
        tp.setColor(color);
        return tp;
    }

    private static int tagColor(Model m, Store.Look look, Pal pal) {
        switch (m.tagKind) {
            case 0:
                return m.accentOverride != 0 ? m.accentOverride : look.accent;
            case 1:
                return look.brk;
            case 2:
                return pal.green;
            default:
                return pal.sub;
        }
    }

    /** Левая часть. draw=false — только измерить высоту. */
    private static float left(Canvas cv, boolean draw, Context c, float x, float top, float w, float u,
                             Model m, Store.Look look, boolean wide, Pal pal, Typeface[] tf, float unused) {
        float y = top;

        // день недели
        TextPaint tp = paint(tf[1], (wide ? 11 : 10) * u, pal.sub);
        tp.setLetterSpacing(0.08f);
        y += tp.getTextSize();
        if (draw) cv.drawText(m.day, x, y, tp);

        // «каб. 4  УРОК 5»
        y += 5 * u;
        float is = (wide ? 12 : 11) * u;
        TextPaint info = paint(tf[0], is, pal.sub);
        TextPaint tag = paint(tf[1], is, tagColor(m, look, pal));
        y += is;
        float ix = x;
        if (look.showRoom && !m.room.isEmpty()) {
            String r = m.room + "  ";
            if (draw) cv.drawText(r, ix, y, info);
            ix += info.measureText(r);
        }
        if (draw) cv.drawText(TextUtils.ellipsize(m.tag, tag, Math.max(10, x + w - ix), TextUtils.TruncateAt.END).toString(), ix, y, tag);

        // название урока
        y += 2 * u;
        TextPaint tt = paint(tf[1], (wide ? 24 : 20) * u, pal.title);
        String title = m.title;
        if (tt.measureText(title) > w && !m.titleShort.isEmpty()) title = m.titleShort;
        float tw0 = tt.measureText(title);
        if (tw0 > w) tt.setTextSize(Math.max(tt.getTextSize() * 0.7f, tt.getTextSize() * w / tw0));
        y += tt.getTextSize();
        if (draw) cv.drawText(TextUtils.ellipsize(title, tt, w, TextUtils.TruncateAt.END).toString(), x, y - tt.descent() * 0.4f, tt);
        y += tt.descent() * 0.6f;

        // нижняя строка: кольцо/цифры + «Далее»
        boolean hasRing = m.ring != 0 && !m.timerMain.isEmpty();
        boolean hasText = (!m.cap.isEmpty() || !m.val.isEmpty()) && !(m.capIsNext && !look.showNext);
        if (!hasRing && !hasText) return y - top;

        y += 8 * u;
        float rowTop = y;
        float rowH = 0;
        float tx = x;

        if (hasRing) {
            int col = m.ring == 2 ? look.brk : (m.ring == 3 ? pal.green
                    : (m.accentOverride != 0 ? m.accentOverride : look.accent));
            if (look.ringStyle == 0) {
                float d = (wide ? 52 : 44) * u;
                rowH = d;
                if (draw) {
                    float th = d * look.ringThick / 100f;
                    RectF r = new RectF(x, rowTop, x + d, rowTop + d);
                    r.inset(th / 2f, th / 2f);
                    Paint rp = new Paint(Paint.ANTI_ALIAS_FLAG);
                    rp.setStyle(Paint.Style.STROKE);
                    rp.setStrokeWidth(th);
                    rp.setColor(pal.track);
                    cv.drawOval(r, rp);
                    rp.setColor(col);
                    rp.setStrokeCap(Paint.Cap.ROUND);
                    cv.drawArc(r, -90, 360f * Math.max(0.01f, m.frac), false, rp);

                    boolean long_ = m.timerMain.length() >= 5;
                    TextPaint nt = paint(tf[1], d * (long_ ? 0.25f : 0.33f), pal.title);
                    float cy = rowTop + d / 2f;
                    if (!m.timerSub.isEmpty()) {
                        TextPaint st = paint(tf[0], d * 0.17f, pal.sub);
                        cv.drawText(m.timerMain, x + d / 2f - nt.measureText(m.timerMain) / 2f, cy + nt.getTextSize() * 0.12f, nt);
                        cv.drawText(m.timerSub, x + d / 2f - st.measureText(m.timerSub) / 2f, cy + nt.getTextSize() * 0.12f + st.getTextSize() * 1.15f, st);
                    } else {
                        cv.drawText(m.timerMain, x + d / 2f - nt.measureText(m.timerMain) / 2f, cy + nt.getTextSize() * 0.35f, nt);
                    }
                }
                tx = x + d + 10 * u;
            } else {
                TextPaint nt = paint(tf[1], (wide ? 26 : 21) * u, pal.title);
                String main = m.timerMain + (m.timerSub.isEmpty() ? "" : " " + m.timerSub);
                float tw = nt.measureText(main);
                rowH = nt.getTextSize() * 1.15f;
                if (draw) cv.drawText(main, x, rowTop + nt.getTextSize(), nt);
                tx = x + tw + 12 * u;
                if (look.ringStyle == 1) {
                    float bh = Math.max(2f, 5 * u * look.ringThick / 8f);
                    float by = rowTop + rowH + 4 * u;
                    if (draw) {
                        Paint bp = new Paint(Paint.ANTI_ALIAS_FLAG);
                        bp.setColor(pal.track);
                        cv.drawRoundRect(new RectF(x, by, x + w, by + bh), bh / 2, bh / 2, bp);
                        bp.setColor(col);
                        cv.drawRoundRect(new RectF(x, by, x + w * Math.max(0.02f, m.frac), by + bh), bh / 2, bh / 2, bp);
                    }
                    rowH += 4 * u + bh;
                }
            }
        }

        if (hasText) {
            float tw = Math.max(20, x + w - tx);
            TextPaint cp = paint(tf[0], (wide ? 11 : 10) * u, pal.sub);
            TextPaint vp = paint(tf[1], (wide ? 15 : 13) * u, pal.title);
            float ch = m.cap.isEmpty() ? 0 : cp.getTextSize() * 1.2f;
            StaticLayout sl = StaticLayout.Builder.obtain(m.val, 0, m.val.length(), vp, (int) tw)
                    .setMaxLines(wide ? 1 : 2).setEllipsize(TextUtils.TruncateAt.END)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL).build();
            float blockH = ch + sl.getHeight();
            float oy = rowTop + Math.max(0, (Math.max(rowH, blockH) - blockH) / 2f);
            if (hasRing && look.ringStyle == 1) oy = rowTop;
            if (draw) {
                if (ch > 0) cv.drawText(TextUtils.ellipsize(m.cap, cp, tw, TextUtils.TruncateAt.END).toString(), tx, oy + cp.getTextSize(), cp);
                cv.save();
                cv.translate(tx, oy + ch);
                sl.draw(cv);
                cv.restore();
            }
            rowH = Math.max(rowH, blockH);
        }
        return rowTop + rowH - top;
    }

    private static void drawList(Context c, Canvas cv, RectF a, float u, float sc, Model m, Store.Look look,
                                 Pal pal, Typeface[] tf) {
        int n = m.rows.size();
        float pad = 14 * u;
        float x0 = a.left + a.width() * 0.58f;
        float w = a.right - pad - x0;
        float availH = a.height() - 2 * 10 * u;
        float size = Math.min(13 * u * sc, availH / (n * 1.3f));
        size = Math.max(size, 7 * u);
        // самая длинная строка не должна обрезаться: сжимаем шрифт, но не меньше 78%
        float widest = 0;
        TextPaint mp = paint(tf[0], size, 0);
        TextPaint mr = paint(tf[0], size * 0.85f, 0);
        for (Row r : m.rows) {
            String room = look.showRoom && !r.room.isEmpty() ? " (" + r.room + ")" : "";
            widest = Math.max(widest, mp.measureText(r.num + "." + r.name) + mr.measureText(room));
        }
        if (widest > w) size *= Math.max(0.78f, w / widest);
        float lineH = size * 1.3f;
        float y = a.top + (a.height() - lineH * n) / 2f + size;

        for (Row r : m.rows) {
            boolean cur = r.state == 1, up = r.state == 2;
            int hi = look.subjColors && r.color != 0 ? r.color : look.accent;
            int numC = cur ? hi : (r.state == 0 ? pal.dim : pal.sub);
            int nameC = cur ? hi : (r.state == 0 ? pal.dim : pal.text);
            TextPaint np = paint(tf[0], size, numC);
            TextPaint tp = paint(cur || up ? tf[1] : tf[0], size, nameC);
            TextPaint rp = paint(tf[0], size * 0.85f, r.state == 0 ? pal.dim : pal.sub);

            String num = r.num + ".";
            cv.drawText(num, x0, y, np);
            float x = x0 + np.measureText(num);
            String room = look.showRoom && !r.room.isEmpty() ? " (" + r.room + ")" : "";
            float roomW = rp.measureText(room);
            float nameW = Math.max(10, w - (x - x0) - roomW);
            String name = TextUtils.ellipsize(r.name, tp, nameW, TextUtils.TruncateAt.END).toString();
            cv.drawText(name, x, y, tp);
            if (!room.isEmpty()) cv.drawText(room, x + tp.measureText(name), y, rp);
            y += lineH;
        }
    }

    // ---------- картинка для рабочего стола ----------

    /** Готовая картинка виджета размера wDp×hDp (в dp). */
    public static Bitmap render(Context c, int wDp, int hDp, long now) {
        DisplayMetrics dm = c.getResources().getDisplayMetrics();
        float s = dm.density;
        float maxPx = 900f;
        if (wDp * s > maxPx) s = maxPx / wDp;
        if (hDp * s > maxPx) s = maxPx / hDp;
        int w = Math.max(1, Math.round(wDp * s)), h = Math.max(1, Math.round(hDp * s));

        boolean wide = wDp >= WIDE_DP;
        Store.Look look = Store.getLook(c, !wide);
        ZoneId zone = ZoneId.systemDefault();
        Model m = build(c, LocalDate.now(zone), now, look, zone);

        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        RectF a = new RectF(0, 0, w, h);
        drawBackground(c, cv, a, look.radius * s, look, BgImages.category(wDp));
        drawContent(c, cv, a, s, m, look, wide);
        return b;
    }

    /** Когда в следующий раз перерисовать. */
    public static long nextUpdate(Context c, long now) {
        ZoneId zone = ZoneId.systemDefault();
        LocalDate today = LocalDate.now(zone);
        long dayStart = today.atStartOfDay(zone).toInstant().toEpochMilli();
        return Calc.compute(Store.getSchedule(c, today), Store.getBells(c, today), dayStart, now).nextUpdateAt;
    }
}
