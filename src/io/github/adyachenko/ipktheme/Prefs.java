package io.github.adyachenko.ipktheme;

import android.content.Context;
import android.content.SharedPreferences;

/** The user's choice. */
final class Prefs {
    private static final String FILE = "theme";
    private static final String AUTO = "auto";
    private static final String MANUAL = "manual";
    private static final String EVERYDAY = "everyday";
    private static final String SKIN = "skin";
    private static final String RESTORE = "restore";
    private static final String SHOWN = "shown";
    private static final String CALENDAR_PERIOD = "calendar_period";

    private Prefs() {
    }

    private static SharedPreferences p(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    /** The calendar switches the background on holidays. */
    static boolean auto(Context c) {
        return p(c).getBoolean(AUTO, false);
    }

    static void setAuto(Context c, boolean v) {
        p(c).edit().putBoolean(AUTO, v).apply();
    }

    /** The background picked by hand, everyday or festive; used when {@link #auto} is off. */
    static int manual(Context c) {
        return p(c).getInt(MANUAL, everyday(c));
    }

    static void setManual(Context c, int v) {
        p(c).edit().putInt(MANUAL, v).apply();
    }

    /** The everyday background last picked: the calendar brings it back after a holiday. */
    static int everyday(Context c) {
        return p(c).getInt(EVERYDAY, Cluster.WALLPAPER_DEFAULT);
    }

    static void setEveryday(Context c, int v) {
        p(c).edit().putInt(EVERYDAY, v).apply();
    }

    /** The colour skin, or {@link Cluster#SKIN_UNTOUCHED}. */
    static int skin(Context c) {
        return p(c).getInt(SKIN, Cluster.SKIN_UNTOUCHED);
    }

    static void setSkin(Context c, int v) {
        p(c).edit().putInt(SKIN, v).apply();
    }

    /** Write the choice again every time the head unit starts. */
    static boolean restore(Context c) {
        return p(c).getBoolean(RESTORE, true);
    }

    static void setRestore(Context c, boolean v) {
        p(c).edit().putBoolean(RESTORE, v).apply();
    }

    /** The background last written to the cluster; -1 before the first write. */
    static int shown(Context c) {
        return p(c).getInt(SHOWN, -1);
    }

    static void setShown(Context c, int v) {
        p(c).edit().putInt(SHOWN, v).apply();
    }

    /**
     * The calendar period (a holiday, or {@link Cluster#NO_FESTIVAL}) the calendar last acted on; -1 before it
     * ever did. The calendar changes the background only when today's period differs.
     */
    static int calendarPeriod(Context c) {
        return p(c).getInt(CALENDAR_PERIOD, -1);
    }

    static void setCalendarPeriod(Context c, int v) {
        p(c).edit().putInt(CALENDAR_PERIOD, v).apply();
    }
}
