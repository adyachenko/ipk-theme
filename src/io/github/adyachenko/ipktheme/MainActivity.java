package io.github.adyachenko.ipktheme;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * One screen for the 1920x720 head unit: the list of festive backgrounds on the left (a tap shows it on the
 * cluster at once), the calendar, the restore-on-start switch and the colour skin on the right.
 */
public final class MainActivity extends Activity {
    private static final int BG = Color.rgb(0x12, 0x17, 0x1f);
    private static final int CARD = Color.rgb(0x1e, 0x26, 0x33);
    private static final int ACCENT = Color.rgb(0xe8, 0xc6, 0x6a);
    private static final int TEXT = Color.rgb(0xec, 0xee, 0xf2);
    private static final int MUTED = Color.rgb(0x9a, 0xa3, 0xb2);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMMM", new Locale("ru"));
    private static final DateTimeFormatter CHECKED = DateTimeFormatter.ofPattern("d MMMM HH:mm", new Locale("ru"));
    /** Opening the screen checks for updates when the last answer is older than this. */
    private static final long RECHECK_MS = 3600_000L;

    /** One root call at a time, in the order of the taps. */
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    private LinearLayout festivalList;
    private LinearLayout skinRow;
    private TextView status;
    private Button backToCalendar;
    private TextView updateStatus;
    private Button checkButton;
    private Button installButton;
    private boolean busy;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setBackgroundColor(BG);
        int pad = dp(24);
        root.setPadding(pad, pad, pad, pad);

