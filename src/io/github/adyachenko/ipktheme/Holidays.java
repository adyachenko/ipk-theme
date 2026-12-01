package io.github.adyachenko.ipktheme;

import java.time.LocalDate;
import java.time.MonthDay;

/** Which festive background the calendar asks for on a given day. */
final class Holidays {
    static final String RULES = "Рождество — с 15 по 31 декабря\n"
            + "Новый год — с 1 по 15 января\n"
            + "День святого Валентина — 14 февраля\n"
            + "1 Мая — 1 мая\n"
            + "9 Мая — фон «День образования КНР»\n"
            + "После праздника — последний выбранный обычный фон";

    private static final MonthDay CHRISTMAS_FROM = MonthDay.of(12, 15);
    private static final MonthDay NEW_YEAR_TO = MonthDay.of(1, 15);
    private static final MonthDay VALENTINE = MonthDay.of(2, 14);
    private static final MonthDay LABOUR = MonthDay.of(5, 1);
    private static final MonthDay VICTORY = MonthDay.of(5, 9);

    private Holidays() {
    }

    static int festivalFor(LocalDate day) {
        MonthDay md = MonthDay.from(day);
        if (!md.isBefore(CHRISTMAS_FROM)) {
            return Cluster.FESTIVAL_CHRISTMAS;
        }
        if (!md.isAfter(NEW_YEAR_TO)) {
            return Cluster.FESTIVAL_NEW_YEAR;
        }
        if (md.equals(VALENTINE)) {
            return Cluster.FESTIVAL_VALENTINE;
        }
        if (md.equals(LABOUR)) {
            return Cluster.FESTIVAL_LABOUR;
        }
        if (md.equals(VICTORY)) {
            return Cluster.FESTIVAL_NATIONAL_DAY;
        }
        return Cluster.NO_FESTIVAL;
    }

    static int today() {
        return festivalFor(LocalDate.now());
    }

    /** The first day after {@code from} on which the calendar period changes, or null if it never does. */
    static LocalDate nextChange(LocalDate from) {
        int period = festivalFor(from);
        for (LocalDate d = from.plusDays(1); d.isBefore(from.plusYears(1).plusDays(1)); d = d.plusDays(1)) {
            if (festivalFor(d) != period) {
                return d;
            }
        }
        return null;
    }
}
