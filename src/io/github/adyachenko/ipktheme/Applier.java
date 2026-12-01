package io.github.adyachenko.ipktheme;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;

/**
 * Puts the choice on the cluster and keeps the calendar switch scheduled.
 *
 * The calendar only acts when its period changes (an ordinary day turns into a holiday and back): then it shows
 * the festive background, or the everyday one after the holiday. Between the changes whatever the user picked
 * stays, across restarts too.
 */
final class Applier {
    /** The daily alarm that lets the calendar switch the background at midnight. */
    static final String ACTION_DAILY = "io.github.adyachenko.ipktheme.DAILY";
    private static final LocalTime DAILY_AT = LocalTime.of(0, 1);

    private Applier() {
    }

    /** What the calendar shows for a period: the holiday, or the everyday background on an ordinary day. */
    static int calendarWallpaper(Context c, int period) {
        return period == Cluster.NO_FESTIVAL ? Prefs.everyday(c) : period;
    }

    /** Head unit start and midnight: the calendar's change, if there is one, else the choice again. */
    static String apply(Context c) {
        scheduleDaily(c);
        String err;
        if (Prefs.auto(c)) {
            int period = Holidays.today();
            if (period != Prefs.calendarPeriod(c)) {
                err = followCalendar(c, period);
            } else {
                int shown = Prefs.shown(c);
                err = show(c, shown > Cluster.NO_FESTIVAL ? shown : calendarWallpaper(c, period));
            }
        } else {
            int manual = Prefs.manual(c);
            err = show(c, manual > Cluster.NO_FESTIVAL ? manual : Prefs.everyday(c));
        }
        int skin = Prefs.skin(c);
        if (skin != Cluster.SKIN_UNTOUCHED) {
            String skinErr = Cluster.write(c, Cluster.PROP_SKIN, skin);
            if (err == null) {
                err = skinErr;
            }
        }
        return err;
    }

    /**
     * The calendar has just been switched on: a holiday today is shown, an ordinary day keeps what is on the
     * cluster. Off the main thread. Null on success.
     */
    static String startCalendar(Context c) {
        scheduleDaily(c);
        int period = Holidays.today();
        if (period != Cluster.NO_FESTIVAL || Prefs.shown(c) <= Cluster.NO_FESTIVAL) {
            return followCalendar(c, period);
        }
        Prefs.setCalendarPeriod(c, period);
        return null;
    }

    /** Shows what the calendar wants today and remembers the period it acted on. Null on success. */
    static String followCalendar(Context c, int period) {
        String err = show(c, calendarWallpaper(c, period));
        if (err == null) {
            Prefs.setCalendarPeriod(c, period);
        }
        return err;
    }

    /** Writes one background. Off the main thread. Null on success. */
    static String show(Context c, int wallpaper) {
        String err = Cluster.write(c, Cluster.PROP_WALLPAPER, wallpaper);
        if (err == null) {
            Prefs.setShown(c, wallpaper);
        }
        return err;
    }

    /** Arms the midnight alarm while the calendar is on, cancels it otherwise. */
    static void scheduleDaily(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        Intent i = new Intent(ACTION_DAILY).setClass(c, StartReceiver.class);
        PendingIntent pi = PendingIntent.getBroadcast(c, 0, i, PendingIntent.FLAG_UPDATE_CURRENT);
        if (!Prefs.auto(c)) {
            am.cancel(pi);
            return;
        }
        long at = LocalDate.now().plusDays(1).atTime(DAILY_AT).atZone(ZoneId.systemDefault())
                .toInstant().toEpochMilli();
        am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
    }
}
