package com.sam.videoplayer;

import android.app.Activity;
import androidx.appcompat.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.graphics.Color;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.videolan.libvlc.LibVLC;
import org.videolan.libvlc.Media;
import org.videolan.libvlc.MediaPlayer;
import org.videolan.libvlc.util.VLCVideoLayout;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Fallback engine (libVLC) for formats ExoPlayer cannot play: AVI, WMV, RMVB, odd codecs, etc. */
public class VlcActivity extends Activity {
    private LibVLC lib;
    private MediaPlayer mp;
    private VLCVideoLayout layout;
    private FrameLayout root;
    private LinearLayout group, topBar, bottom;
    private TextView titleTv, elapsed, remain, indicator;
    private ImageView playBtn;
    private SeekBar seek;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final List<Uri> items = new ArrayList<>();
    private int idx;
    private boolean shown = true, dragging = false, locked = false, ended = false;
    private int scaleIdx = 0, boost = 100, rot = 0, saveCnt = 0, mode = 0;
    private float bright = -1f, volAcc;
    private long seekStart, seekTarget;
    private ParcelFileDescriptor pfd;
    private AudioManager audio;
    private GestureDetector gd;
    private FrameLayout lockLayer;
    private ImageView unlockBtn;
    private boolean swMode = false;
    private boolean swRetried = false; // v1.31: one automatic software retry per file
    // v1.22: the same bottom sheet the main player uses, so the controls no longer depend on the engine
    private FrameLayout sheetDim;
    private LinearLayout sheetPanel;
    private boolean sheetOpen = false;
    // v1.23: SURFACE_FIT_SCREEN is the real fill-the-screen mode - it crops the edges instead of stretching.
    private static final MediaPlayer.ScaleType[] SCALES = {MediaPlayer.ScaleType.SURFACE_BEST_FIT, MediaPlayer.ScaleType.SURFACE_FIT_SCREEN,
            MediaPlayer.ScaleType.SURFACE_FILL, MediaPlayer.ScaleType.SURFACE_16_9, MediaPlayer.ScaleType.SURFACE_4_3, MediaPlayer.ScaleType.SURFACE_ORIGINAL};
    private static final String[] SCALE_NAMES = {"ملاءمة الشاشة (بشرائط)", "ملء الشاشة (قص الحواف)", "تمديد الصورة", "16:9", "4:3", "الحجم الأصلي"};

    /** v1.25: the first three entries are the main player's own three modes, in the same order. */
    private int scaleIndex() {
        int custom = Prefs.integer(this, "vlc_scale_custom", -1);
        if (custom >= 0 && custom < SCALES.length) return custom;
        return Math.max(0, Math.min(2, Prefs.integer(this, "resize_mode", 0)));
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Diag.crumb(this, "vlc.onCreate.start");
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        audio = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        Intent in = getIntent();
        String[] arr = in.getStringArrayExtra("uris");
        if (arr != null) { for (String s : arr) items.add(Uri.parse(s)); idx = in.getIntExtra("index", 0); }
        else if (in.getData() != null) items.add(in.getData());
        if (items.isEmpty()) { finish(); return; }
        idx = Math.max(0, Math.min(idx, items.size() - 1));
        swMode = in.getBooleanExtra("sw", false) || Prefs.bool(this, "vlc_sw_decode", false); // v1.31: the saved choice

        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        layout = new VLCVideoLayout(this);
        root.addView(layout, new FrameLayout.LayoutParams(-1, -1));
        build();
        applyRot(); // v1.25: the lock he set in the main player holds here too
        setContentView(root);
        immersive();

        ArrayList<String> opts = new ArrayList<>();
        opts.add("--audio-time-stretch");
        // v1.31: keep the picture clean - no automatic deinterlacing, 32-bit output, bicubic software scaling
        opts.add("--deinterlace=0");
        opts.add("--android-display-chroma=RV32");
        opts.add("--swscale-mode=2");
        lib = new LibVLC(this, opts);
        mp = new MediaPlayer(lib);
        mp.attachViews(layout, null, true, false);
        mp.setEventListener(ev -> {
            switch (ev.type) {
                case MediaPlayer.Event.Playing: playBtn.setImageResource(R.drawable.ic_pause); break;
                case MediaPlayer.Event.Paused: playBtn.setImageResource(R.drawable.ic_play); break;
                case MediaPlayer.Event.EndReached: showEndPrompt(); break;
                case MediaPlayer.Event.EncounteredError:
                    // v1.31: if the hardware decoder failed, try the CPU once before giving up
                    if (!swMode && !swRetried) {
                        swRetried = true;   // v1.31: silent retry, no message to the user
                        swMode = true;
                        Diag.fail(this, "engine=vlc retry=software ext=" + extOf(items.get(idx)));
                        ui.postDelayed(this::open, 300);
                    } else {
                        Diag.fail(this, "engine=vlc failed ext=" + extOf(items.get(idx)));
                        Toast.makeText(this, "حتى المحرك الاحتياطي مقدرش يشغّل الملف ده. ممكن يكون تالف أو محمي", Toast.LENGTH_LONG).show();
                    }
                    break;
            }
        });
        open();
        ui.post(tick);
        show(true);
        if (swMode) say("فك ترميز سوفتوير شغال");
    }

