package io.github.adyachenko.ipktheme;

import java.time.LocalDate;

/** Plain-JVM checks of the logic that does not need a device: the calendar and the update manifest. */
public final class Checks {
    private static int failed;

    public static void main(String[] args) {
        calendar();
        manifest();
        if (failed > 0) {
            System.out.println(failed + " failed");
            System.exit(1);
        }
        System.out.println("all passed");
    }

    private static void calendar() {
        period("2026-12-14", Cluster.NO_FESTIVAL);
        period("2026-12-15", Cluster.FESTIVAL_CHRISTMAS);
        period("2026-12-31", Cluster.FESTIVAL_CHRISTMAS);
        period("2027-01-01", Cluster.FESTIVAL_NEW_YEAR);
        period("2027-01-15", Cluster.FESTIVAL_NEW_YEAR);
        period("2027-01-16", Cluster.NO_FESTIVAL);
        period("2027-02-14", Cluster.FESTIVAL_VALENTINE);
        period("2027-05-01", Cluster.FESTIVAL_LABOUR);
        period("2027-05-09", Cluster.FESTIVAL_NATIONAL_DAY);
        period("2028-02-29", Cluster.NO_FESTIVAL);
        check("next change after an ordinary day is the first holiday",
                LocalDate.parse("2026-12-15").equals(Holidays.nextChange(LocalDate.parse("2026-12-01"))));
        check("Christmas runs into New Year",
                LocalDate.parse("2027-01-01").equals(Holidays.nextChange(LocalDate.parse("2026-12-20"))));
        check("a one-day holiday ends the next day",
                LocalDate.parse("2027-05-10").equals(Holidays.nextChange(LocalDate.parse("2027-05-09"))));
    }

    private static void period(String day, int expected) {
        int got = Holidays.festivalFor(LocalDate.parse(day));
        check(day + " -> " + expected + " (got " + got + ")", got == expected);
    }

    private static final String URL = UpdateManifest.DOWNLOAD_PREFIX + "v1.4.0/ipktheme-1.4.0.apk";
    private static final String SHA = "637a10e8748527144843d0f4b27245a8beab0514c7b7741c79f07add70d12e05";

    private static void manifest() {
        UpdateManifest m = UpdateManifest.of(1, 5, "1.4.0", URL, 30000, SHA, " notes \n");
        check("a valid manifest is accepted", m.versionCode == 5 && m.notes.equals("notes"));
        check("the file name comes from versionName", m.fileName().equals("ipktheme-1.4.0.apk"));
        rejected("another format", 2, 5, "1.4.0", URL, 30000, SHA);
        rejected("no versionCode", 1, 0, "1.4.0", URL, 30000, SHA);
        rejected("versionName leaving the directory", 1, 5, "../x", URL, 30000, SHA);
        rejected("an APK from elsewhere", 1, 5, "1.4.0", "https://example.com/ipktheme.apk", 30000, SHA);
        rejected("the bare download prefix", 1, 5, "1.4.0", UpdateManifest.DOWNLOAD_PREFIX, 30000, SHA);
        rejected("an empty APK", 1, 5, "1.4.0", URL, 0, SHA);
        rejected("a huge APK", 1, 5, "1.4.0", URL, UpdateManifest.MAX_SIZE + 1, SHA);
        rejected("upper-case sha256", 1, 5, "1.4.0", URL, 30000, SHA.toUpperCase());
        rejected("short sha256", 1, 5, "1.4.0", URL, 30000, SHA.substring(1));
    }

    private static void rejected(String what, long format, long code, String name, String url, long size,
            String sha) {
        try {
            UpdateManifest.of(format, code, name, url, size, sha, "");
            check(what + " is rejected", false);
        } catch (IllegalArgumentException e) {
            check(what + " is rejected", true);
        }
    }

    private static void check(String what, boolean ok) {
        if (!ok) {
            failed++;
            System.out.println("FAIL " + what);
        }
    }
}
