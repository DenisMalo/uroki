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

    public String label() {
        String n = isEmpty() ? "—" : name;
        return room.isEmpty() ? n : n + " (" + room + ")";
    }
}
