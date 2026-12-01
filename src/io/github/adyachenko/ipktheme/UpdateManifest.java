package io.github.adyachenko.ipktheme;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * latest.json of the newest GitHub release (tools/release.sh writes it): which version, where its APK is, and how
 * to check it. Accepted only as below; anything else is an error and no update.
 */
final class UpdateManifest {
    static final String REPO = "https://github.com/adyachenko/ipk-theme";
    /** The asset of the release marked latest; GitHub redirects to it. */
    static final String LATEST_URL = REPO + "/releases/latest/download/latest.json";
    /** Every APK url starts with this: assets of this repository's releases only. */
    static final String DOWNLOAD_PREFIX = REPO + "/releases/download/";
    static final int FORMAT = 1;
    static final long MAX_SIZE = 16L * 1024 * 1024;

    final long versionCode;
    final String versionName;
    final String url;
    final long size;
    /** 64 hex digits, lower case. */
    final String sha256;
    /** "Что нового": plain text, lines split by \n; "" without it. */
    final String notes;

    UpdateManifest(long versionCode, String versionName, String url, long size, String sha256, String notes) {
        this.versionCode = versionCode;
        this.versionName = versionName;
        this.url = url;
        this.size = size;
        this.sha256 = sha256;
        this.notes = notes;
    }

    /** The manifest, or IllegalArgumentException saying in Russian what is wrong (the screen shows it). */
    static UpdateManifest parse(String text) {
        JSONObject o;
        try {
            o = new JSONObject(text);
        } catch (JSONException e) {
            throw new IllegalArgumentException("latest.json не читается");
        }
        return of(o.optLong("format"), o.optLong("versionCode"), o.optString("versionName"), o.optString("url"),
                o.optLong("size"), o.optString("sha256"), o.optString("notes"));
    }

    static UpdateManifest of(long format, long code, String name, String url, long size, String sha, String notes) {
        if (format != FORMAT) {
            throw new IllegalArgumentException("latest.json формата " + format + ", приложение понимает " + FORMAT);
        }
        if (code <= 0) {
            throw new IllegalArgumentException("в latest.json нет versionCode");
        }
        // Part of a file name in files/update/: nothing that leaves the directory.
        if (name == null || !name.matches("[0-9A-Za-z][0-9A-Za-z._-]{0,39}")) {
            throw new IllegalArgumentException("в latest.json неверный versionName");
        }
        if (url == null || !url.startsWith(DOWNLOAD_PREFIX) || url.length() == DOWNLOAD_PREFIX.length()) {
            throw new IllegalArgumentException("APK в latest.json не из релизов ipk-theme");
        }
        if (size < 1 || size > MAX_SIZE) {
            throw new IllegalArgumentException("в latest.json неверный размер APK: " + size);
        }
        if (sha == null || !sha.matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException("в latest.json неверный sha256");
        }
        return new UpdateManifest(code, name, url, size, sha, notes == null ? "" : notes.trim());
    }

    /** The APK in files/update/. */
    String fileName() {
        return "ipktheme-" + versionName + ".apk";
    }
}