    private void open() {
        ended = false;
        Vid v = Util.describe(this, items.get(idx));
        titleTv.setText(v.name == null ? "" : v.name);
        try {
            if (pfd != null) { pfd.close(); pfd = null; }
            Media m;
            if (v.path != null && new File(v.path).exists()) m = new Media(lib, v.path);
            else if ("content".equals(items.get(idx).getScheme())) { pfd = getContentResolver().openFileDescriptor(items.get(idx), "r"); m = new Media(lib, pfd.getFileDescriptor()); }
            else m = new Media(lib, items.get(idx));
            m.setHWDecoderEnabled(!swMode, false);
            mp.setMedia(m);
            scaleIdx = scaleIndex();
            mp.setVideoScale(SCALES[scaleIdx]); // v1.25: follows the same picture-size setting as the main player
            m.release();
            mp.setAudioDelay(loadAudioDelay(v) * 1000L); // v1.19: per-file manual A/V sync (us)
            mp.play();
            long p = Prefs.resume(this) ? Prefs.lng(this, key(), 0) : 0;
            long forced = getIntent().getLongExtra("pos", 0);
            if (forced > 0) { p = forced; getIntent().removeExtra("pos"); }
            if (p > 0) { final long pp = p; ui.postDelayed(() -> { if (mp != null) mp.setTime(pp); }, 600); }
        } catch (Exception e) {
            Toast.makeText(this, "مقدرتش أفتح الملف", Toast.LENGTH_LONG).show();
        }
    }

    /** v1.31: the file finished - ask before starting the next one instead of jumping silently. */
    private void showEndPrompt() {
        clearPos();
        ended = true;
        playBtn.setImageResource(R.drawable.ic_play);
        Diag.session(this, "engine=backup end pos=" + (mp == null ? 0 : mp.getTime())
                + " dur=" + (mp == null ? 0 : mp.getLength()) + " scale=" + scaleIdx + " sw=" + swMode);
        if (mp == null || idx >= items.size() - 1) {
            Toast.makeText(this, "الفيديو خلص", Toast.LENGTH_SHORT).show();
            return;
        }
        Vid next = Util.describe(this, items.get(idx + 1));
        Ui.dialog(this).setTitle("خلص — الفيديو اللي بعده؟")
                .setMessage(next.name == null ? "" : next.name)
                .setPositiveButton("اللي بعده", (d, w) -> { idx++; open(); })
                .setNegativeButton("قفل", null).show();
    }

    /** v1.31: the file's extension only, for the diagnostics report. */
    static String extOf(android.net.Uri u) {
        String s = u == null ? "" : u.toString();
        int i = s.lastIndexOf('.');
        if (i < 0 || i < s.length() - 8) return "?";
        return s.substring(i + 1).toLowerCase(java.util.Locale.US);
    }

    private String key() {
        Vid v = Util.describe(this, items.get(idx));
        return "pos_" + (v.path != null ? v.path : items.get(idx).toString()) + "_" + v.size;
    }
    private void clearPos() { Prefs.sp(this).edit().remove(key()).apply(); }
    private void savePos() {
        if (mp == null || !Prefs.resume(this) || ended) return;
        long p = mp.getTime(), d = mp.getLength();
        if (d <= 0) return;
        if (p > 3000 && p < d - 5000) Prefs.sp(this).edit().putLong(key(), p).apply(); else clearPos();
    }

