package uz.dayleft;

import android.app.Activity;
import android.app.WallpaperManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.AssetFileDescriptor;
import android.graphics.Color;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.time.ZonedDateTime;

public class MainActivity extends Activity {
    private static final int REQ_VIDEO = 1;
    private static final int REQ_PERM = 2;

    private SharedPreferences sp;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            updateInfo();
            handler.postDelayed(this, 100);
        }
    };

    private TextView bigInfo, allInfo, status;
    private final Button[] scopeBtns = new Button[3];
    private final Button[] unitBtns = new Button[5];
    private Button btnBuiltin, btnPick, btnVideo, btnRings, btnMute;
    private String localError; // error found while checking a video in the activity

    private final SharedPreferences.OnSharedPreferenceChangeListener prefListener =
            (prefs, key) -> { if (Prefs.KEY_ERROR.equals(key)) runOnUiThread(this::refresh); };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        sp = Prefs.get(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(36), dp(18), dp(24));
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.BLACK);
        scroll.addView(root);
        setContentView(scroll);

        root.addView(title("DayLeft"));

        root.addView(button("Установить как обои (экран + блокировка)", v -> setWallpaper()));
        status = text(13, 0xFF9AA0A6);
        root.addView(status);

        root.addView(label("Источник видео"));
        btnBuiltin = button("Встроенное", v -> {
            sp.edit().putString(Prefs.KEY_SOURCE, Prefs.SRC_BUILTIN).putString(Prefs.KEY_MODE, Prefs.MODE_VIDEO)
                    .remove(Prefs.KEY_ERROR).apply();
            localError = null;
            checkBuiltin();
            refresh();
        });
        btnPick = button("Своё видео…", v -> pickVideo());
        root.addView(row(btnBuiltin, btnPick));

        root.addView(label("Режим обоев"));
        btnVideo = button("Видео", v -> { sp.edit().putString(Prefs.KEY_MODE, Prefs.MODE_VIDEO).apply(); refresh(); });
        btnRings = button("Кольца", v -> { sp.edit().putString(Prefs.KEY_MODE, Prefs.MODE_RINGS).apply(); refresh(); });
        root.addView(row(btnVideo, btnRings));

        btnMute = button("", v -> {
            sp.edit().putBoolean(Prefs.KEY_MUTE, !sp.getBoolean(Prefs.KEY_MUTE, true)).apply();
            refresh();
        });
        root.addView(btnMute);

        root.addView(label("Точное время — период"));
        Button[] sr = new Button[3];
        for (int i = 0; i < 3; i++) {
            final int s = i;
            scopeBtns[i] = button(TimeInfo.SCOPES[i], v -> { sp.edit().putInt(Prefs.KEY_SCOPE, s).apply(); refresh(); });
            sr[i] = scopeBtns[i];
        }
        root.addView(row(sr));

        root.addView(label("Точное время — единицы"));
        Button[] ur = new Button[5];
        for (int i = 0; i < 5; i++) {
            final int u = i;
            unitBtns[i] = button(TimeInfo.UNITS[i], v -> { sp.edit().putInt(Prefs.KEY_UNIT, u).apply(); refresh(); });
            unitBtns[i].setTextSize(11);
            ur[i] = unitBtns[i];
        }
        root.addView(row(ur));

        bigInfo = text(22, Color.WHITE);
        bigInfo.setPadding(0, dp(18), 0, dp(10));
        root.addView(bigInfo);
        allInfo = text(14, 0xFFB5BAC0);
        root.addView(allInfo);

        root.addView(label("В режиме «Кольца» нажатие по обоям переключает единицы времени."));
        refresh();
    }

    @Override protected void onResume() {
        super.onResume();
        sp.registerOnSharedPreferenceChangeListener(prefListener);
        handler.post(tick);
        refresh();
    }
    @Override protected void onPause() {
        super.onPause();
        sp.unregisterOnSharedPreferenceChangeListener(prefListener);
        handler.removeCallbacks(tick);
    }

    // ---- permissions ----
    private String videoPermission() {
        return Build.VERSION.SDK_INT >= 33
                ? android.Manifest.permission.READ_MEDIA_VIDEO
                : android.Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    private boolean hasVideoPermission() {
        return checkSelfPermission(videoPermission()) == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] results) {
        super.onRequestPermissionsResult(req, perms, results);
        if (req == REQ_PERM) {
            if (results.length == 0 || results[0] != PackageManager.PERMISSION_GRANTED) {
                toast("Нет разрешения на чтение видео — выбор через системный проводник всё равно возможен");
            }
            launchPicker(); // ACTION_OPEN_DOCUMENT works even without the runtime permission
        }
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    // ---- video checks: try to open it with MediaPlayer and show the real reason on failure ----
    private interface Check { void done(String errorOrNull); }

    private void checkVideo(AssetFileDescriptor afd, ParcelFileDescriptor pfd, Uri uri, Check cb) {
        final MediaPlayer mp = new MediaPlayer();
        final boolean[] finished = {false};
        final Runnable finish = () -> { try { mp.release(); } catch (Exception ignored) { } };
        try {
            if (afd != null) {
                mp.setDataSource(afd.getFileDescriptor(), afd.getStartOffset(), afd.getLength());
            } else {
                mp.setDataSource(pfd.getFileDescriptor());
            }
            mp.setOnPreparedListener(p -> {
                if (finished[0]) return;
                finished[0] = true;
                finish.run();
                closeQuietly(afd, pfd);
                cb.done(null);
            });
            mp.setOnErrorListener((p, what, extra) -> {
                if (!finished[0]) {
                    finished[0] = true;
                    finish.run();
                    closeQuietly(afd, pfd);
                    cb.done(MediaErrors.describe(what, extra));
                }
                return true;
            });
            mp.prepareAsync();
        } catch (Exception e) {
            if (!finished[0]) {
                finished[0] = true;
                finish.run();
                closeQuietly(afd, pfd);
                cb.done(MediaErrors.describe(e));
            }
        }
    }

    private static void closeQuietly(AssetFileDescriptor afd, ParcelFileDescriptor pfd) {
        try { if (afd != null) afd.close(); } catch (Exception ignored) { }
        try { if (pfd != null) pfd.close(); } catch (Exception ignored) { }
    }

    private void checkBuiltin() {
        try {
            checkVideo(getResources().openRawResourceFd(R.raw.ouroboros), null, null, err -> {
                localError = err == null ? null : "Встроенное видео не открывается: " + err;
                if (err != null) toast(localError);
                refresh();
            });
        } catch (Exception e) {
            localError = "Встроенное видео не открывается: " + MediaErrors.describe(e);
            toast(localError);
            refresh();
        }
    }

    private void checkCustom(Uri u) {
        ParcelFileDescriptor pfd;
        try {
            pfd = getContentResolver().openFileDescriptor(u, "r");
            if (pfd == null) throw new java.io.FileNotFoundException("провайдер вернул пустой дескриптор");
        } catch (Exception e) {
            onCustomChecked(u, MediaErrors.describe(e));
            return;
        }
        checkVideo(null, pfd, u, err -> onCustomChecked(u, err));
    }

    private void onCustomChecked(Uri u, String err) {
        if (err != null) {
            localError = "Не удалось открыть выбранное видео: " + err;
            toast(localError);
            refresh();
            return;
        }
        localError = null;
        sp.edit().putString(Prefs.KEY_URI, u.toString())
                .putString(Prefs.KEY_SOURCE, Prefs.SRC_CUSTOM)
                .putString(Prefs.KEY_MODE, Prefs.MODE_VIDEO)
                .remove(Prefs.KEY_ERROR).apply();
        refresh();
    }

    private void setWallpaper() {
        Intent i = new Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
                .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
                        new ComponentName(this, DayLeftWallpaperService.class));
        try {
            startActivity(i);
        } catch (ActivityNotFoundException e) {
            startActivity(new Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER));
        }
    }

    private void pickVideo() {
        if (!hasVideoPermission()) {
            requestPermissions(new String[]{videoPermission()}, REQ_PERM);
        } else {
            launchPicker();
        }
    }

    private void launchPicker() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("video/*")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(i, REQ_VIDEO);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_VIDEO && res == RESULT_OK && data != null && data.getData() != null) {
            Uri u = data.getData();
            try {
                // Persistent access so the WallpaperService can still read the URI later.
                getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception e) {
                localError = "Не удалось получить постоянный доступ к видео: " + MediaErrors.describe(e)
                        + "\nВыберите файл через «Файлы»/«Документы», а не через Галерею.";
                toast(localError);
                refresh();
                return;
            }
            checkCustom(u);
        }
    }

    private void refresh() {
        boolean video = Prefs.MODE_VIDEO.equals(sp.getString(Prefs.KEY_MODE, Prefs.MODE_VIDEO));
        boolean custom = Prefs.SRC_CUSTOM.equals(sp.getString(Prefs.KEY_SOURCE, Prefs.SRC_BUILTIN));
        boolean mute = sp.getBoolean(Prefs.KEY_MUTE, true);
        int scope = sp.getInt(Prefs.KEY_SCOPE, TimeInfo.DAY);
        int unit = sp.getInt(Prefs.KEY_UNIT, TimeInfo.U_EXACT);

        select(btnBuiltin, !custom);
        select(btnPick, custom);
        select(btnVideo, video);
        select(btnRings, !video);
        btnMute.setText(mute ? "Звук видео: выключен" : "Звук видео: включён");
        for (int i = 0; i < 3; i++) select(scopeBtns[i], i == scope);
        for (int i = 0; i < 5; i++) select(unitBtns[i], i == unit);
        String err = localError != null ? localError : sp.getString(Prefs.KEY_ERROR, null);
        String now = "Сейчас: " + (video ? (custom ? "ваше видео" : "встроенное видео") : "кольца прогресса");
        status.setText(err == null ? now : now + "\n⚠ " + err);
        status.setTextColor(err == null ? 0xFF9AA0A6 : 0xFFFF8A80);
        updateInfo();
    }

    private void updateInfo() {
        ZonedDateTime now = ZonedDateTime.now();
        int scope = sp.getInt(Prefs.KEY_SCOPE, TimeInfo.DAY);
        int unit = sp.getInt(Prefs.KEY_UNIT, TimeInfo.U_EXACT);
        bigInfo.setText(TimeInfo.SCOPES[scope] + ": осталось\n"
                + TimeInfo.remaining(scope, unit, now) + "\nПрошло "
                + TimeInfo.percent(TimeInfo.fraction(scope, now), 5));
        StringBuilder sb = new StringBuilder();
        for (int s = 0; s < 3; s++) {
            sb.append(TimeInfo.SCOPES[s]).append(": ")
              .append(TimeInfo.percent(TimeInfo.fraction(s, now), 3)).append("  ·  ")
              .append(TimeInfo.remaining(s, unit, now)).append('\n');
        }
        allInfo.setText(sb.toString().trim());
    }

    // ---- tiny UI helpers ----
    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private TextView text(int sp, int color) {
        TextView t = new TextView(this);
        t.setTextSize(sp);
        t.setTextColor(color);
        return t;
    }

    private TextView title(String s) {
        TextView t = text(28, Color.WHITE);
        t.setPadding(0, 0, 0, dp(12));
        t.setText(s);
        return t;
    }

    private TextView label(String s) {
        TextView t = text(13, 0xFF9AA0A6);
        t.setPadding(0, dp(16), 0, dp(4));
        t.setText(s);
        return t;
    }

    private Button button(String s, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        return b;
    }

    private LinearLayout row(Button... bs) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        for (Button b : bs) {
            b.setMinWidth(0);
            b.setMinimumWidth(0);
            r.addView(b, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        return r;
    }

    private void select(Button b, boolean on) { b.setAlpha(on ? 1f : 0.45f); }
}