        ScrollView left = new ScrollView(this);
        festivalList = new LinearLayout(this);
        festivalList.setOrientation(LinearLayout.VERTICAL);
        left.addView(festivalList);
        root.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        ScrollView rightScroll = new ScrollView(this);
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setPadding(dp(32), 0, 0, 0);
        rightScroll.addView(right);
        root.addView(rightScroll, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        festivalList.addView(heading("Фон приборки"));
        festivalList.addView(hint("Нажмите, чтобы сразу показать фон на приборке"));
        for (Cluster.Item item : Cluster.EVERYDAY) {
            festivalList.addView(wallpaperButton(item));
        }
        festivalList.addView(heading("Праздничные"));
        for (Cluster.Item item : Cluster.FESTIVALS) {
            festivalList.addView(wallpaperButton(item));
        }

        right.addView(heading("Автоматически"));
        Switch auto = toggle("По календарю", Prefs.auto(this));
        auto.setOnCheckedChangeListener((v, on) -> {
            Prefs.setAuto(this, on);
            if (!on) {
                int shown = Prefs.shown(this);
                Prefs.setManual(this, shown > Cluster.NO_FESTIVAL ? shown : Prefs.everyday(this));
            }
            run(on ? "Включаем календарь…" : null, () -> on ? Applier.startCalendar(this) : scheduleOnly());
        });
        right.addView(auto);
        right.addView(hint(Holidays.RULES));
        backToCalendar = button("Вернуть по календарю", false);
        backToCalendar.setOnClickListener(v -> run("Возвращаем фон по календарю…",
                () -> Applier.followCalendar(this, Holidays.today())));
        right.addView(backToCalendar, wide());

        Switch restore = toggle("Восстанавливать при включении магнитолы", Prefs.restore(this));
        restore.setOnCheckedChangeListener((v, on) -> Prefs.setRestore(this, on));
        right.addView(restore);

        right.addView(heading("Цвет приборки"));
        skinRow = new LinearLayout(this);
        skinRow.setOrientation(LinearLayout.HORIZONTAL);
        for (Cluster.Item item : Cluster.SKINS) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(64), 1f);
            lp.rightMargin = dp(8);
            skinRow.addView(skinButton(item), lp);
        }
        right.addView(skinRow);

        status = new TextView(this);
        status.setTextColor(MUTED);
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        status.setPadding(0, dp(24), 0, 0);
        right.addView(status);

        right.addView(heading("Обновления"));
        updateStatus = hint("");
        right.addView(updateStatus);
        LinearLayout updateRow = new LinearLayout(this);
        updateRow.setOrientation(LinearLayout.HORIZONTAL);
        checkButton = button("Проверить", false);
        checkButton.setGravity(Gravity.CENTER);
        checkButton.setOnClickListener(v -> Updater.runAsync(this, Updater.Mode.CHECK));
        installButton = button("Установить", true);
        installButton.setGravity(Gravity.CENTER);
        installButton.setOnClickListener(v -> Updater.runAsync(this, Updater.Mode.INSTALL));
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, dp(64), 1f);
        half.rightMargin = dp(8);
        updateRow.addView(checkButton, half);
        updateRow.addView(installButton, new LinearLayout.LayoutParams(0, dp(64), 1f));
        right.addView(updateRow);
        Switch autoUpdate = toggle("Ставить обновления автоматически", Prefs.autoUpdate(this));
        autoUpdate.setOnCheckedChangeListener((v, on) -> Prefs.setAutoUpdate(this, on));
        right.addView(autoUpdate);

        setContentView(root);
        refresh(null);
    }

    @Override
    protected void onResume() {
        super.onResume();
        Updater.setListener(this::refreshUpdates);
        refreshUpdates();
        if (Updater.phase() == Updater.Phase.IDLE
                && System.currentTimeMillis() - Prefs.updateChecked(this) > RECHECK_MS) {
            Updater.runAsync(this, Updater.Mode.CHECK);
        }
    }

    @Override
    protected void onPause() {
        Updater.setListener(null);
        super.onPause();
    }

    private void refreshUpdates() {
        Updater.Phase phase = Updater.phase();
        UpdateManifest available = null;
        String raw = Prefs.updateAvailable(this);
        if (!raw.isEmpty()) {
            try {
                available = UpdateManifest.parse(raw);
            } catch (IllegalArgumentException e) {
                available = null;
            }
            // Saved before this version was installed over the one that found it: nothing to offer any more.
            if (available != null && available.versionCode <= Updater.installedCode(this)) {
                available = null;
            }
        }
        StringBuilder s = new StringBuilder("Версия приложения ").append(Updater.installedName(this)).append("\n");
        if (phase == Updater.Phase.CHECKING) {
            s.append("Проверяем…");
        } else if (phase == Updater.Phase.DOWNLOADING) {
            s.append("Скачиваем…");
        } else if (phase == Updater.Phase.INSTALLING) {
            s.append("Устанавливаем…");
        } else if (available != null) {
            s.append("Доступна версия ").append(available.versionName);
            if (!available.notes.isEmpty()) {
                s.append("\nЧто нового:\n").append(available.notes);
            }
        } else if (Prefs.updateChecked(this) > 0) {
            s.append("Установлена последняя версия, проверено ").append(Instant.ofEpochMilli(Prefs.updateChecked(this))
                    .atZone(ZoneId.systemDefault()).format(CHECKED));
        } else {
            s.append("Ещё не проверялось");
        }
        String err = Prefs.updateError(this);
        if (phase == Updater.Phase.IDLE && !err.isEmpty()) {
            s.append("\n").append(err);
        }
        updateStatus.setText(s);
        checkButton.setEnabled(phase == Updater.Phase.IDLE);
        installButton.setVisibility(available != null ? View.VISIBLE : View.GONE);
        installButton.setEnabled(phase == Updater.Phase.IDLE);
    }

    @Override
    protected void onDestroy() {
        worker.shutdown();
        super.onDestroy();
    }

    /**
     * Shows the background and keeps it: with the calendar off it is the choice, with it on it stays until the
     * calendar's next change. An everyday background is also the one the calendar brings back after a holiday.
     */
    private View wallpaperButton(Cluster.Item item) {
        Button b = button(item.name, false);
        b.setTag(item.value);
        b.setOnClickListener(v -> {
            if (Cluster.isEveryday(item.value)) {
                Prefs.setEveryday(this, item.value);
            }
            if (!Prefs.auto(this)) {
                Prefs.setManual(this, item.value);
            }
            run("Показываем «" + item.name + "»…", () -> Applier.show(this, item.value));
        });
        LinearLayout.LayoutParams lp = wide();
        lp.topMargin = dp(8);
        b.setLayoutParams(lp);
        return b;
    }

    private View skinButton(Cluster.Item item) {
        Button b = button(item.name, false);
        b.setTag(item.value);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(4), 0, dp(4), 0);
        b.setOnClickListener(v -> {
            Prefs.setSkin(this, item.value);
            if (item.value == Cluster.SKIN_UNTOUCHED) {
                refresh(null);
                return;
            }
            run("Меняем цвет на «" + item.name + "»…",
                    () -> Cluster.write(this, Cluster.PROP_SKIN, item.value));
        });
        return b;
    }

    /** Runs one root call off the main thread, then shows the outcome. */
    private void run(String progress, Call call) {
        if (progress != null) {
            busy = true;
            refresh(progress);
        }
        worker.execute(() -> {
            String err = call.run();
            main.post(() -> {
                busy = false;
                refresh(err == null ? null : "Не получилось: " + err);
            });
        });
    }

    private String scheduleOnly() {
        Applier.scheduleDaily(this);
        return null;
    }

    private interface Call {
        String run();
    }

    private void refresh(String message) {
        boolean auto = Prefs.auto(this);
        int shown = Prefs.shown(this);
        LocalDate today = LocalDate.now();
        int period = Holidays.festivalFor(today);
        int calendar = Applier.calendarWallpaper(this, period);
        for (int i = 0; i < festivalList.getChildCount(); i++) {
            View v = festivalList.getChildAt(i);
            if (v instanceof Button) {
                int value = (Integer) v.getTag();
                style((Button) v, value == shown);
                v.setEnabled(!busy);
            }
        }
        int skin = Prefs.skin(this);
        for (int i = 0; i < skinRow.getChildCount(); i++) {
            Button b = (Button) skinRow.getChildAt(i);
            style(b, (Integer) b.getTag() == skin);
            b.setEnabled(!busy);
        }
        backToCalendar.setVisibility(auto && shown != calendar ? View.VISIBLE : View.GONE);
        backToCalendar.setEnabled(!busy);

        StringBuilder s = new StringBuilder();
        if (message != null) {
            s.append(message).append("\n\n");
        }
        // shown is 0 when an older build wrote "no request": what the cluster shows is then unknown.
        s.append("На приборке: ").append(shown <= Cluster.NO_FESTIVAL
                ? "неизвестно, выберите фон" : Cluster.wallpaperName(shown));
        s.append("\nОбычный фон: ").append(Cluster.wallpaperName(Prefs.everyday(this)));
        if (auto) {
            s.append("\nПо календарю сегодня: ").append(period == Cluster.NO_FESTIVAL
                    ? "обычный день" : Cluster.wallpaperName(period));
            LocalDate next = Holidays.nextChange(today);
            if (next != null) {
                int nextPeriod = Holidays.festivalFor(next);
                s.append("\nДальше: ").append(next.format(DAY)).append(" — ")
                        .append(nextPeriod == Cluster.NO_FESTIVAL ? "обычный фон ("
                                + Cluster.wallpaperName(Prefs.everyday(this)) + ")"
                                : Cluster.wallpaperName(nextPeriod));
            }
        }
        status.setText(s);
    }

    private TextView heading(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(TEXT);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, dp(16), 0, dp(4));
        return t;
    }

    private TextView hint(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(MUTED);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        t.setPadding(0, 0, 0, dp(8));
        return t;
    }

    private Switch toggle(String text, boolean on) {
        Switch s = new Switch(this);
        s.setText(text);
        s.setTextColor(TEXT);
        s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        s.setChecked(on);
        s.setMinHeight(dp(64));
        return s;
    }

    private Button button(String text, boolean selected) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        b.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        b.setPadding(dp(20), 0, dp(20), 0);
        b.setMinHeight(dp(64));
        style(b, selected);
        return b;
    }

    private void style(Button b, boolean selected) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(12));
        bg.setColor(selected ? ACCENT : CARD);
        b.setBackground(bg);
        b.setTextColor(selected ? BG : TEXT);
    }

    private LinearLayout.LayoutParams wide() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(64));
    }

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics()));
    }
}
