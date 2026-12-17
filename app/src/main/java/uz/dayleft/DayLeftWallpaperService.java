package uz.dayleft;

import android.app.WallpaperManager;
import android.content.SharedPreferences;
import android.content.res.AssetFileDescriptor;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.ParcelFileDescriptor;
import android.util.Log;
import android.widget.Toast;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.service.wallpaper.WallpaperService;
import android.view.SurfaceHolder;

import java.time.ZonedDateTime;

/** Live wallpaper: looping video (home + lock screen) or progress rings. */
public class DayLeftWallpaperService extends WallpaperService {

    @Override
    public Engine onCreateEngine() {
        return new DayEngine();
    }

    private class DayEngine extends Engine implements SharedPreferences.OnSharedPreferenceChangeListener {
        private final Handler handler = new Handler(Looper.getMainLooper());
        private final Runnable drawer = this::drawFrame;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF oval = new RectF();
        private SharedPreferences sp;
        private SurfaceHolder holder;
        private MediaPlayer player;
        private boolean prepared;
        private boolean visible;
        private boolean forceBuiltin;
        private boolean videoFailed;
        private ParcelFileDescriptor customPfd; // kept open while the player uses it

        /** Shows the reason on screen and stores it so MainActivity can display it too. */
        private void report(String msg) {
            Log.e("DayLeft", msg);
            sp.edit().putString(Prefs.KEY_ERROR, msg).apply();
            handler.post(() -> Toast.makeText(getApplicationContext(), msg, Toast.LENGTH_LONG).show());
        }

        @Override
        public void onCreate(SurfaceHolder surfaceHolder) {
            super.onCreate(surfaceHolder);
            setTouchEventsEnabled(true);
            sp = Prefs.get(DayLeftWallpaperService.this);
            sp.registerOnSharedPreferenceChangeListener(this);
        }

        @Override
        public void onDestroy() {
            sp.unregisterOnSharedPreferenceChangeListener(this);
            handler.removeCallbacks(drawer);
            releasePlayer();
            super.onDestroy();
        }

        @Override
        public void onSurfaceCreated(SurfaceHolder h) {
            super.onSurfaceCreated(h);
            holder = h;
            restart();
        }

        @Override
        public void onSurfaceChanged(SurfaceHolder h, int format, int width, int height) {
            super.onSurfaceChanged(h, format, width, height);
            if (!isVideoMode()) drawFrame();
        }

        @Override
        public void onSurfaceDestroyed(SurfaceHolder h) {
            handler.removeCallbacks(drawer);
            releasePlayer();
            holder = null;
            super.onSurfaceDestroyed(h);
        }

        @Override
        public void onVisibilityChanged(boolean v) {
            visible = v;
            if (isVideoMode()) {
                if (player != null && prepared) {
                    try {
                        if (v) player.start(); else player.pause();
                    } catch (IllegalStateException ignored) { }
                }
            } else if (v) {
                drawFrame();
            } else {
                handler.removeCallbacks(drawer);
            }
        }

        /** Tap on the wallpaper (rings mode) cycles the time precision. */
        @Override
        public Bundle onCommand(String action, int x, int y, int z, Bundle extras, boolean resultRequested) {
            if (WallpaperManager.COMMAND_TAP.equals(action) && !isVideoMode()) {
                int unit = (sp.getInt(Prefs.KEY_UNIT, TimeInfo.U_DAYS) + 1) % TimeInfo.UNITS.length;
                sp.edit().putInt(Prefs.KEY_UNIT, unit).apply();
            }
            return super.onCommand(action, x, y, z, extras, resultRequested);
        }

        @Override
        public void onSharedPreferenceChanged(SharedPreferences prefs, String key) {
            if (Prefs.KEY_ERROR.equals(key)) return; // our own error report: must not restart playback
            if (Prefs.KEY_UNIT.equals(key) || Prefs.KEY_SCOPE.equals(key)) {
                if (!isVideoMode()) drawFrame();
                return;
            }
            forceBuiltin = false;
            videoFailed = false;
            restart();
        }

        private boolean isVideoMode() {
            return !videoFailed && Prefs.MODE_VIDEO.equals(sp.getString(Prefs.KEY_MODE, Prefs.MODE_VIDEO));
        }

        private void restart() {
            handler.removeCallbacks(drawer);
            releasePlayer();
            if (holder == null) return;
            if (isVideoMode()) startVideo(); else drawFrame();
        }

