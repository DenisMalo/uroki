package ru.mylessons.widget;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Разбирает расписание, вставленное текстом (например, скопированное с фото
 * через Google Lens). Понимает строки вида «1. Алгебра 31», «Англ (10)»,
 * «8:00-8:40 Физика каб. 12», «—», а также одну строку через запятую.
 */
public final class Parser {
    private static final Locale RU = Locale.forLanguageTag("ru");
    private static final Pattern TIME = Pattern.compile(
            "\\d{1,2}[:.]\\d{2}(\\s*[-–—]\\s*\\d{1,2}[:.]\\d{2})?");
    private static final Pattern NUM_PREFIX = Pattern.compile("^\\d{1,2}\\s*[.)\\-:]*\\s*");
    private static final Pattern PAREN = Pattern.compile("\\(([^)]*)\\)");
    private static final Pattern KAB = Pattern.compile(
            "(?iu)ка[бв]\\.?\\s*([\\p{L}\\d/\\-]+)");
    private static final Pattern TRAIL_ROOM = Pattern.compile("\\s(\\d{1,4}\\p{L}?|с/з|c/з)$");
    private static final String[] SKIP = {
            "понедельн", "вторник", "среда", "четверг", "пятниц", "суббот",
            "воскрес", "расписание", "урок"
    };

    private Parser() {}

    public static List<Lesson> parse(String text, Map<String, String> known) {
        List<Lesson> out = new ArrayList<>();
        if (text == null) return out;

        String[] lines = text.split("[\\n;]+");
        if (lines.length == 1 && text.contains(",")) lines = text.split(",");

        for (String raw : lines) {
            String s = raw.trim();
            if (s.isEmpty()) continue;

            s = TIME.matcher(s).replaceAll(" ").trim();
            s = NUM_PREFIX.matcher(s).replaceFirst("").trim();

            String room = "";
            Matcher m = PAREN.matcher(s);
            if (m.find()) {
                room = m.group(1).trim();
                s = (s.substring(0, m.start()) + " " + s.substring(m.end())).trim();
            } else {
                m = KAB.matcher(s);
                if (m.find()) {
                    room = m.group(1).trim();
                    s = (s.substring(0, m.start()) + " " + s.substring(m.end())).trim();
                } else {
                    m = TRAIL_ROOM.matcher(s);
                    if (m.find()) {
                        room = m.group(1);
                        s = s.substring(0, m.start()).trim();
                    }
                }
            }
            s = s.replaceAll("^[\\s,.:\\-]+|[\\s,:\\-]+$", "");

            String low = norm(s);
            if (low.isEmpty() || low.equals("окно")) {
                out.add(new Lesson("", room));
                continue;
            }
            if (isHeader(low)) continue;

            String match = findKnown(low, known);
            if (match != null) {
                if (room.isEmpty()) room = known.get(match);
                out.add(new Lesson(match, room));
            } else {
                out.add(new Lesson(s, room));
            }
        }
        // убираем окна в самом конце
        while (!out.isEmpty() && out.get(out.size() - 1).isEmpty()) out.remove(out.size() - 1);
        return out;
    }

    private static boolean isHeader(String low) {
        for (String h : SKIP) {
            if (low.startsWith(h) && low.length() <= h.length() + 6) return true;
        }
        return false;
    }

    private static String findKnown(String low, Map<String, String> known) {
        if (known == null) return null;
        for (String k : known.keySet()) {
            if (norm(k).equals(low)) return k;
        }
        // иначе — предмет с самым длинным общим началом (минимум 3 буквы)
        String best = null;
        int bestLen = 2;
        for (String k : known.keySet()) {
            String kl = norm(k);
            int n = 0;
            while (n < kl.length() && n < low.length() && kl.charAt(n) == low.charAt(n)) n++;
            if (n > bestLen) {
                bestLen = n;
                best = k;
            }
        }
        if (best != null) return best;
        return null;
    }

    static String norm(String s) {
        return s.toLowerCase(RU).replace('ё', 'е').replaceAll("[^а-яa-z]", "");
    }
}
