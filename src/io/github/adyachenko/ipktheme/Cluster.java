package io.github.adyachenko.ipktheme;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;

/**
 * What the head unit can tell the instrument cluster, and the root call that does it.
 * The values are VHAL vendor properties of the ECARX head unit (AdaptAPI DisplayModule).
 */
final class Cluster {
    /**
     * INFO_ID_WALLPAPER_STYLE: the cluster background, one byte, write-only. 1-3 are the everyday backgrounds,
     * 4-12 the festive ones; 0 is "no request" and leaves the cluster as it is.
     */
    static final int PROP_WALLPAPER = 0x28700256;
    /** INFO_ID_IPKSKIN_SKIN_MODE: the colour skin, one byte. */
    static final int PROP_SKIN = 0x287000b3;

    static final class Item {
        final int value;
        final String name;

        Item(int value, String name) {
            this.value = value;
            this.name = name;
        }
    }

    /** The background the cluster shows out of the box. */
    static final int WALLPAPER_DEFAULT = 1;
    /** What the calendar returns on an ordinary day: the everyday background picked by the user. */
    static final int NO_FESTIVAL = 0;
    static final int FESTIVAL_NEW_YEAR = 4;
    static final int FESTIVAL_VALENTINE = 6;
    static final int FESTIVAL_LABOUR = 7;
    static final int FESTIVAL_NATIONAL_DAY = 0xb;
    static final int FESTIVAL_CHRISTMAS = 0xc;

    static final Item[] EVERYDAY = {
        new Item(WALLPAPER_DEFAULT, "Горы"),
        new Item(2, "Лес"),
        new Item(3, "Маяк"),
    };

    static final Item[] FESTIVALS = {
        new Item(FESTIVAL_NEW_YEAR, "Новый год"),
        new Item(FESTIVAL_CHRISTMAS, "Рождество"),
        new Item(FESTIVAL_VALENTINE, "День святого Валентина"),
        new Item(FESTIVAL_LABOUR, "1 Мая"),
        new Item(5, "Китайский Новый год"),
        new Item(8, "Праздник драконьих лодок"),
        new Item(9, "Циси"),
        new Item(0xa, "Праздник середины осени"),
        new Item(FESTIVAL_NATIONAL_DAY, "День образования КНР"),
    };

    /** -1 in the preferences: the app leaves the skin alone. */
    static final int SKIN_UNTOUCHED = -1;

    static final Item[] SKINS = {
        new Item(SKIN_UNTOUCHED, "Не менять"),
        new Item(0, "Синий"),
        new Item(1, "Красный"),
        new Item(2, "Золотой"),
    };

    static boolean isEveryday(int wallpaper) {
        for (Item i : EVERYDAY) {
            if (i.value == wallpaper) {
                return true;
            }
        }
        return false;
    }

    static String wallpaperName(int value) {
        for (Item[] list : new Item[][] {EVERYDAY, FESTIVALS}) {
            for (Item i : list) {
                if (i.value == value) {
                    return i.name;
                }
            }
        }
        return String.format(Locale.ROOT, "фон %d", value);
    }

    private Cluster() {
    }

    /**
     * Writes one byte to a VHAL property: su runs this APK's {@link VProp} under app_process, because
     * the car property service only lets privileged callers write vendor properties.
     * Blocks for a second or two; call it off the main thread. Returns null on success, else the error.
     */
    static String write(Context context, int prop, int value) {
        String apk = context.getApplicationInfo().sourceDir;
        String cmd = String.format(Locale.ROOT,
                "CLASSPATH=%s app_process /system/bin %s set 0x%x %d",
                apk, VProp.class.getName(), prop, value);
        try {
            Process p = new ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start();
            p.getOutputStream().close();
            String out = read(p.getInputStream());
            int code = p.waitFor();
            if (code == 0 && out.contains(VProp.OK)) {
                return null;
            }
            return out.isEmpty() ? "su завершился с кодом " + code : out.trim();
        } catch (IOException e) {
            return "нет su: " + e.getMessage();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "прервано";
        }
    }

    private static String read(InputStream in) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] chunk = new byte[4096];
        int n;
        while ((n = in.read(chunk)) > 0) {
            buf.write(chunk, 0, n);
        }
        return buf.toString("UTF-8");
    }
}
