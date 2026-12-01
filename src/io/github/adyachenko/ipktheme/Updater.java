package io.github.adyachenko.ipktheme;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Updates from the GitHub releases of this repository: latest.json ({@link UpdateManifest}), then the APK into
 * files/update/, checked by size and sha256 from the manifest and by package name and versionCode, then
 * "pm install" through su. The app signature guards the APK itself: pm refuses one signed by another key.
 * Checks: a while after the head unit starts (it may install by itself, see {@link Prefs#autoUpdate}), when the
 * screen opens and by the buttons. The state the screen shows lives in {@link Prefs}.
 */
final class Updater {
    private static final String TAG = "IpkTheme";
    /** The alarm a while after boot: the network comes up later than the car service. */
    static final String ACTION_CHECK = "io.github.adyachenko.ipktheme.UPDATE";
    private static final long AFTER_BOOT_MS = 120_000;
    private static final int CONNECT_TIMEOUT_MS = 10_000;
    private static final int READ_TIMEOUT_MS = 20_000;
    private static final int MANIFEST_MAX_BYTES = 64 * 1024;
    private static final long INSTALL_TIMEOUT_SEC = 60;
    private static final String DIR = "update";

    enum Mode {
        /** Look only: the screen opened, "Проверить". */
        CHECK,
        /** After boot: install by itself when the user allows it. */
        AUTO,
        /** "Установить". */
        INSTALL,
    }

    enum Phase { IDLE, CHECKING, DOWNLOADING, INSTALLING }

    private static final Object LOCK = new Object();
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile Phase phase = Phase.IDLE;
    /** Told on the main thread whenever the state changes; set by the screen while it is shown. */
    private static Runnable listener;

    private Updater() {
    }

    static Phase phase() {
        return phase;
    }

    /** Main thread only. */
    static void setListener(Runnable l) {
        listener = l;
    }

    static void runAsync(Context c, Mode mode) {
        Context app = c.getApplicationContext();
        WORK.execute(() -> run(app, mode));
    }

    /** Arms the check a while after boot. */
    static void scheduleAfterBoot(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        Intent i = new Intent(ACTION_CHECK).setClass(c, StartReceiver.class);
        PendingIntent pi = PendingIntent.getBroadcast(c, 1, i, PendingIntent.FLAG_UPDATE_CURRENT);
        am.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + AFTER_BOOT_MS, pi);
    }

    /** One check, and the download and install when the mode allows them. Blocks; one at a time. */
    static void run(Context c, Mode mode) {
        synchronized (LOCK) {
            try {
                step(c, mode);
            } finally {
                setPhase(Phase.IDLE);
            }
        }
    }

    private static void step(Context c, Mode mode) {
        setPhase(Phase.CHECKING);
        String text;
        UpdateManifest m;
        try {
            text = new String(fetch(UpdateManifest.LATEST_URL, MANIFEST_MAX_BYTES), StandardCharsets.UTF_8);
            m = UpdateManifest.parse(text);
        } catch (HttpStatus e) {
            Prefs.setUpdateError(c, "Не удалось проверить обновления: " + e.getMessage());
            return;
        } catch (IOException e) {
            Prefs.setUpdateError(c, "Нет связи с GitHub: " + message(e));
            return;
        } catch (IllegalArgumentException e) {
            Prefs.setUpdateError(c, "Не удалось проверить обновления: " + e.getMessage());
            return;
        }
        Prefs.setUpdateChecked(c, System.currentTimeMillis());
        if (m.versionCode <= installedCode(c)) {
            Prefs.setUpdateAvailable(c, "");
            Prefs.setUpdateError(c, "");
            clean(c, null);
            return;
        }
        Prefs.setUpdateAvailable(c, text);
        Prefs.setUpdateError(c, "");
        if (mode == Mode.CHECK || (mode == Mode.AUTO && !Prefs.autoUpdate(c))) {
            return;
        }

        setPhase(Phase.DOWNLOADING);
        File apk;
        try {
            apk = download(c, m);
        } catch (IOException e) {
            Prefs.setUpdateError(c, "Не удалось скачать обновление: " + message(e));
            return;
        }
        String bad = verify(c, m, apk);
        if (bad != null) {
            apk.delete();
            Prefs.setUpdateError(c, "Обновление не прошло проверку: " + bad);
            return;
        }

        setPhase(Phase.INSTALLING);
        Log.i(TAG, "installing " + m.versionName);
        // -S with stdin: the package manager cannot read the app's own files; root reads it for it. On success
        // the system ends this process to start the new version.
        Root.Result r = Root.run("pm install -r -S " + m.size + " < '" + apk.getPath() + "'", INSTALL_TIMEOUT_SEC);
        if (r.exit == 0 && r.out.contains("Success")) {
            return;
        }
        String out = r.out.trim();
        if (r.exit == Root.TIMED_OUT) {
            out = "pm install не ответил за " + INSTALL_TIMEOUT_SEC + " с";
        } else if (out.isEmpty()) {
            out = "pm install: код " + r.exit;
        }
        Prefs.setUpdateError(c, "Не удалось установить обновление: " + out);
    }

    static long installedCode(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).getLongVersionCode();
        } catch (PackageManager.NameNotFoundException e) {
            return 0;
        }
    }

    static String installedName(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "?";
        }
    }

    /** The APK of {@code m} in files/update/, downloaded unless already there; other files there go. */
    private static File download(Context c, UpdateManifest m) throws IOException {
        File dir = new File(c.getFilesDir(), DIR);
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("нет места для файла");
        }
        File apk = new File(dir, m.fileName());
        clean(c, apk);
        if (apk.length() == m.size && m.sha256.equals(sha256(apk))) {
            return apk;
        }
        File part = new File(dir, m.fileName() + ".part");
        HttpURLConnection conn = open(m.url);
        try (InputStream in = conn.getInputStream(); OutputStream out = new FileOutputStream(part)) {
            byte[] buf = new byte[16 * 1024];
            long total = 0;
            int n;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > m.size) {
                    throw new IOException("файл больше, чем в latest.json");
                }
                out.write(buf, 0, n);
            }
        } finally {
            conn.disconnect();
        }
        if (!part.renameTo(apk)) {
            throw new IOException("не удалось сохранить файл");
        }
        return apk;
    }

    /** Null if the file is the APK the manifest describes, else what is wrong. */
    private static String verify(Context c, UpdateManifest m, File apk) {
        if (apk.length() != m.size) {
            return "размер " + apk.length() + " вместо " + m.size;
        }
        if (!m.sha256.equals(sha256(apk))) {
            return "sha256 не совпадает";
        }
        PackageInfo info = c.getPackageManager().getPackageArchiveInfo(apk.getPath(), 0);
        if (info == null) {
            return "файл не читается как APK";
        }
        if (!c.getPackageName().equals(info.packageName)) {
            return "чужой пакет " + info.packageName;
        }
        if (info.getLongVersionCode() != m.versionCode) {
            return "versionCode " + info.getLongVersionCode() + " вместо " + m.versionCode;
        }
        return null;
    }

    /** Removes everything in files/update/ but {@code keep}. */
    private static void clean(Context c, File keep) {
        File[] files = new File(c.getFilesDir(), DIR).listFiles();
        if (files == null) {
            return;
        }
        for (File f : files) {
            if (!f.equals(keep)) {
                f.delete();
            }
        }
    }

    private static String sha256(File f) {
        try (InputStream in = new FileInputStream(f)) {
            MessageDigest d = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[16 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) {
                d.update(buf, 0, n);
            }
            StringBuilder s = new StringBuilder();
            for (byte b : d.digest()) {
                s.append(String.format(Locale.ROOT, "%02x", b));
            }
            return s.toString();
        } catch (IOException | NoSuchAlgorithmException e) {
            return "";
        }
    }

    private static byte[] fetch(String url, int maxBytes) throws IOException {
        HttpURLConnection conn = open(url);
        try (InputStream in = conn.getInputStream()) {
            byte[] buf = new byte[maxBytes + 1];
            int total = 0;
            int n;
            while (total < buf.length && (n = in.read(buf, total, buf.length - total)) > 0) {
                total += n;
            }
            if (total > maxBytes) {
                throw new IOException("ответ больше " + maxBytes + " байт");
            }
            return Arrays.copyOf(buf, total);
        } finally {
            conn.disconnect();
        }
    }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(CONNECT_TIMEOUT_MS);
        c.setReadTimeout(READ_TIMEOUT_MS);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent", "ipktheme");
        int code = c.getResponseCode();
        if (code != HttpURLConnection.HTTP_OK) {
            c.disconnect();
            throw new HttpStatus(code == HttpURLConnection.HTTP_NOT_FOUND ? "релизов ещё нет" : "GitHub ответил " + code);
        }
        return c;
    }

    /** GitHub answered, but not with the file: unlike other IOExceptions, the network is there. */
    private static final class HttpStatus extends IOException {
        private static final long serialVersionUID = 1L;

        HttpStatus(String message) {
            super(message);
        }
    }

    private static String message(IOException e) {
        String m = e.getMessage();
        return m == null || m.isEmpty() ? e.getClass().getSimpleName() : m;
    }

    private static void setPhase(Phase p) {
        phase = p;
        MAIN.post(() -> {
            if (listener != null) {
                listener.run();
            }
        });
    }
}