        private void startVideo() {
            boolean custom = false;
            try {
                MediaPlayer mp = new MediaPlayer();
                String uriStr = sp.getString(Prefs.KEY_URI, "");
                custom = !forceBuiltin
                        && Prefs.SRC_CUSTOM.equals(sp.getString(Prefs.KEY_SOURCE, Prefs.SRC_BUILTIN))
                        && !uriStr.isEmpty();
                if (custom) {
                    Uri uri = Uri.parse(uriStr);
                    // Open through ContentResolver: gives a clear error if access was lost.
                    customPfd = getContentResolver().openFileDescriptor(uri, "r");
                    if (customPfd == null) throw new java.io.FileNotFoundException("пустой дескриптор");
                    mp.setDataSource(customPfd.getFileDescriptor());
                } else {
                    // Raw resource via AssetFileDescriptor (android.resource:// Uri is unreliable here).
                    AssetFileDescriptor afd = getResources().openRawResourceFd(R.raw.ouroboros);
                    try {
                        mp.setDataSource(afd.getFileDescriptor(), afd.getStartOffset(), afd.getLength());
                    } finally {
                        afd.close();
                    }
                }
                mp.setSurface(holder.getSurface());
                mp.setLooping(true);
                float vol = sp.getBoolean(Prefs.KEY_MUTE, true) ? 0f : 1f;
                mp.setVolume(vol, vol);
                mp.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING);
                final boolean wasCustom = custom;
                mp.setOnPreparedListener(p -> {
                    prepared = true;
                    sp.edit().remove(Prefs.KEY_ERROR).apply();
                    if (visible) {
                        try { p.start(); } catch (IllegalStateException ignored) { }
                    }
                });
                mp.setOnErrorListener((p, what, extra) -> {
                    String why = MediaErrors.describe(what, extra);
                    if (wasCustom) {
                        report("Ваше видео не воспроизводится: " + why + ". Включено встроенное.");
                        forceBuiltin = true;
                    } else {
                        report("Встроенное видео не воспроизводится: " + why + ". Включены кольца.");
                        videoFailed = true;
                    }
                    handler.post(this::restart);
                    return true;
                });
                player = mp;
                prepared = false;
                mp.prepareAsync();
            } catch (Exception e) {
                releasePlayer();
                String why = MediaErrors.describe(e);
                if (custom) {
                    report("Не удалось открыть ваше видео: " + why + ". Включено встроенное.");
                    forceBuiltin = true;
                    startVideo();
                } else {
                    report("Не удалось открыть встроенное видео: " + why + ". Включены кольца.");
                    videoFailed = true;
                    drawFrame();
                }
            }
        }

        private void releasePlayer() {
            prepared = false;
            if (player != null) {
                try { player.release(); } catch (Exception ignored) { }
                player = null;
            }
            if (customPfd != null) {
                try { customPfd.close(); } catch (Exception ignored) { }
                customPfd = null;
            }
        }

        private void drawFrame() {
            handler.removeCallbacks(drawer);
            SurfaceHolder h = getSurfaceHolder();
            if (h == null || player != null) return;
            Canvas c = null;
            try {
                c = h.lockCanvas();
                if (c != null) paintRings(c);
            } catch (Exception ignored) {
            } finally {
                if (c != null) {
                    try { h.unlockCanvasAndPost(c); } catch (Exception ignored) { }
                }
            }
            if (visible && !isVideoMode()) {
                int unit = sp.getInt(Prefs.KEY_UNIT, TimeInfo.U_DAYS);
                handler.postDelayed(drawer, unit == TimeInfo.U_EXACT ? 100 : 1000);
            }
        }

        private void paintRings(Canvas c) {
            int w = c.getWidth(), hgt = c.getHeight();
            c.drawColor(0xFF000000);
            float cx = w / 2f, cy = hgt * 0.40f;
            float maxR = Math.min(w, hgt) * 0.40f;
            float stroke = maxR * 0.09f;
            int[] colors = {0xFFFFFFFF, 0xFFB5BAC0, 0xFF7C828A}; // day, month, year
            ZonedDateTime now = ZonedDateTime.now();

            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(stroke);
            for (int scope = 0; scope < 3; scope++) {
                float r = maxR - scope * stroke * 1.8f;
                oval.set(cx - r, cy - r, cx + r, cy + r);
                paint.setColor(0xFF1E1E1E);
                c.drawArc(oval, 0, 360, false, paint);
                paint.setColor(colors[scope]);
                c.drawArc(oval, -90, (float) (360 * TimeInfo.fraction(scope, now)), false, paint);
            }

            paint.setStyle(Paint.Style.FILL);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(w * 0.042f);
            int unit = sp.getInt(Prefs.KEY_UNIT, TimeInfo.U_DAYS);
            float y = cy + maxR + stroke * 3.5f;
            for (int scope = 0; scope < 3; scope++) {
                paint.setColor(colors[scope]);
                String line = TimeInfo.SCOPES[scope] + "  "
                        + TimeInfo.percent(TimeInfo.fraction(scope, now), 2) + "  ·  "
                        + TimeInfo.remaining(scope, unit, now);
                c.drawText(line, cx, y, paint);
                y += w * 0.07f;
            }
        }
    }
}
