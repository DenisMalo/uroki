package ru.mylessons.widget;

/** Один урок в расписании. Пустое название — окно «—». */
public final class Lesson {
    public final String name;
    public final String room;

    public Lesson(String name, String room) {
        this.name = name == null ? "" : name.trim();
        this.room = room == null ? "" : room.trim();
    }

    public boolean isEmpty() {
        return name.isEmpty() || name.equals("-") || name.equals("—");
    }

    /** Ключ предмета для сравнения: без учёта регистра, «ё» и лишних пробелов. Кабинет не влияет. */
    public static String key(String n) {
        if (n == null) return "";
        return n.trim().toLowerCase(java.util.Locale.forLanguageTag("ru"))
                .replace('ё', 'е').replaceAll("\\s+", " ");
    }

    public String key() {
        return key(name);
    }

    public String label() {
        String n = isEmpty() ? "—" : name;
        return room.isEmpty() ? n : n + " (" + room + ")";
    }
}