    private final Runnable autoHide = () -> { if (mp != null && mp.isPlaying()) show(false); };
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (mp == null) return;
            long d = mp.getLength(), p = mp.getTime();
            if (!dragging && d > 0) {
                seek.setProgress((int) (p * 1000 / d));
                elapsed.setText(Util.formatTime(p));
                remain.setText("-" + Util.formatTime(d - p));
            }
            if (++saveCnt % 20 == 0 && mp.isPlaying()) savePos();
            ui.postDelayed(this, 250);
        }
    };

    private void show(boolean s) {
        shown = s;
        group.setVisibility(s && !locked ? View.VISIBLE : View.GONE);
        ui.removeCallbacks(autoHide);
        if (s && !locked) ui.postDelayed(autoHide, 4000);
        if (!s) immersive();
    }

    /**
     * v1.25: this is the fullscreen fix. The old code only set the legacy systemUiVisibility flags, once,
     * and never again after the window lost focus - so after any interruption the bars came back and kept
     * their space, and the video could not use those pixels. Now the window is laid out edge to edge and
     * the bars are hidden through the modern controller, on every focus gain and on rotation.
     */
    private void immersive() {
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        androidx.core.view.WindowInsetsControllerCompat c =
                androidx.core.view.WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        if (c != null) {
            c.setSystemBarsBehavior(androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            c.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars());
        }
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
    }

    @Override
    public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        if (has) immersive();
    }

    private ImageView btn(int res, int dp, View.OnClickListener l) {
        ImageView iv = new ImageView(this);
        iv.setImageResource(res);
        int p = Util.dp(this, 11);
        iv.setPadding(p, p, p, p);
        iv.setOnClickListener(v -> { show(true); l.onClick(v); });
        // v1.22: 46dp targets with 8dp of air between them - the old row had 0dp and looked stuck together
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Util.dp(this, dp), Util.dp(this, dp));
        lp.setMargins(Util.dp(this, 4), 0, Util.dp(this, 4), 0);
        iv.setLayoutParams(lp);
        return iv;
    }

    private TextView txt(String s, int sp) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextColor(Color.WHITE); t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setPadding(Util.dp(this, 6), 0, Util.dp(this, 6), 0);
        return t;
    }

    private void build() {
        group = new LinearLayout(this);
        group.setOrientation(LinearLayout.VERTICAL);
        group.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        topBar = new LinearLayout(this);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackgroundResource(R.drawable.bar_bg);
        topBar.setPadding(Util.dp(this, 12), Util.dp(this, 4), Util.dp(this, 12), Util.dp(this, 4));
        topBar.addView(btn(R.drawable.ic_back, 40, v -> finish()));
        titleTv = txt("", 15);
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(android.text.TextUtils.TruncateAt.MARQUEE);
        titleTv.setSelected(true);
        topBar.addView(titleTv, new LinearLayout.LayoutParams(0, -2, 1));
        topBar.addView(btn(R.drawable.ic_headset, 40, v -> trackDialog(true)));
        topBar.addView(btn(R.drawable.ic_cc, 40, v -> trackDialog(false)));
        topBar.addView(btn(R.drawable.ic_info, 40, v -> info()));
        group.addView(topBar, new LinearLayout.LayoutParams(-1, -2));
        group.addView(new View(this), new LinearLayout.LayoutParams(-1, 0, 1));

        bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setBackgroundResource(R.drawable.bar_bg_bottom);
        LinearLayout sr = new LinearLayout(this);
        sr.setGravity(Gravity.CENTER_VERTICAL);
        sr.setPadding(Util.dp(this, 12), 0, Util.dp(this, 12), 0);
        elapsed = txt("00:00", 12);
        remain = txt("-00:00", 12);
        seek = new SeekBar(this);
        seek.setMax(1000);
        seek.setProgressTintList(android.content.res.ColorStateList.valueOf(Util.TEAL));
        seek.setThumbTintList(android.content.res.ColorStateList.valueOf(Util.TEAL));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean u) {
                if (u && mp != null && mp.getLength() > 0) { long t = p * mp.getLength() / 1000; elapsed.setText(Util.formatTime(t)); remain.setText("-" + Util.formatTime(mp.getLength() - t)); }
            }
            public void onStartTrackingTouch(SeekBar s) { dragging = true; ui.removeCallbacks(autoHide); }
            public void onStopTrackingTouch(SeekBar s) { dragging = false; if (mp != null && mp.getLength() > 0) mp.setTime(s.getProgress() * mp.getLength() / 1000); show(true); }
        });
        sr.addView(elapsed);
        sr.addView(seek, new LinearLayout.LayoutParams(0, Util.dp(this, 36), 1));
        sr.addView(remain);
        bottom.addView(sr, new LinearLayout.LayoutParams(-1, -2));
        rebuildTransport(); // v1.23
        group.addView(bottom, new LinearLayout.LayoutParams(-1, -2));
        root.addView(group, new FrameLayout.LayoutParams(-1, -1));

        indicator = txt("", 20);
        indicator.setBackground(Util.round(Color.parseColor("#B3000000"), Util.dp(this, 18)));
        indicator.setPadding(Util.dp(this, 22), Util.dp(this, 12), Util.dp(this, 22), Util.dp(this, 12));
        indicator.setVisibility(View.GONE);
        root.addView(indicator, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));

        lockLayer = new FrameLayout(this);
        lockLayer.setVisibility(View.GONE);
        lockLayer.setClickable(true);
        unlockBtn = new ImageView(this);
        unlockBtn.setImageResource(R.drawable.ic_lock);
        int p = Util.dp(this, 16);
        unlockBtn.setPadding(p, p, p, p);
        unlockBtn.setBackground(Util.circle(Util.ACCENT));
        unlockBtn.setVisibility(View.GONE);
        unlockBtn.setOnClickListener(v -> lock(false));
        FrameLayout.LayoutParams ulp = new FrameLayout.LayoutParams(Util.dp(this, 62), Util.dp(this, 62), Gravity.CENTER_VERTICAL | Gravity.START);
        ulp.setMargins(Util.dp(this, 28), 0, Util.dp(this, 28), 0);
        lockLayer.addView(unlockBtn, ulp);
        lockLayer.setOnClickListener(v -> { unlockBtn.setVisibility(View.VISIBLE); ui.postDelayed(() -> unlockBtn.setVisibility(View.GONE), 2500); });
        root.addView(lockLayer, new FrameLayout.LayoutParams(-1, -1));
        buildSheet();

        gd = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onSingleTapConfirmed(MotionEvent e) { show(!shown); return true; }
            @Override public boolean onDoubleTap(MotionEvent e) {
                float x = e.getX() / Math.max(1, root.getWidth());
                if (x < 0.3f) { mp.setTime(Math.max(0, mp.getTime() - seekStepMs())); say("⏪ " + seekStepSec() + " ث"); }
                else if (x > 0.7f) { mp.setTime(mp.getTime() + seekStepMs()); say(seekStepSec() + " ث ⏩"); }
                else { if (mp.isPlaying()) mp.pause(); else mp.play(); }
                return true;
            }
            @Override public boolean onScroll(MotionEvent e1, MotionEvent e2, float dx, float dy) {
                if (e1 == null) return false;
                if (mode == 0) {
                    float tx = e2.getX() - e1.getX(), ty = e2.getY() - e1.getY();
                    if (Math.abs(tx) < Util.dp(VlcActivity.this, 12) && Math.abs(ty) < Util.dp(VlcActivity.this, 12)) return false;
                    if (Math.abs(ty) > Math.abs(tx)) mode = e1.getX() < root.getWidth() / 2f ? 1 : 2; else { mode = 3; seekStart = mp.getTime(); }
                }
                int h = Math.max(1, root.getHeight());
                if (mode == 1) {
                    if (bright < 0) { bright = getWindow().getAttributes().screenBrightness; if (bright < 0) { try { bright = Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS) / 255f; } catch (Exception ex) { bright = 0.5f; } } }
                    bright = Math.max(0.01f, Math.min(1f, bright + dy / h * 1.2f));
                    WindowManager.LayoutParams lp = getWindow().getAttributes();
                    lp.screenBrightness = bright;
                    getWindow().setAttributes(lp);
                    if (Prefs.rememberBrightness(VlcActivity.this)) Prefs.saveBrightness(VlcActivity.this, bright);
                    say("☀ " + Math.round(bright * 100) + "%");
                } else if (mode == 2) {
                    int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                    volAcc += dy / h * 1.3f * max;
                    int step = (int) volAcc;
                    if (step != 0) {
                        volAcc -= step;
                        int cur = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
                        if (step > 0 && cur >= max) setBoost(boost + Math.round(step * 100f / max));
                        else if (step < 0 && boost > 100) setBoost(boost + Math.round(step * 100f / max));
                        else audio.setStreamVolume(AudioManager.STREAM_MUSIC, Math.max(0, Math.min(max, cur + step)), 0);
                    }
                    say(boost > 100 ? "🔊 " + boost + "%" : "🔊 " + Math.round(audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 100f / max) + "%");
                } else if (mode == 3) {
                    long d = Math.max(0, mp.getLength());
                    float tx = e2.getX() - e1.getX();
                    seekTarget = Math.max(0, Math.min(d, seekStart + (long) (tx / root.getWidth() * 120000)));
                    say(Util.formatTime(seekTarget));
                }
                return true;
            }
        });
        root.setOnTouchListener((v, ev) -> {
            if (locked) return true;
            if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) mode = 0;
            gd.onTouchEvent(ev);
            int a = ev.getActionMasked();
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) { if (mode == 3) mp.setTime(seekTarget); mode = 0; }
            return true;
        });
        // apply remembered brightness
        if (Prefs.rememberBrightness(this) && Prefs.savedBrightness(this) > 0) {
            bright = Prefs.savedBrightness(this);
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.screenBrightness = bright;
            getWindow().setAttributes(lp);
        }
    }

    private void say(String s) {
        indicator.setText(s);
        indicator.setVisibility(View.VISIBLE);
        ui.removeCallbacks(hideInd);
        ui.postDelayed(hideInd, 900);
    }
    private final Runnable hideInd = () -> indicator.setVisibility(View.GONE);

    private void setBoost(int p) {
        boost = Math.max(100, Math.min(200, p));
        if (mp != null) mp.setVolume(boost);
    }

    private void lock(boolean l) {
        locked = l;
        if (l && sheetOpen) closeSheet();
        lockLayer.setVisibility(l ? View.VISIBLE : View.GONE);
        if (l) { show(false); unlockBtn.setVisibility(View.VISIBLE); ui.postDelayed(() -> unlockBtn.setVisibility(View.GONE), 2500); }
        else show(true);
    }

    /** v1.25: same lock, same pref, same wording as the main player. */
    private void applyRot() {
        rot = Math.max(0, Math.min(2, Prefs.integer(this, "rot_mode", 0)));
        setRequestedOrientation(rot == 0 ? ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
                : rot == 1 ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE : ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT);
    }

    private void rotate() {
        if (rot == 0) rot = getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE ? 1 : 2;
        else rot = 0;
        Prefs.sp(this).edit().putInt("rot_mode", rot).apply();
        applyRot();
        say(rot == 0 ? "تدوير تلقائي" : rot == 1 ? "مقفول أفقي" : "مقفول عمودي");
    }

    private AlertDialog.Builder dlg() { return Ui.dialog(this); } // v1.29: Material 3 dialog

    private void moreMenu() {
        openSheet();
    }

    // ================================================================ v1.22 bottom sheet
    /** v1.28: same translucent panel as the main player. */
    private android.graphics.drawable.GradientDrawable sheetBg() {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setOrientation(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM);
        g.setColors(new int[]{Color.parseColor("#F0121212"), Color.parseColor("#D60A0A0A")});
        float r = Util.dp(this, 24);
        g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        return g;
    }

    private LinearLayout gridRow() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setWeightSum(4);
        return r;
    }

    private View spaceCell() {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1));
        return v;
    }

    private LinearLayout sheetCell(int icon, String label, View.OnClickListener l) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.setPadding(Util.dp(this, 2), Util.dp(this, 12), Util.dp(this, 2), Util.dp(this, 12));
        ImageView iv = new ImageView(this);
        iv.setImageResource(icon);
        int p = Util.dp(this, 15); // v1.28: same bigger circles as the main player
        iv.setPadding(p, p, p, p);
        iv.setBackground(Util.circle(Color.parseColor("#26FFFFFF")));
        c.addView(iv, new LinearLayout.LayoutParams(Util.dp(this, 58), Util.dp(this, 58)));
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(Color.WHITE);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        t.setGravity(Gravity.CENTER);
        t.setMaxLines(2);
        t.setPadding(Util.dp(this, 2), Util.dp(this, 8), Util.dp(this, 2), 0);
        c.addView(t, new LinearLayout.LayoutParams(-2, -2));
        c.setOnClickListener(v -> l.onClick(v));
        c.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        return c;
    }

    private TextView sheetSection(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(Color.parseColor("#8A90A0"));
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        t.setPadding(Util.dp(this, 4), Util.dp(this, 12), Util.dp(this, 4), Util.dp(this, 2));
        return t;
    }


    // ================================================================ v1.23 transport rows + picture size
    /** السرعة and ملاءمة الصورة stay on the row. When the width cannot hold everything with real gaps the
     *  row splits in two instead of dropping them. Rebuilt on rotation, since this activity keeps itself alive. */
    private void rebuildTransport() {
        if (bottom == null) return;
        while (bottom.getChildCount() > 1) bottom.removeViewAt(1); // child 0 is the seek row
        int avail = getResources().getDisplayMetrics().widthPixels - Util.dp(this, 24);
        int unit = Util.dp(this, 46) + Util.dp(this, 8);
        int extras = Util.dp(this, 58) + Util.dp(this, 8) + unit;
        // lock, replay, prev, play(56), next, forward, ⋮
        boolean single = 6 * unit + Util.dp(this, 56) + Util.dp(this, 8) + extras <= avail;
        if (single) {
            bottom.addView(transportRow(true), new LinearLayout.LayoutParams(-1, -2));
        } else {
            bottom.addView(transportRow(false), new LinearLayout.LayoutParams(-1, -2));
            bottom.addView(extrasRow(), new LinearLayout.LayoutParams(-1, -2));
        }
    }

    private View spacerView() {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1));
        return v;
    }

    private LinearLayout transportRow(boolean withExtras) {
        LinearLayout br = new LinearLayout(this);
        br.setGravity(Gravity.CENTER_VERTICAL);
        br.setPadding(Util.dp(this, 12), 0, Util.dp(this, 12), Util.dp(this, 8));
        br.addView(btn(R.drawable.ic_lock, 46, v -> lock(true)));
        br.addView(spacerView());
        br.addView(btn(R.drawable.ic_replay, 46, v -> { if (mp != null) mp.setTime(Math.max(0, mp.getTime() - seekStepMs())); }));
        br.addView(btn(R.drawable.ic_prev, 46, v -> { if (idx > 0) { savePos(); idx--; open(); } }));
        playBtn = btn(R.drawable.ic_pause, 56, v -> { if (mp.isPlaying()) mp.pause(); else mp.play(); });
        android.graphics.drawable.GradientDrawable ring = new android.graphics.drawable.GradientDrawable();
        ring.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        ring.setStroke(Util.dp(this, 2), Color.WHITE);
        ring.setColor(Color.TRANSPARENT);
        playBtn.setBackground(ring);
        br.addView(playBtn);
        br.addView(btn(R.drawable.ic_next, 46, v -> { if (idx < items.size() - 1) { savePos(); idx++; open(); } }));
        br.addView(btn(R.drawable.ic_forward, 46, v -> { if (mp != null) mp.setTime(mp.getTime() + seekStepMs()); }));
        br.addView(spacerView());
        if (withExtras) addExtras(br);
        else br.addView(btn(R.drawable.ic_more, 46, v -> openSheet()));
        return br;
    }

    private LinearLayout extrasRow() {
        LinearLayout br = new LinearLayout(this);
        br.setGravity(Gravity.CENTER_VERTICAL);
        br.setPadding(Util.dp(this, 12), 0, Util.dp(this, 12), Util.dp(this, 8));
        br.addView(spacerView());
        addExtras(br);
        br.addView(btn(R.drawable.ic_more, 46, v -> openSheet()));
        return br;
    }

    private void addExtras(LinearLayout br) {
        TextView sp = txt("السرعة", 12);
        sp.setTextColor(Color.WHITE);
        sp.setGravity(Gravity.CENTER);
        sp.setMinHeight(Util.dp(this, 46));
        sp.setOnClickListener(v -> { show(true); speed(); });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Util.dp(this, 58), Util.dp(this, 46));
        lp.setMargins(Util.dp(this, 4), 0, Util.dp(this, 4), 0);
        br.addView(sp, lp);
        ImageView sizeBtn = btn(R.drawable.ic_aspect, 46, v -> cycleScale()); // v1.27: tap cycles
        sizeBtn.setOnLongClickListener(v -> { scaleDialog(); return true; });   // long press: chooser
        br.addView(sizeBtn);
    }

    /** v1.23: how far ⏪ / ⏩ and the double tap jump - Sam picks 5, 10, 15 or 20 seconds. */
    private static final int[] SEEK_STEPS = {5, 10, 15, 20};

    private int seekStepSec() {
        int v = Prefs.integer(this, "seek_step", 5);
        return (v == 10 || v == 15 || v == 20) ? v : 5;
    }

    private int seekStepMs() { return seekStepSec() * 1000; }

    /** v1.23: the same skip size as the main player, so the two screens agree. */
    private void seekStepDialog() {
        String[] names = new String[SEEK_STEPS.length];
        int cur = 0;
        for (int i = 0; i < SEEK_STEPS.length; i++) {
            names[i] = SEEK_STEPS[i] + " ثواني";
            if (SEEK_STEPS[i] == seekStepSec()) cur = i;
        }
        dlg().setTitle("خطوة التقديم والرجوع").setSingleChoiceItems(names, cur, (d, w) -> {
            d.dismiss();
            Prefs.sp(this).edit().putInt("seek_step", SEEK_STEPS[w]).apply();
            say("الخطوة بقت " + SEEK_STEPS[w] + " ثواني");
        }).show();
    }

    /** v1.26: forget the per-file VLC choice and reopen this file in the native player. */
    private void openInNative() {
        if (idx < 0 || idx >= items.size()) return;
        Prefs.sp(this).edit().remove(PlayerActivity.vlcFileKey(items.get(idx))).apply();
        String[] arr = new String[items.size()];
        for (int i = 0; i < arr.length; i++) arr[i] = items.get(i).toString();
        Intent in = new Intent(this, PlayerActivity.class);
        in.putExtra("uris", arr);
        in.putExtra("index", idx);
        in.putExtra("pos", mp == null ? 0 : mp.getTime());
        in.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(in);
        finish();
    }

    /** v1.25: the same chooser as the main player. The three shared modes are written to the shared
     *  pref so both screens agree; 16:9 / 4:3 / original stay VLC-only and override it until the next
     *  picture-size change in the main player. */
    private void scaleDialog() {
        dlg().setTitle("حجم الصورة").setSingleChoiceItems(SCALE_NAMES, scaleIndex(), (d, w) -> {
            d.dismiss();
            applyScaleChoice(w);
        }).show();
    }

    /** v1.27: one tap cycles the size here too; the chooser is on a long press. */
    private void cycleScale() {
        // v1.31: "تمديد" (stretch) stays in the chooser but is skipped by the one-tap cycle
        int n = (scaleIndex() + 1) % SCALES.length;
        if (n == 2) n = 3;
        applyScaleChoice(n);
    }

    private void applyScaleChoice(int w) {
        scaleIdx = w;
        android.content.SharedPreferences.Editor e = Prefs.sp(this).edit();
        if (w < 3) e.putInt("resize_mode", w).putInt("vlc_scale_custom", -1);
        else e.putInt("vlc_scale_custom", w);
        e.apply();
        if (mp != null) mp.setVideoScale(SCALES[scaleIdx]);
        say(SCALE_NAMES[scaleIdx]);
    }

    private void buildSheet() {
        sheetDim = new FrameLayout(this);
        sheetDim.setBackgroundColor(Color.parseColor("#73000000")); // v1.28: dimmed video, still visible
        sheetDim.setVisibility(View.GONE);
        sheetDim.setOnClickListener(v -> closeSheet());

        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        sheet.setBackground(sheetBg());
        sheet.setPadding(Util.dp(this, 12), Util.dp(this, 8), Util.dp(this, 12), Util.dp(this, 16));
        sheet.setClickable(true);

        View handle = new View(this);
        handle.setBackground(Util.round(Color.parseColor("#55FFFFFF"), Util.dp(this, 3)));
        FrameLayout hw = new FrameLayout(this);
        hw.addView(handle, new FrameLayout.LayoutParams(Util.dp(this, 44), Util.dp(this, 5), Gravity.CENTER));
        sheet.addView(hw, new LinearLayout.LayoutParams(-1, Util.dp(this, 16)));

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        sv.addView(col);

        col.addView(sheetSection("الصوت والترجمة"));
        LinearLayout r1 = gridRow();
        r1.addView(sheetCell(R.drawable.ic_note, "مسار الصوت", v -> { closeSheet(); trackDialog(true); }));
        r1.addView(sheetCell(R.drawable.ic_cc, "الترجمة", v -> { closeSheet(); trackDialog(false); }));
        r1.addView(sheetCell(R.drawable.ic_bookmark, "ترجمة من الإنترنت", v -> { closeSheet(); Vid v0 = Util.describe(this, items.get(idx)); SubSearch.start(this, v0.name, this::attachSubVlc); }));
        r1.addView(sheetCell(R.drawable.ic_folder, "ترجمة من الموبايل", v -> { closeSheet(); pickSubVlc(); }));
        col.addView(r1);

        col.addView(sheetSection("خيارات التشغيل"));
        LinearLayout r2 = gridRow();
        r2.addView(sheetCell(R.drawable.ic_speedo, "السرعة", v -> { closeSheet(); speed(); }));
        r2.addView(sheetCell(R.drawable.ic_volume, "تقوية الصوت", v -> { closeSheet(); volumeDialog(); }));
        r2.addView(sheetCell(R.drawable.ic_rotate, "دوران الشاشة", v -> { closeSheet(); rotate(); }));
        r2.addView(sheetCell(R.drawable.ic_aspect, "ملاءمة الصورة", v -> { closeSheet(); scaleDialog(); }));
        col.addView(r2);

        LinearLayout r3 = gridRow();
        r3.addView(sheetCell(R.drawable.ic_headset, "مزامنة الصوت", v -> { closeSheet(); audioDelayDialog(); }));
        r3.addView(sheetCell(R.drawable.ic_settings, "فك الترميز", v -> { closeSheet(); toggleDecoder(); }));
        r3.addView(sheetCell(R.drawable.ic_info, "معلومات الفيديو", v -> { closeSheet(); info(); }));
        r3.addView(sheetCell(R.drawable.ic_share, "مشاركة", v -> { closeSheet(); shareVideo(); }));
        col.addView(r3);

        LinearLayout r4 = gridRow();
        r4.addView(sheetCell(R.drawable.ic_lock, "قفل الشاشة", v -> { closeSheet(); lock(true); }));
        r4.addView(sheetCell(R.drawable.ic_play, "شغّله بالمحرك الداخلي", v -> { closeSheet(); openInNative(); }));
        r4.addView(sheetCell(R.drawable.ic_forward, "خطوة التقديم", v -> { closeSheet(); seekStepDialog(); }));
        r4.addView(spaceCell());
        r4.addView(spaceCell());
        r4.addView(spaceCell());
        col.addView(r4);

        sheet.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        sheetPanel = sheet;
        sheetDim.addView(sheet, new FrameLayout.LayoutParams(-1, Util.dp(this, 400), Gravity.BOTTOM));
        root.addView(sheetDim, new FrameLayout.LayoutParams(-1, -1));
    }

    private void openSheet() {
        if (sheetDim == null) return;
        sheetOpen = true;
        show(false);
        int h = (int) (getResources().getDisplayMetrics().heightPixels * 0.72f);
        sheetPanel.setLayoutParams(new FrameLayout.LayoutParams(-1, h, Gravity.BOTTOM));
        sheetPanel.setTranslationY(h);
        sheetDim.setVisibility(View.VISIBLE);
        sheetDim.setAlpha(0f);
        sheetDim.animate().alpha(1f).setDuration(180).start();
        sheetPanel.animate().translationY(0).setDuration(220)
                .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
    }

    private void closeSheet() {
        if (!sheetOpen) return;
        sheetOpen = false;
        float out = sheetPanel.getHeight() > 0 ? sheetPanel.getHeight() : getResources().getDisplayMetrics().heightPixels * 0.72f;
        sheetPanel.animate().translationY(out).setDuration(180)
                .setInterpolator(new android.view.animation.AccelerateInterpolator())
                .withEndAction(() -> { if (!sheetOpen) sheetDim.setVisibility(View.GONE); }).start();
        sheetDim.animate().alpha(0f).setDuration(180).start();
        show(true);
    }

    /** v1.19: per-file audio delay, same key scheme as the ExoPlayer path. */
    private String delayKey(Vid v) {
        String k = v.path != null ? v.path : items.get(idx).toString();
        return "adl_" + k.hashCode();
    }

    private int loadAudioDelay(Vid v) {
        return Prefs.integer(this, delayKey(v), 0);
    }

    private void audioDelayDialog() {
        Vid v = Util.describe(this, items.get(idx));
        final int[] cur = {loadAudioDelay(v)};
        final String[] opts = {"+50 مللي (الصوت يتأخر)", "−50 مللي (الصوت يتقدم)", "إعادة للصفر"};
        dlg().setTitle("مزامنة الصوت مع الصورة - الحالية: " + PlayerActivity.formatDelay(cur[0]))
                .setItems(opts, (d, w) -> {
                    if (w == 0) cur[0] = Math.min(2000, cur[0] + 50);
                    else if (w == 1) cur[0] = Math.max(-2000, cur[0] - 50);
                    else cur[0] = 0;
                    Prefs.sp(this).edit().putInt(delayKey(v), cur[0]).apply();
                    try { mp.setAudioDelay(cur[0] * 1000L); } catch (Throwable ignored) {}
                    Toast.makeText(this, "مزامنة الصوت: " + PlayerActivity.formatDelay(cur[0]), Toast.LENGTH_SHORT).show();
                }).show();
    }

    private void pickSubVlc() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            startActivityForResult(i, 41);
        } catch (Exception e) {
            Toast.makeText(this, "مقدرتش أفتح منتقي الملفات", Toast.LENGTH_LONG).show();
        }
    }

    private void attachSubVlc(File f) {
        try {
            if (mp != null) mp.addSlave(Media.Slave.Type.Subtitle, f.getAbsolutePath(), true);
            say("الترجمة الخارجية اشتغلت");
        } catch (Exception e) {
            Toast.makeText(this, "مقدرتش أشغّل الترجمة دي", Toast.LENGTH_LONG).show();
        }
    }

    private File copySubToCacheVlc(Uri u) {
        try {
            Vid info = Util.describe(this, u);
            String name = info.name == null ? "sub.srt" : info.name;
            String ext = name.contains(".") ? name.substring(name.lastIndexOf('.')) : ".srt";
            File dir = new File(getCacheDir(), "subs");
            dir.mkdirs();
            File f = new File(dir, "picked" + System.currentTimeMillis() + ext);
            java.io.InputStream is = getContentResolver().openInputStream(u);
            java.io.FileOutputStream os = new java.io.FileOutputStream(f);
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) != -1) os.write(buf, 0, n);
            os.close();
            is.close();
            return f;
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req == 41 && res == RESULT_OK && data != null && data.getData() != null) {
            File f = copySubToCacheVlc(data.getData());
            if (f != null) attachSubVlc(f);
            else Toast.makeText(this, "مقدرتش أقرا ملف الترجمة ده", Toast.LENGTH_LONG).show();
        }
    }

    private void toggleDecoder() {
        swMode = !swMode;
        Prefs.sp(this).edit().putBoolean("vlc_sw_decode", swMode).apply(); // v1.31: sticks for the next file too
        say(swMode ? "فك ترميز سوفتوير شغال" : "فك ترميز هاردوير شغال");
        long p = mp != null ? mp.getTime() : 0;
        savePos();
        open();
        if (p > 0) { final long pp = p; ui.postDelayed(() -> { if (mp != null) mp.setTime(pp); }, 700); }
    }

    private void shareVideo() {
        Vid v = Util.describe(this, items.get(idx));
        android.net.Uri share = null;
        if (v.path != null) {
            try { share = androidx.core.content.FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", new File(v.path)); } catch (Exception ignored) {}
        }
        if (share == null && "content".equals(items.get(idx).getScheme())) share = items.get(idx);
        if (share == null) { Toast.makeText(this, "مقدرش أشارك الفيديو ده من مصدره", Toast.LENGTH_LONG).show(); return; }
        try {
            Intent si = new Intent(Intent.ACTION_SEND);
            si.setType("video/*");
            si.putExtra(Intent.EXTRA_STREAM, share);
            si.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(si, "شارك الفيديو"));
        } catch (Exception e) {
            Toast.makeText(this, "المشاركة ماتمّتش", Toast.LENGTH_LONG).show();
        }
    }

    private void speed() {
        final float[] v = {0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f, 3f};
        String[] n = new String[v.length];
        for (int i = 0; i < v.length; i++) n[i] = String.format(Locale.US, "%.2fx", v[i]);
        dlg().setTitle("سرعة التشغيل").setItems(n, (d, w) -> mp.setRate(v[w])).show();
    }

    private void volumeDialog() {
        dlg().setTitle("تقوية الصوت").setItems(new String[]{"100% (عادي)", "150%", "200%"}, (d, w) -> {
            int[] vals = {100, 150, 200};
            if (vals[w] > 100) audio.setStreamVolume(AudioManager.STREAM_MUSIC, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC), 0);
            setBoost(vals[w]);
            say("🔊 " + boost + "%");
        }).show();
    }

    private void trackDialog(final boolean audioTracks) {
        final MediaPlayer.TrackDescription[] t = audioTracks ? mp.getAudioTracks() : mp.getSpuTracks();
        if (t == null || t.length == 0) { Toast.makeText(this, audioTracks ? "مفيش مسارات صوت" : "مفيش ترجمة في الفيديو ده", Toast.LENGTH_SHORT).show(); return; }
        String[] n = new String[t.length];
        for (int i = 0; i < t.length; i++) n[i] = t[i].name;
        dlg().setTitle(audioTracks ? "مسار الصوت" : "الترجمة").setItems(n, (d, w) -> { if (audioTracks) mp.setAudioTrack(t[w].id); else mp.setSpuTrack(t[w].id); }).show();
    }

    private void info() {
        Vid v = Util.describe(this, items.get(idx));
        StringBuilder sb = new StringBuilder();
        sb.append("الاسم: ").append(v.name).append("\n\n");
        try {
            Media.VideoTrack vt = mp.getCurrentVideoTrack();
            if (vt != null && vt.width > 0) sb.append("الأبعاد: ").append(vt.width).append(" × ").append(vt.height).append("  (").append(Util.qualityLabel(vt.width, vt.height)).append(")\n");
        } catch (Throwable ignored) {}
        sb.append("المدة: ").append(Util.formatTime(Math.max(0, mp.getLength()))).append("\n");
        sb.append("الحجم: ").append(Util.formatSize(v.size)).append("\n");
        sb.append("المسار: ").append(v.path != null ? v.path : "مش متاح").append("\n\nالمحرك: VLC (محرك احتياطي)");
        dlg().setTitle("معلومات الفيديو").setMessage(sb.toString()).setPositiveButton("تمام", null).show();
    }

    @Override
    public void onBackPressed() {
        if (sheetOpen) { closeSheet(); return; }
        if (locked) { say("الشاشة مقفولة"); return; }
        super.onBackPressed();
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        rebuildTransport(); // v1.23: a different width holds a different number of controls
        if (!locked) show(true);
        immersive();
    }

    @Override protected void onPause() { super.onPause(); savePos(); if (mp != null) mp.pause(); }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        ui.removeCallbacksAndMessages(null);
        savePos();
        try { if (mp != null) { mp.stop(); mp.detachViews(); mp.release(); mp = null; } if (lib != null) lib.release(); if (pfd != null) pfd.close(); } catch (Exception ignored) {}
    }
}
