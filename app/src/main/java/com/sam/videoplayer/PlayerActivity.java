package com.sam.videoplayer;

import android.app.Activity;
import android.app.PendingIntent;
import android.app.PictureInPictureParams;
import android.app.RemoteAction;
import android.content.BroadcastReceiver;
import android.content.IntentFilter;
import android.graphics.drawable.Icon;
import android.util.Rational;
import android.widget.SeekBar;
import android.widget.HorizontalScrollView;
import android.widget.ScrollView;
import android.widget.Switch;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.Tracks;
import androidx.media3.common.TrackSelectionOverride;
import androidx.core.content.FileProvider;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import androidx.appcompat.app.AlertDialog;
import com.google.android.material.button.MaterialButton;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.media.AudioManager;
import android.media.MediaMetadataRetriever;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.exoplayer.audio.DefaultAudioSink;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;

import java.io.File;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class PlayerActivity extends Activity {
    private static final int MODE_NONE = 0, MODE_BRIGHT = 1, MODE_VOL = 2, MODE_SEEK = 3, MODE_PAN = 4;

    private ExoPlayer player;
    private PlayerView playerView;
    private FrameLayout root;
    private LinearLayout topBar, controlsGroup, optionsRow, bottomPanel;
    private boolean controlsShown = true, mirror = false, nightOn = false, bgOn = false, muted = false, dragging = false;
    private View nightOverlay;
    private SeekBar seek;
    private TextView elapsedTv, remainTv;
    private int abState = 0, rotMode = -1, saveCnt = 0;
    private long abA, abB;
    private final Map<String, ImageView> optIcons = new HashMap<>();
    private final Map<String, TextView> optLabels = new HashMap<>();
    private android.media.audiofx.Equalizer eq;
    private boolean eqOn = false;
    private short[] eqLevels;
    private TextView titleView, indicator;
    private ImageView aspectBtn, playBtn, muteBtn;
    private int deleteIdx = -1;
    private android.media.audiofx.LoudnessEnhancer enhancer;
    private int boostPct = 100;
    private FrameLayout lockOverlay;
    private ImageView unlockBtn;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private AudioManager audio;

    // v1.7: bottom sheet + new features
    private FrameLayout sheetDim;
    private View sheetPanel;
    private boolean sheetOpen = false;
    private ImageView favIc;
    private final ImageView[] repBtns = new ImageView[5];
    private int repIdx = 0;
    // v1.29: the sleep timer lives in SleepTimer so it keeps counting in the background
    private SleepTimer sleep;
    private TextView timerChip;
    private TextView timerCellLabel;
    private int sleepUiCnt = 0;
    private boolean sleepChipShown = false;
    private boolean endPromptShown = false; // v1.31: ask before playing the next file
    // v1.30: Arabic subtitle translation job and its progress dialog
    private TrSubs.Job trJob;
    private androidx.appcompat.app.AlertDialog trProgress;
    private TextView trCellLabel;
    private static final String PIP_CTL = "com.sam.videoplayer.PIP_CTL";
    private BroadcastReceiver pipReceiver;
    private boolean resumeInPip = false;
    private boolean wasInPip = false; // v1.23: the small window was open and is now gone
    private boolean vlcHandOff = false; // v1.26: one hand-off per screen, never a loop
    private static final int[] REP_ICONS = {R.drawable.ic_playlist, R.drawable.ic_repeat, R.drawable.ic_shuffle, R.drawable.ic_repeat_one, R.drawable.ic_stop};
    private static final String[] REP_NAMES = {"بالترتيب", "تكرار الكل", "عشوائي", "تكرار الحالي", "مرة ويقف"};

    private final List<Uri> items = new ArrayList<>();
    private boolean locked = false;
    // v1.23: resize is a saved choice with a labelled chooser, not a blind cycle.
    // 0 = fit (bars), 1 = fill by cropping the edges, 2 = stretch
    private static final int[] RESIZE_MODES = {AspectRatioFrameLayout.RESIZE_MODE_FIT, AspectRatioFrameLayout.RESIZE_MODE_ZOOM, AspectRatioFrameLayout.RESIZE_MODE_FILL};
    private static final String[] RESIZE_NAMES = {"ملاءمة الشاشة (بشرائط)", "ملء الشاشة (قص الحواف)", "تمديد الصورة"};

    // gestures
    private int mode = MODE_NONE;
    private float brightness = -1f;
    private View brightScrim; // v1.21: dims the picture itself in the small window
    private LinearLayout bottomRow; // v1.22: the transport row, kept so its spacing can be checked
    private float volAcc;
    private long seekStart, seekTarget;
    private float zoom = 1f, panX = 0, panY = 0;
    private boolean speedHold = false;
    private float prevSpeed = 1f;
    private ScaleGestureDetector scaleDet;
    private GestureDetector gestureDet;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        // v1.41: a video opened from outside the app has to pass the lock too
        if (AppLock.shouldLock(this)) {
            AppLock.gate(this);
            return;
        }
        Diag.crumb(this, "player.onCreate.start");
        sleep = SleepTimer.get(this); // v1.29: one timer for the whole app
        // v1.31: one-time reset - if the backup screen was left on "stretch", put it back to fit
        if (!Prefs.bool(this, "scale_fit_reset_v131", false)) {
            Prefs.sp(this).edit().putInt("vlc_scale_custom", 0).putBoolean("scale_fit_reset_v131", true).apply();
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        audio = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);

        // collect media
        // v1.21: the launch intent goes through OpenRequest, the same parser onNewIntent uses
        OpenRequest req = OpenRequest.from(getIntent());
        lastRequestKey = req.key();
        items.addAll(req.items);
        int index = req.index;
        if (req.external && items.size() == 1) {
            // v1.13: opened from a file manager with a single video - expand to the whole folder
            // so Previous/Next move through the folder's videos in the chosen order
            index = expandToFolder(items.get(0));
        }
        if (items.isEmpty()) { finish(); return; }
        // v1.25: VLC is back as the second engine, used only for containers the native engine cannot open
        if (shouldUseVlc(items.get(Math.max(0, Math.min(index, items.size() - 1))))) {
            launchVlc(Math.max(0, Math.min(index, items.size() - 1)), 0);
            return;
        }

        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        playerView = (PlayerView) getLayoutInflater().inflate(R.layout.player_view, root, false);
        playerView.setLayoutDirection(View.LAYOUT_DIRECTION_LTR); // keep seek bar / transport conventional
        root.addView(playerView);
        // v1.21: in the small window the display brightness belongs to the system, so the picture is
        // dimmed with an overlay instead. It sits above the video and below every control.
        brightScrim = new View(this);
        brightScrim.setBackgroundColor(Color.BLACK);
        brightScrim.setClickable(false);
        brightScrim.setFocusable(false);
        brightScrim.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        brightScrim.setAlpha(0f);
        brightScrim.setVisibility(View.GONE);
        root.addView(brightScrim, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        buildTopBar();
        buildIndicator();
        buildLockOverlay();

        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int top = insets.getSystemWindowInsetTop();
            int l = insets.getSystemWindowInsetLeft(), r = insets.getSystemWindowInsetRight();
            if (Build.VERSION.SDK_INT >= 28 && insets.getDisplayCutout() != null) {
                l = Math.max(l, insets.getDisplayCutout().getSafeInsetLeft());
                r = Math.max(r, insets.getDisplayCutout().getSafeInsetRight());
                top = Math.max(top, insets.getDisplayCutout().getSafeInsetTop());
            }
            topBar.setPadding(Util.dp(this, 12) + r, Util.dp(this, 6) + top, Util.dp(this, 12) + l, Util.dp(this, 14));
            bottomPanel.setPadding(Util.dp(this, 12) + l, 0, Util.dp(this, 12) + r, Util.dp(this, 8) + insets.getSystemWindowInsetBottom());
            return insets;
        });
        setContentView(root);
        enterImmersive();

        // player
        // v1.19: hardware MediaCodec first (best A/V sync), FFmpeg fallback for AC3/DTS/EAC3
        DefaultRenderersFactory rf = new DefaultRenderersFactory(this) {
            @Override
            protected AudioSink buildAudioSink(android.content.Context context, boolean enableFloatOutput, boolean enableAudioTrackPlaybackParams) {
                return new DefaultAudioSink.Builder(context)
                        .setEnableFloatOutput(enableFloatOutput)
                        .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                        .setAudioProcessors(new androidx.media3.common.audio.AudioProcessor[]{new AudioDelayProcessor(audioDelayMs)})
                        .build();
            }

            /** v1.24: there is no second engine any more, so FFmpeg is the built-in last resort.
             *  It is added after the phone's own decoder, which keeps the hardware path first and
             *  only falls to FFmpeg when the phone says it cannot decode the stream. */
            @Override
            protected void buildVideoRenderers(android.content.Context context, int extensionRendererMode,
                    androidx.media3.exoplayer.mediacodec.MediaCodecSelector mediaCodecSelector, boolean enableDecoderFallback,
                    android.os.Handler eventHandler,
                    androidx.media3.exoplayer.video.VideoRendererEventListener eventListener,
                    long allowedVideoJoiningTimeMs,
                    java.util.ArrayList<androidx.media3.exoplayer.Renderer> out) {
                super.buildVideoRenderers(context, extensionRendererMode, mediaCodecSelector, enableDecoderFallback,
                        eventHandler, eventListener, allowedVideoJoiningTimeMs, out);
                if (extensionRendererMode == DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF) return;
                if (!Prefs.bool(PlayerActivity.this, "ffmpeg_video", false)) return; // v1.26: opt-in, it can starve a slow phone
                try {
                    out.add(new androidx.media3.decoder.ffmpeg.ExperimentalFfmpegVideoRenderer(
                            allowedVideoJoiningTimeMs, eventHandler, eventListener, 50));
                } catch (Throwable ignored) {}
            }
        }
                .setEnableDecoderFallback(true)
                .setExtensionRendererMode(Prefs.maxFormats(this) ? DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER : DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON);
        player = new ExoPlayer.Builder(this, rf)
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
                .setHandleAudioBecomingNoisy(true)
                .build();
        claimPlayback(); // v1.21: an older player instance must not keep playing under this one
        player.setPauseAtEndOfMediaItems(true); // v1.31: no silent jump to the next file
        playerView.setPlayer(player);
        playerView.setUseController(false);
        applyResize(false); // v1.23: the saved picture size follows him from video to video
        syncPipParams(); // v1.36: register the auto-enter state with the system
        for (Uri u : items) player.addMediaItem(MediaItem.fromUri(u));
        int startIdx = Math.max(0, Math.min(index, items.size() - 1));
        player.seekTo(startIdx, savedPos(startIdx));
        player.addListener(new Player.Listener() {
            @Override public void onMediaItemTransition(MediaItem m, int reason) {
                audioDelayMs.set(loadAudioDelay());
                updateTitle(); resetZoom();
                refreshPipActions();
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && repIdx == 4) player.pause();
                if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) { long sp0 = savedPos(player.getCurrentMediaItemIndex()); if (sp0 > 0) player.seekTo(sp0); }
                endPromptShown = false; // v1.31: a new file can end on its own again
            }
            @Override public void onPlaybackStateChanged(int st) { if (st == Player.STATE_ENDED) clearPos(player.getCurrentMediaItemIndex()); }
            @Override public void onPlayerError(PlaybackException e) {
                if (isFinishing() || vlcHandOff) return;
                // v1.31: leave a trail a report can use - extension, codec and error code, never the path
                try {
                    String codec = "?";
                    for (Tracks.Group g : player.getCurrentTracks().getGroups()) {
                        if (g.getType() == C.TRACK_TYPE_VIDEO && g.length > 0 && g.getTrackFormat(0).sampleMimeType != null) {
                            codec = g.getTrackFormat(0).sampleMimeType;
                            break;
                        }
                    }
                    Diag.fail(PlayerActivity.this, "engine=native ext=" + VlcActivity.extOf(items.get(Math.max(0, player.getCurrentMediaItemIndex())))
                            + " codec=" + codec + " err=" + e.getErrorCodeName());
                } catch (Throwable ignored) {
                }
                // v1.26: if the native engine cannot play it, hand the file to VLC instead of failing
                if (Prefs.bool(PlayerActivity.this, "use_vlc", true) && player != null) {
                    final int i = player.getCurrentMediaItemIndex();
                    final long p = player.getCurrentPosition();
                    if (i >= 0 && i < items.size()) {
                        vlcHandOff = true;
                        Diag.session(PlayerActivity.this, "engine=native handoff pos=" + p + " dur=" + (player.getDuration() == C.TIME_UNSET ? 0 : player.getDuration()) + " err=" + e.getErrorCodeName());
                        Toast.makeText(PlayerActivity.this, "المحرك الداخلي مقدرش يكمّل — كمّلنا بالمحرك الاحتياطي من الدقيقة " + (p / 60000), Toast.LENGTH_LONG).show();
                        ui.post(() -> { if (!isFinishing()) launchVlc(i, p); });
                        return;
                    }
                }
                Toast.makeText(PlayerActivity.this, "مقدرتش أشغل الملف ده: الصيغة أو الكودك مش مدعوم", Toast.LENGTH_LONG).show();
            }
            @Override public void onVideoSizeChanged(androidx.media3.common.VideoSize s) { }
        });
        player.addListener(new Player.Listener() {
            @Override public void onAudioSessionIdChanged(int id) { initEnhancer(id); }
        });
        initEnhancer(player.getAudioSessionId());
        audioDelayMs.set(loadAudioDelay());
        player.prepare();
        sleep.setListener(reason -> { if (!isFinishing() && player != null) onSleepFired(reason); });
        if (sleep.armed()) {
            if (sleep.kind() == SleepTimer.END_OF_VIDEO) player.setPauseAtEndOfMediaItems(true);
            refreshSleepUi();
        }
        player.setPlayWhenReady(true);
        updateTitle();
        setupGestures();
        setupBottomControls();
        if (Prefs.rememberBrightness(this) && Prefs.savedBrightness(this) > 0) brightness = Prefs.savedBrightness(this);
        applyBrightness();
        try { registerPipReceiver(); } catch (Throwable ignored) {}
        showControls();
        // v1.12: apply the saved rotation mode from the start (default auto-follow) — it no longer needs re-enabling per video
        rotMode = Prefs.integer(this, "rot_mode", 0);
        applyRot(false);
        shotOn = Prefs.bool(this, "shot_btn", false);
        updateShotBtn();
        maybeShowDiagBanner();
        maybeShowShotHint();
        Diag.crumb(this, "player.onCreate.end");
    }

    // ---------------------------------------------------------------- switching videos
    /** v1.21: the newest player instance owns playback. An older instance left in the back stack or
     *  shrunk into the small window must stop, otherwise its sound keeps playing under the new video. */
    private static PlayerActivity live;
    private String lastRequestKey = "";

    private void claimPlayback() {
        PlayerActivity old = live;
        live = this;
        if (old != null && old != this) old.stopForHandoff();
    }

    private void stopForHandoff() {
        bgOn = false;
        try { if (player != null) { player.pause(); player.stop(); } } catch (Throwable ignored) {}
        try { stopService(new Intent(this, BgService.class)); } catch (Throwable ignored) {}
        finish();
    }

    /** v1.21: a second "open video" request that arrives while the player is already running (a video
     *  picked in the gallery or in the app's list while this one plays, or picked from the small window)
     *  now replaces what is playing. Before, the intent arrived and nothing read it, so the first video
     *  kept playing and the second never started. */
    @Override
    protected void onNewIntent(Intent in) {
        super.onNewIntent(in);
        if (in == null) return;
        OpenRequest req = OpenRequest.from(in);
        if (req.isEmpty()) return; // e.g. the background-playback notification, which only comes back to the player
        setIntent(in); // keep the newest video as the activity's intent, so a restart replays it
        if (req.key().equals(lastRequestKey)) return; // the same request again, nothing to switch
        applyRequest(req);
    }

    private void applyRequest(OpenRequest req) {
        if (player == null || req.isEmpty()) return;
        lastRequestKey = req.key();
        savePos();
        if (shouldUseVlc(req.items.get(Math.max(0, Math.min(req.index, req.items.size() - 1))))) {
            items.clear();
            items.addAll(req.items);
            player.stop();
            launchVlc(Math.max(0, Math.min(req.index, items.size() - 1)), 0);
            return;
        }
        player.stop();
        player.clearMediaItems();
        items.clear();
        items.addAll(req.items);
        int idx = req.index;
        if (req.external && items.size() == 1) idx = expandToFolder(items.get(0));
        idx = Math.max(0, Math.min(idx, items.size() - 1));
        for (Uri u : items) player.addMediaItem(MediaItem.fromUri(u));
        player.seekTo(idx, savedPos(idx));
        player.prepare();
        player.setPlayWhenReady(true);
        audioDelayMs.set(loadAudioDelay());
        updateTitle();
        resetZoom();
        refreshPipActions();
        applyBrightness();
        showControls();
        Diag.crumb(this, "player.switch");
    }

    /** v1.21: put the chosen brightness back on the window. The system drops the window brightness
     *  when the player is shrunk into the small window and when it comes back full screen, so a
     *  brightness Sam had already lowered jumped back to the phone's own level. In the small window
     *  the display brightness is the system's call, so there the picture itself is dimmed. */
    private void applyBrightness() {
        boolean pip = Build.VERSION.SDK_INT >= 24 && isInPictureInPictureMode();
        try {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.screenBrightness = (!pip && brightness > 0f) ? brightness : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
            getWindow().setAttributes(lp);
        } catch (Throwable ignored) {}
        if (brightScrim != null) {
            float a = pip ? scrimAlphaFor(brightness) : 0f;
            brightScrim.setAlpha(a);
            brightScrim.setVisibility(a > 0f ? View.VISIBLE : View.GONE);
        }
    }

    /** How strong the black overlay has to be to reproduce the chosen brightness when the system owns
     *  the display brightness (the small window). 0 means no overlay at all. */
    static float scrimAlphaFor(float brightness) {
        if (brightness <= 0f || brightness >= 0.99f) return 0f;
        return Math.max(0f, Math.min(0.95f, 1f - brightness));
    }

    // test hooks (package-private): the switch path has to be checkable without a phone
    int testItemCount() { return items.size(); }
    String testItemUri(int i) { return i >= 0 && i < items.size() ? items.get(i).toString() : null; }
    LinearLayout testBottomRow() { return bottomRow; }
    LinearLayout testBottomPanel() { return bottomPanel; }
    int testResizeMode() { return playerView == null ? -1 : playerView.getResizeMode(); }
    int testSeekStep() { return seekStepSec(); }
    boolean testRoutesToVlc(String name) { return needsVlcFor(name); }
    boolean testShouldUseVlc(Uri u) { return shouldUseVlc(u); }
    void testSetPerFileVlc(Uri u, boolean on) { setPerFileVlc(u, on); }
    boolean testPlayerReleased() { return player == null; }
    int testCurrentIndex() { return player == null ? -1 : player.getCurrentMediaItemIndex(); } // v1.37
    /** v1.23: what the ✕ on the small window must do. */
    void testClosePip() { onPipWindowClosed(); }
    LinearLayout testTopBar() { return topBar; }

    // ---------------------------------------------------------------- UI building
    private ImageView iconBtn(int res, View.OnClickListener l) {
        ImageView iv = new ImageView(this);
        iv.setImageResource(res);
        int p = Util.dp(this, 10);
        iv.setPadding(p, p, p, p);
        iv.setBackground(Ui.pill(this, Color.argb(140, 36, 36, 46))); // v1.29: tonal container
        iv.setColorFilter(Ui.ON_SURFACE);
        iv.setOnClickListener(l);
        Ui.pressSpring(iv);
        // v1.22: 46dp targets with a real gap - Sam saw the controls stuck together at 36dp with no space
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Util.dp(this, 46), Util.dp(this, 46));
        lp.setMargins(Util.dp(this, 4), 0, Util.dp(this, 4), 0);
        iv.setLayoutParams(lp);
        return iv;
    }

    private void buildTopBar() { buildControls(); }

    private void buildIndicator() {
        indicator = new TextView(this);
        indicator.setTextColor(Ui.ON_SURFACE);
        indicator.setTextSize(TypedValue.COMPLEX_UNIT_SP, Ui.TITLE_LARGE);
        indicator.setTypeface(Ui.medium(this));
        indicator.setGravity(Gravity.CENTER);
        indicator.setBackground(Ui.pill(this, Color.argb(220, 36, 36, 46)));
        indicator.setPadding(Util.dp(this, 22), Util.dp(this, 12), Util.dp(this, 22), Util.dp(this, 12));
        indicator.setVisibility(View.GONE);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        root.addView(indicator, lp);
    }

    private void buildLockOverlay() {
        lockOverlay = new FrameLayout(this);
        lockOverlay.setVisibility(View.GONE);
        lockOverlay.setClickable(true);
        lockOverlay.setOnClickListener(v -> {
            unlockBtn.setVisibility(View.VISIBLE);
            ui.removeCallbacks(hideUnlock);
            ui.postDelayed(hideUnlock, 2500);
        });
        unlockBtn = new ImageView(this);
        unlockBtn.setImageResource(R.drawable.ic_lock);
        int p = Util.dp(this, 16);
        unlockBtn.setPadding(p, p, p, p);
        unlockBtn.setBackground(Util.circle(Util.ACCENT));
        unlockBtn.setVisibility(View.GONE);
        unlockBtn.setOnClickListener(v -> setLocked(false));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Util.dp(this, 62), Util.dp(this, 62), Gravity.CENTER_VERTICAL | Gravity.START);
        lp.setMargins(Util.dp(this, 28), 0, Util.dp(this, 28), 0);
        lockOverlay.addView(unlockBtn, lp);
        TextView hint = new TextView(this);
        hint.setText("الشاشة مقفولة، دوس على الشاشة وبعدين على القفل عشان تفتح");
        hint.setTextColor(Color.parseColor("#99FFFFFF"));
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        hint.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        hp.bottomMargin = Util.dp(this, 14);
        lockOverlay.addView(hint, hp);
        root.addView(lockOverlay, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private final Runnable hideUnlock = () -> unlockBtn.setVisibility(View.GONE);
    private final Runnable hideIndicator = () -> indicator.setVisibility(View.GONE);

    private void showIndicator(String s) {
        indicator.setText(s);
        indicator.setVisibility(View.VISIBLE);
        ui.removeCallbacks(hideIndicator);
        ui.postDelayed(hideIndicator, 900);
    }

    private void enterImmersive() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
    }

    @Override
    public void onWindowFocusChanged(boolean f) {
        super.onWindowFocusChanged(f);
        if (f && (locked || !controlsShown)) enterImmersive();
    }

    // ---------------------------------------------------------------- gestures
    private View surface() { return playerView.getVideoSurfaceView(); }

    private void applyZoom() {
        View s = surface();
        if (s == null) return;
        s.setScaleX(mirror ? -zoom : zoom);
        s.setScaleY(zoom);
        float maxX = s.getWidth() * (zoom - 1) / 2f, maxY = s.getHeight() * (zoom - 1) / 2f;
        panX = Math.max(-maxX, Math.min(maxX, panX));
        panY = Math.max(-maxY, Math.min(maxY, panY));
        s.setTranslationX(zoom > 1 ? panX : 0);
        s.setTranslationY(zoom > 1 ? panY : 0);
    }

    private void resetZoom() { zoom = 1f; panX = panY = 0; applyZoom(); }

    private void setupGestures() {
        scaleDet = new ScaleGestureDetector(this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector d) {
                zoom = Math.max(1f, Math.min(5f, zoom * d.getScaleFactor()));
                applyZoom();
                showIndicator(String.format(Locale.US, "🔍 %d%%", Math.round(zoom * 100)));
                return true;
            }
        });
        gestureDet = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public void onLongPress(MotionEvent e) {
                if (speedHold || player == null) return;
                // v1.36: anywhere on the picture, not the right half only, and a short buzz so the
                // speed change is felt without looking at the screen
                speedHold = true;
                prevSpeed = player.getPlaybackParameters().speed;
                player.setPlaybackParameters(new PlaybackParameters(2f));
                buzz();
                showIndicator("⏩ سرعة 2X طول ما إيدك على الشاشة");
            }
            @Override public boolean onSingleTapConfirmed(MotionEvent e) { setControlsVisible(!controlsShown); return true; }
            @Override public boolean onDoubleTap(MotionEvent e) {
                if (zoom > 1.01f) { resetZoom(); return true; }
                float x = e.getX() / Math.max(1, playerView.getWidth());
                if (x < 0.3f) { player.seekTo(Math.max(0, player.getCurrentPosition() - seekStepMs())); showIndicator("⏪ " + seekStepSec() + " ث"); }
                else if (x > 0.7f) { player.seekTo(player.getCurrentPosition() + seekStepMs()); showIndicator(seekStepSec() + " ث ⏩"); }
                else { if (player.isPlaying()) player.pause(); else player.play(); }
                return true;
            }
            @Override public boolean onScroll(MotionEvent e1, MotionEvent e2, float dx, float dy) {
                if (e1 == null || scaleDet.isInProgress()) return false;
                if (mode == MODE_NONE) {
                    if (zoom > 1.01f) mode = MODE_PAN;
                    else {
                        float tx = e2.getX() - e1.getX(), ty = e2.getY() - e1.getY();
                        if (Math.abs(tx) < Util.dp(PlayerActivity.this, 12) && Math.abs(ty) < Util.dp(PlayerActivity.this, 12)) return false;
                        if (Math.abs(ty) > Math.abs(tx)) mode = e1.getX() < playerView.getWidth() / 2f ? MODE_BRIGHT : MODE_VOL;
                        else { mode = MODE_SEEK; seekStart = player.getCurrentPosition(); }
                        if (mode == MODE_VOL) volAcc = 0;
                    }
                }
                int h = Math.max(1, playerView.getHeight());
                switch (mode) {
                    case MODE_PAN: panX -= dx; panY -= dy; applyZoom(); break;
                    case MODE_BRIGHT: {
                        if (brightness < 0) {
                            brightness = getWindow().getAttributes().screenBrightness;
                            if (brightness < 0) {
                                try { brightness = Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS) / 255f; }
                                catch (Exception ex) { brightness = 0.5f; }
                            }
                        }
                        brightness = Math.max(0.01f, Math.min(1f, brightness + dy / h * 1.2f));
                        WindowManager.LayoutParams lp = getWindow().getAttributes();
                        lp.screenBrightness = brightness;
                        getWindow().setAttributes(lp);
                        if (Prefs.rememberBrightness(PlayerActivity.this)) Prefs.saveBrightness(PlayerActivity.this, brightness);
                        showIndicator("☀ " + Math.round(brightness * 100) + "%");
                        break;
                    }
                    case MODE_VOL: {
                        int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                        volAcc += dy / h * 1.3f * max;
                        int step = (int) volAcc;
                        if (step != 0) {
                            volAcc -= step;
                            int cur0 = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
                            if (step > 0 && cur0 >= max) setBoost(boostPct + Math.round(step * 100f / Math.max(1, max)));
                            else if (step < 0 && boostPct > 100) setBoost(boostPct + Math.round(step * 100f / Math.max(1, max)));
                            else audio.setStreamVolume(AudioManager.STREAM_MUSIC, Math.max(0, Math.min(max, cur0 + step)), 0);
                        }
                        int cur = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
                        if (boostPct > 100) showIndicator("🔊 " + boostPct + "% (تقوية)");
                        else showIndicator((cur == 0 ? "🔇 " : "🔊 ") + Math.round(cur * 100f / max) + "%");
                        break;
                    }
                    case MODE_SEEK: {
                        long dur = player.getDuration() == C.TIME_UNSET ? 0 : player.getDuration();
                        float tx = e2.getX() - e1.getX();
                        seekTarget = Math.max(0, Math.min(dur, seekStart + (long) (tx / playerView.getWidth() * 120000)));
                        showIndicator(Util.formatTime(seekTarget) + (tx >= 0 ? " ⏩" : " ⏪"));
                        break;
                    }
                }
                return true;
            }
        });
        playerView.setOnTouchListener((v, ev) -> {
            if (locked) return true;
            if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) mode = MODE_NONE;
            scaleDet.onTouchEvent(ev);
            gestureDet.onTouchEvent(ev);
            int a = ev.getActionMasked();
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                if (speedHold) {
                    speedHold = false;
                    player.setPlaybackParameters(new PlaybackParameters(prevSpeed));
                    showIndicator("رجعت السرعة العادية");
                    mode = MODE_NONE;
                    return true;
                }
                if (mode == MODE_SEEK) player.seekTo(seekTarget);
                boolean consumed = mode != MODE_NONE;
                mode = MODE_NONE;
                return true;
            }
            return true;
        });
    }

    // ---------------------------------------------------------------- actions
    private void updateTitle() {
        if (player == null) return;
        int i = player.getCurrentMediaItemIndex();
        if (i < 0 || i >= items.size()) return;
        Vid v = Util.describe(this, items.get(i));
        titleView.setText(v.name == null ? "" : v.name);
    }

    // v1.19: manual A/V sync correction, in ms (+ sound later, - sound earlier), per file
    private final java.util.concurrent.atomic.AtomicInteger audioDelayMs = new java.util.concurrent.atomic.AtomicInteger(0);

    private Vid current() {
        int i = Math.max(0, Math.min(items.size() - 1, player.getCurrentMediaItemIndex()));
        return Util.describe(this, items.get(i));
    }

    /** v1.23: how far ⏪ / ⏩ and the double tap jump - Sam picks 5, 10, 15 or 20 seconds. */
    private static final int[] SEEK_STEPS = {5, 10, 15, 20};

    private int seekStepSec() {
        int v = Prefs.integer(this, "seek_step", 5);
        return (v == 10 || v == 15 || v == 20) ? v : 5;
    }

    private int seekStepMs() { return seekStepSec() * 1000; }

    /** v1.23: pick the skip size, saved for the next launch. */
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
            rebuildTransport();
            showIndicator("الخطوة بقت " + SEEK_STEPS[w] + " ثواني");
        }).show();
    }

    /** v1.23: put the saved picture size back on the player. */
    private void applyResize(boolean announce) {
        int i = Math.max(0, Math.min(2, Prefs.integer(this, "resize_mode", 0)));
        if (playerView != null) playerView.setResizeMode(RESIZE_MODES[i]);
        if (announce) showIndicator(RESIZE_NAMES[i]);
    }

    private void setResize(int i) {
        i = Math.max(0, Math.min(2, i));
        Prefs.sp(this).edit().putInt("resize_mode", i).putInt("vlc_scale_custom", -1).apply();
        resetZoom();
        applyResize(true);
        refreshOptionState();
    }

    /** v1.27: one tap cycles the picture size, the way it worked before 1.23. The named chooser is a long press. */
    private void cycleResize() {
        int next = (Math.max(0, Math.min(2, Prefs.integer(this, "resize_mode", 0))) + 1) % RESIZE_MODES.length;
        setResize(next);
    }

    /** v1.23: a named chooser, kept on a long press so nothing is lost. */
    private void resizeDialog() {
        int cur = Math.max(0, Math.min(2, Prefs.integer(this, "resize_mode", 0)));
        dlg().setTitle("حجم الصورة").setSingleChoiceItems(RESIZE_NAMES, cur, (d, w) -> { d.dismiss(); setResize(w); }).show();
    }


    private void setLocked(boolean l) {
        locked = l;
        if (l) {
            setControlsVisible(false);
            lockOverlay.setVisibility(View.VISIBLE);
            unlockBtn.setVisibility(View.VISIBLE);
            ui.removeCallbacks(hideUnlock);
            ui.postDelayed(hideUnlock, 2500);
            enterImmersive();
        } else {
            lockOverlay.setVisibility(View.GONE);
            setControlsVisible(true);
            showIndicator("اتفتحت الشاشة");
        }
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        resetZoom();
        applyResize(false);   // v1.23: a new orientation keeps the chosen picture size
        rebuildTransport();   // v1.23: and holds a different number of controls
        applyBrightness(); // v1.21
        if (!locked) showControls();
        enterImmersive();
    }

    @Override protected void onResume() {
        super.onResume();
        resumeInPip = false;
        applyBrightness(); // v1.21: the window brightness does not survive leaving and returning to the player
        if (!locked && controlsGroup != null) showControls();
    }

    @Override
    public void onBackPressed() {
        if (sheetOpen) { closeSheet(); return; }
        if (locked) { showIndicator("الشاشة مقفولة"); return; }
        super.onBackPressed();
    }

    private AlertDialog.Builder dlg() {
        return Ui.dialog(this); // v1.29: Material 3 dialog shape, colour and type
    }

    private void showMenu() {
        final android.app.Dialog d = new android.app.Dialog(this, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setBackground(Util.round(Util.CARD, Util.dp(this, 22)));
        box.setPadding(Util.dp(this, 10), Util.dp(this, 12), Util.dp(this, 10), Util.dp(this, 12));
        // v1.13: the screenshot row IS the overlay toggle (no direct capture from the menu);
        // per-tap capture happens on the floating camera button or the chip
        String[] labels = {"مكان الملف", "تغيير الاسم", "نقل لمجلد تاني", "نسخ لمجلد تاني", "مشاركة الفيديو",
                "لقطة الشاشة: " + (Prefs.bool(this, "shot_btn", false) ? "الكاميرا ظاهرة ✅" : "مقفولة"),
                "ترتيب التالي والسابق",
                "قفل الشاشة", "تقوية الصوت",
                "مزامنة الصوت: " + formatDelay(loadAudioDelay())};
        int[] icons = {R.drawable.ic_folder, R.drawable.ic_edit, R.drawable.ic_folder, R.drawable.ic_copy, R.drawable.ic_share, R.drawable.ic_camera, R.drawable.ic_playlist, R.drawable.ic_lock, R.drawable.ic_volume, R.drawable.ic_headset};
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Util.dp(this, 14), Util.dp(this, 14), Util.dp(this, 14), Util.dp(this, 14));
            ImageView ic = new ImageView(this);
            ic.setImageResource(icons[i]);
            ic.setBackground(Util.circle(Util.ACCENT));
            int p = Util.dp(this, 8);
            ic.setPadding(p, p, p, p);
            row.addView(ic, new LinearLayout.LayoutParams(Util.dp(this, 38), Util.dp(this, 38)));
            TextView t = new TextView(this);
            t.setText(labels[i]);
            t.setTextColor(Color.WHITE);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            t.setPadding(Util.dp(this, 14), 0, 0, 0);
            row.addView(t);
            row.setOnClickListener(v -> {
                d.dismiss();
                if (idx == 0) showLocation();
                else if (idx == 1) renameDialog();
                else if (idx == 2) moveCurrentDialog();
                else if (idx == 3) copyCurrentDialog();
                else if (idx == 4) shareCurrent();
                else if (idx == 5) toggleShotButton();
                else if (idx == 6) navOrderDialog();
                else if (idx == 7) setLocked(true);
                else if (idx == 8) boostDialog();
                else audioDelayDialog();
            });
            box.addView(row, new LinearLayout.LayoutParams(Util.dp(this, 280), ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        d.setContentView(box);
        if (d.getWindow() != null) {
            d.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            d.getWindow().setGravity(Gravity.TOP | Gravity.END);
            WindowManager.LayoutParams lp = d.getWindow().getAttributes();
            lp.y = Util.dp(this, 64);
            lp.x = Util.dp(this, 12);
            d.getWindow().setAttributes(lp);
        }
        d.show();
    }

    private void showLocation() {
        Vid v = current();
        String msg = v.path != null ? v.path : "المسار مش متاح (الملف جاي من تطبيق تاني أو مصدر محمي)\n" + v.uri;
        dlg().setTitle("مكان الملف").setMessage(msg)
                .setPositiveButton("تمام", null)
                .setNeutralButton("نسخ", (a, b) -> {
                    android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("path", msg));
                    Toast.makeText(this, "اتنسخ", Toast.LENGTH_SHORT).show();
                }).show();
    }

    private void showInfo() {
        Vid v = current();
        Format f = player.getVideoFormat();
        int w = 0, h = 0;
        String codec = "", fps = "", bitrate = "";
        if (f != null) {
            w = f.width; h = f.height;
            if (f.sampleMimeType != null) codec = f.sampleMimeType.replace("video/", "");
            if (f.frameRate > 0) fps = String.format(Locale.US, "%.0f", f.frameRate);
            if (f.bitrate > 0) bitrate = String.format(Locale.US, "%.1f Mbps", f.bitrate / 1000000.0);
        }
        long dur = player.getDuration() == C.TIME_UNSET ? 0 : player.getDuration();
        if (w == 0) {
            try {
                MediaMetadataRetriever r = new MediaMetadataRetriever();
                r.setDataSource(this, v.uri);
                String sw = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH);
                String sh = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT);
                if (sw != null && sh != null) { w = Integer.parseInt(sw); h = Integer.parseInt(sh); }
                r.release();
            } catch (Exception ignored) {}
        }
        StringBuilder sb = new StringBuilder();
        sb.append("الاسم: ").append(v.name).append("\n\n");
        if (w > 0) {
            sb.append("الجودة: ").append(Util.qualityLabel(w, h)).append("\n");
            sb.append("الأبعاد: ").append(w).append(" × ").append(h).append("  (").append(Util.aspectLabel(w, h)).append(")\n");
        } else sb.append("الجودة: لسه مش معروفة\n");
        if (!fps.isEmpty()) sb.append("الفريمات: ").append(fps).append(" fps\n");
        if (!codec.isEmpty()) sb.append("الكودك: ").append(codec).append("\n");
        if (!bitrate.isEmpty()) sb.append("معدل البيانات: ").append(bitrate).append("\n");
        if (dur > 0) sb.append("المدة: ").append(Util.formatTime(dur)).append("\n");
        sb.append("الحجم: ").append(Util.formatSize(v.size)).append("\n");
        sb.append("المسار: ").append(v.path != null ? v.path : "مش متاح");
        dlg().setTitle("معلومات الفيديو").setMessage(sb.toString()).setPositiveButton("تمام", null).show();
    }

    private boolean ensureWriteAccess() {
        if (Build.VERSION.SDK_INT >= 30) {
            if (!Environment.isExternalStorageManager()) {
                dlg().setTitle("محتاج إذن الوصول لكل الملفات")
                        .setMessage("عشان أغيّر اسم الملف لازم تدي التطبيق إذن «الوصول لكل الملفات». هتتفتح الإعدادات، فعّله وارجع.")
                        .setPositiveButton("افتح الإعدادات", (a, b) -> {
                            try {
                                startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + getPackageName())));
                            } catch (Exception e) {
                                startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
                            }
                        }).setNegativeButton("إلغاء", null).show();
                return false;
            }
        } else if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE}, 9);
            return false;
        }
        return true;
    }

    private void renameDialog() {
        final Vid v = current();
        if (v.path == null) { Toast.makeText(this, "مقدرش أغيّر اسم الملف ده لأن مساره مش متاح", Toast.LENGTH_LONG).show(); return; }
        if (!ensureWriteAccess()) return;
        final File old = new File(v.path);
        String name = old.getName();
        int dot = name.lastIndexOf('.');
        final String ext = dot > 0 ? name.substring(dot) : "";
        String base = dot > 0 ? name.substring(0, dot) : name;
        final EditText et = new EditText(this);
        et.setText(base);
        et.setSelectAllOnFocus(true);
        et.setInputType(InputType.TYPE_CLASS_TEXT);
        et.setTextColor(Color.WHITE);
        FrameLayout fl = new FrameLayout(this);
        fl.setPadding(Util.dp(this, 20), Util.dp(this, 8), Util.dp(this, 20), 0);
        fl.addView(et);
        dlg().setTitle("تغيير الاسم").setView(fl)
                .setPositiveButton("حفظ", (a, b) -> {
                    String nn = et.getText().toString().trim().replaceAll("[\\\\/:*?\"<>|]", "_");
                    if (nn.isEmpty()) return;
                    File dest = new File(old.getParentFile(), nn + ext);
                    if (dest.exists()) { Toast.makeText(this, "فيه ملف بنفس الاسم", Toast.LENGTH_LONG).show(); return; }
                    long pos = player.getCurrentPosition();
                    int idx = player.getCurrentMediaItemIndex();
                    if (!old.renameTo(dest)) {
                        Toast.makeText(this, "الاسم ماتغيّرش. أندرويد منع العملية على الملف ده", Toast.LENGTH_LONG).show();
                        return;
                    }
                    MediaScannerConnection.scanFile(this, new String[]{old.getAbsolutePath(), dest.getAbsolutePath()}, null,
                            (path, uri) -> ui.post(() -> {
                                if (uri != null && path.equals(dest.getAbsolutePath())) {
                                    items.set(idx, uri);
                                    player.replaceMediaItem(idx, MediaItem.fromUri(uri));
                                    player.seekTo(idx, pos);
                                    updateTitle();
                                }
                            }));
                    Toast.makeText(this, "الاسم اتغيّر", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("إلغاء", null).show();
    }

    // v1.12: optional persistent screenshot button over the video (toggle from the ⋮ menu)
    private ImageView shotBtn;
    private boolean shotOn = false;

    private void toggleShotButton() {
        shotOn = !Prefs.bool(this, "shot_btn", false);
        try { Prefs.sp(this).edit().putBoolean("shot_btn", shotOn).apply(); } catch (Throwable ignored) {}
        updateShotBtn();
        Toast.makeText(this, shotOn ? "زرار اللقطة ظاهر فوق الفيديو — كل دوسة بتاخد صورة" : "زرار اللقطة اتقفل", Toast.LENGTH_LONG).show();
    }

    private void updateShotBtn() {
        try {
            if (shotBtn == null) {
                shotBtn = new ImageView(this);
                shotBtn.setImageResource(R.drawable.ic_camera);
                int p = Util.dp(this, 12);
                shotBtn.setPadding(p, p, p, p);
                shotBtn.setBackground(Util.circle(Color.parseColor("#55000000")));
                shotBtn.setOnClickListener(v -> screenshot());
                // v1.14: Sam's reference placement - ON the video frame, top-right corner
                // (absolute RIGHT: the root is RTL, so END would land on the left)
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Util.dp(this, 52), Util.dp(this, 52), Gravity.TOP | Gravity.RIGHT);
                lp.topMargin = Util.dp(this, 92);
                lp.rightMargin = Util.dp(this, 12);
                root.addView(shotBtn, lp);
            }
            shotBtn.setVisibility(shotOn ? View.VISIBLE : View.GONE);
        } catch (Throwable ignored) {}
    }

    /** v1.14: the player is the screen reachable while the launcher icon is broken.
     *  If a crash report exists, offer one-tap sharing here. Dismiss snoozes for 24h. */
    private void maybeShowDiagBanner() {
        try {
            final java.io.File f = new java.io.File(getFilesDir(), "crash.log");
            if (!f.exists() || f.length() == 0) return;
            long dismissed = Prefs.lng(this, "diag_banner_at", 0);
            if (System.currentTimeMillis() - dismissed < 24L * 3600 * 1000 && f.lastModified() <= dismissed) return;
            final LinearLayout bar = new LinearLayout(this);
            bar.setOrientation(LinearLayout.HORIZONTAL);
            bar.setGravity(Gravity.CENTER_VERTICAL);
            bar.setBackground(Util.round(Color.parseColor("#CC7A1F1F"), Util.dp(this, 14)));
            bar.setPadding(Util.dp(this, 14), Util.dp(this, 10), Util.dp(this, 8), Util.dp(this, 10));
            TextView msg = new TextView(this);
            msg.setText("⚠️ البرنامج قفل لوحده قبل كده. ابعت التقرير للمطوّر؟");
            msg.setTextColor(Color.WHITE);
            msg.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            bar.addView(msg, new LinearLayout.LayoutParams(0, -2, 1));
            TextView send = new TextView(this);
            send.setText("إرسال");
            send.setTextColor(Color.WHITE);
            send.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            send.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            send.setPadding(Util.dp(this, 12), Util.dp(this, 6), Util.dp(this, 12), Util.dp(this, 6));
            send.setBackground(Util.round(Util.ACCENT, Util.dp(this, 12)));
            send.setOnClickListener(v -> {
                try { Prefs.sp(this).edit().putLong("diag_banner_at", System.currentTimeMillis()).apply(); } catch (Throwable ignored) {}
                Diag.share(this);
                root.removeView(bar);
            });
            bar.addView(send);
            TextView x = new TextView(this);
            x.setText("✕");
            x.setTextColor(Color.parseColor("#B9BEC9"));
            x.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            x.setPadding(Util.dp(this, 12), Util.dp(this, 6), Util.dp(this, 6), Util.dp(this, 6));
            x.setOnClickListener(v -> {
                try { Prefs.sp(this).edit().putLong("diag_banner_at", System.currentTimeMillis()).apply(); } catch (Throwable ignored) {}
                root.removeView(bar);
            });
            bar.addView(x);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            lp.setMargins(Util.dp(this, 16), Util.dp(this, 80), Util.dp(this, 16), 0);
            root.addView(bar, lp);
        } catch (Throwable ignored) {}
    }

    // ---------------------------------------------------------------- v1.15 move
    private void moveCurrentDialog() {
        Vid v = current();
        if (v == null || v.path == null) {
            Toast.makeText(this, "مسار الملف مش متاح (جاي من تطبيق تاني أو مصدر محمي)", Toast.LENGTH_LONG).show();
            return;
        }
        moveDialog(java.util.Collections.singletonList(new File(v.path)));
    }

    /** v1.16: file-manager-style picker - browse ANY folder on the device from the storage root. */
    private void moveDialog(final java.util.List<File> sources) {
        FolderPicker.show(this, "نقل الفيديو إلى:", dir -> doMove(sources, dir));
    }

    /** v1.16: copy the current video anywhere; the original stays in place. */
    private void copyCurrentDialog() {
        Vid v = current();
        if (v == null || v.path == null) {
            Toast.makeText(this, "مسار الملف مش متاح (جاي من تطبيق تاني أو مصدر محمي)", Toast.LENGTH_LONG).show();
            return;
        }
        FolderPicker.show(this, "نسخ الفيديو إلى:", dir -> doCopy(java.util.Collections.singletonList(new File(v.path)), dir));
    }

    private void doCopy(final java.util.List<File> sources, final File dest) {
        Toast.makeText(this, "بيتم النسخ...", Toast.LENGTH_SHORT).show();
        new Thread(() -> Move.copy(this, sources, dest, (ok, fail) -> ui.post(() -> {
            if (fail == 0) {
                Toast.makeText(this, "اتنسخ لـ \"" + dest.getName() + "\" - الأصل مكانه", Toast.LENGTH_LONG).show();
            } else {
                Toast.makeText(this, "النسخ فشل - أندرويد منع العملية أو الملف موجود بنفس الاسم. فعّل صلاحية «كل الملفات» من إعدادات التطبيق", Toast.LENGTH_LONG).show();
            }
        }))).start();
    }

    /** v1.19: per-file audio delay, remembered so a fixed file stays fixed. */
    private String delayKey() {
        Vid v = current();
        if (v == null) return null;
        String k = v.path != null ? v.path : (v.uri != null ? v.uri.toString() : null);
        return k == null ? null : "adl_" + k.hashCode();
    }

    private int loadAudioDelay() {
        String k = delayKey();
        return k == null ? 0 : Prefs.integer(this, k, 0);
    }

    static String formatDelay(int ms) {
        if (ms == 0) return "مظبوطة (0)";
        return (ms > 0 ? "+" : "-") + Math.abs(ms) + " مللي ثانية";
    }

    /** v1.19: manual A/V sync control, 50 ms steps, +/- 2 seconds max. */
    private void audioDelayDialog() {
        if (delayKey() == null) {
            Toast.makeText(this, "مش قادر أحدد الفيديو ده", Toast.LENGTH_SHORT).show();
            return;
        }
        final android.app.Dialog d = new android.app.Dialog(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(Util.round(Util.CARD, Util.dp(this, 18)));
        box.setPadding(Util.dp(this, 18), Util.dp(this, 18), Util.dp(this, 18), Util.dp(this, 14));

        TextView t = new TextView(this);
        t.setText("مزامنة الصوت مع الصورة");
        t.setTextColor(Color.WHITE);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        box.addView(t);

        TextView sub = new TextView(this);
        sub.setText("لو الصوت سابق الصورة، زوّد القيمة. لو الصوت متأخر عن الصورة، قلّلها. القيمة بتتحفظ للفيديو ده بس.");
        sub.setTextColor(Color.parseColor("#8A90A0"));
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        sub.setLineSpacing(0, 1.15f);
        sub.setPadding(0, Util.dp(this, 6), 0, Util.dp(this, 14));
        box.addView(sub);

        final TextView val = new TextView(this);
        val.setTextColor(Util.TEAL);
        val.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        val.setTypeface(Typeface.DEFAULT_BOLD);
        val.setGravity(Gravity.CENTER);
        val.setPadding(0, 0, 0, Util.dp(this, 12));
        box.addView(val);

        final Runnable repaint = () -> val.setText(formatDelay(audioDelayMs.get()));

        LinearLayout stepRow = new LinearLayout(this);
        stepRow.setOrientation(LinearLayout.HORIZONTAL);
        TextView minus = delayBtn("−50 مللي");
        TextView plus = delayBtn("+50 مللي");
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, Util.dp(this, 48), 1f);
        LinearLayout.LayoutParams half2 = new LinearLayout.LayoutParams(0, Util.dp(this, 48), 1f);
        half.setMargins(0, 0, Util.dp(this, 6), 0);
        half2.setMargins(Util.dp(this, 6), 0, 0, 0);
        stepRow.addView(minus, half);
        stepRow.addView(plus, half2);
        box.addView(stepRow);

        TextView reset = new TextView(this);
        reset.setText("إعادة للصفر");
        reset.setTextColor(Color.parseColor("#8A90A0"));
        reset.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        reset.setGravity(Gravity.CENTER);
        reset.setPadding(0, Util.dp(this, 14), 0, Util.dp(this, 4));
        box.addView(reset);

        final Runnable apply = () -> {
            String k = delayKey();
            if (k != null) Prefs.sp(this).edit().putInt(k, audioDelayMs.get()).apply();
            repaint.run();
            Toast.makeText(this, "مزامنة الصوت: " + formatDelay(audioDelayMs.get()), Toast.LENGTH_SHORT).show();
        };
        plus.setOnClickListener(v -> { if (audioDelayMs.get() < 2000) { audioDelayMs.addAndGet(50); apply.run(); } });
        minus.setOnClickListener(v -> { if (audioDelayMs.get() > -2000) { audioDelayMs.addAndGet(-50); apply.run(); } });
        reset.setOnClickListener(v -> { audioDelayMs.set(0); apply.run(); });

        repaint.run();
        d.setContentView(box);
        d.show();
        android.view.Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(Util.round(Util.CARD, Util.dp(this, 18)));
            w.setLayout(getResources().getDisplayMetrics().widthPixels - Util.dp(this, 48), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    private TextView delayBtn(String label) {
        TextView b = new TextView(this);
        b.setText(label);
        b.setTextColor(Color.WHITE);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setGravity(Gravity.CENTER);
        b.setBackground(Util.round(Util.ACCENT, Util.dp(this, 12)));
        return b;
    }

    /** v1.16: share the current video through any app (WhatsApp, Telegram, ...). */
    private void shareCurrent() {
        Vid v = current();
        if (v == null || v.uri == null) {
            Toast.makeText(this, "مش قادر أشارك الفيديو ده", Toast.LENGTH_LONG).show();
            return;
        }
        try {
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("video/*");
            i.putExtra(Intent.EXTRA_STREAM, v.uri);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(i, "مشاركة الفيديو"));
        } catch (Throwable t) {
            Toast.makeText(this, "مقدرتش أفتح المشاركة", Toast.LENGTH_LONG).show();
        }
    }

    private void doMove(final java.util.List<File> sources, final File dest) {
        Toast.makeText(this, "بيتم النقل...", Toast.LENGTH_SHORT).show();
        new Thread(() -> Move.perform(this, sources, dest, (ok, fail) -> ui.post(() -> {
            if (fail == 0) {
                Toast.makeText(this, "اتنقل لـ \"" + dest.getName() + "\" - هتلاقيه هناك لما تفتحه تاني", Toast.LENGTH_LONG).show();
            } else {
                Toast.makeText(this, "النقل فشل - أندرويد منع العملية. فعّل صلاحية «كل الملفات» من إعدادات التطبيق", Toast.LENGTH_LONG).show();
            }
        }))).start();
    }

    /** v1.15: one-time pointer to the camera toggle; the button is off by default per Sam's spec,
     *  and he could not find how to enable it. */
    private void maybeShowShotHint() {
        try {
            if (Prefs.bool(this, "shot_btn", false)) return;
            if (Prefs.bool(this, "shot_hint_seen", false)) return;
            Prefs.sp(this).edit().putBoolean("shot_hint_seen", true).apply();
            Toast.makeText(this, "عايز زرار الكاميرا فوق الفيديو؟ فعّله من ⋮ ← لقطة الشاشة", Toast.LENGTH_LONG).show();
        } catch (Throwable ignored) {}
    }

    /** v1.13: ordering used for Previous/Next when a video is opened from outside the app.
     *  Opens from the app's own list keep the list order; the shuffle play mode still wins when active. */
    private void navOrderDialog() {
        final String[] names = {"الأحدث الأول", "الأقدم الأول", "بالاسم أ-ي"};
        int cur = Prefs.integer(this, "nav_order", 0);
        dlg().setTitle("ترتيب التالي والسابق")
                .setSingleChoiceItems(names, cur, (dd, w) -> {
                    try { Prefs.sp(this).edit().putInt("nav_order", w).apply(); } catch (Throwable ignored) {}
                    dd.dismiss();
                    Toast.makeText(this, "ترتيب التنقل: " + names[w], Toast.LENGTH_SHORT).show();
                }).show();
    }

    /** v1.13: replace a single externally-opened file with its folder's videos (ordered by the nav_order
     *  pref). Returns the opened video's index in the expanded list, 0 when expansion is impossible
     *  (path unreadable, media permission denied, foreign provider) - playback then stays single-file. */
    private int expandToFolder(Uri single) {
        try {
            Vid self = Util.describe(this, single);
            if (self == null || self.path == null) return 0;
            java.io.File parent = new java.io.File(self.path).getParentFile();
            if (parent == null) return 0;
            final String dirPath = parent.getAbsolutePath();
            int order = Prefs.integer(this, "nav_order", 0);
            String sort = order == 1 ? MediaStore.Video.Media.DATE_ADDED + " ASC"
                    : order == 2 ? MediaStore.Video.Media.DISPLAY_NAME + " COLLATE NOCASE ASC"
                    : MediaStore.Video.Media.DATE_ADDED + " DESC";
            java.util.ArrayList<Uri> found = new java.util.ArrayList<>();
            java.util.ArrayList<String> paths = new java.util.ArrayList<>();
            try (android.database.Cursor c = getContentResolver().query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                    new String[]{MediaStore.Video.Media._ID, MediaStore.Video.Media.DATA},
                    MediaStore.Video.Media.DATA + " LIKE ?", new String[]{dirPath + "/%"}, sort)) {
                while (c != null && c.moveToNext() && found.size() < 1000) {
                    String p = c.getString(1);
                    if (p == null || p.length() <= dirPath.length() + 1) continue;
                    if (p.indexOf('/', dirPath.length() + 1) >= 0) continue; // inside a subfolder
                    found.add(android.content.ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, c.getLong(0)));
                    paths.add(p);
                }
            }
            if (found.size() <= 1) return 0;
            int idx = -1;
            for (int i = 0; i < paths.size(); i++) if (paths.get(i).equals(self.path)) { idx = i; break; }
            if (idx < 0) return 0;
            items.clear();
            items.addAll(found);
            return idx;
        } catch (Throwable t) {
            Diag.crumb(this, "player.expand.fail");
            return 0;
        }
    }

    // v1.13: the TextureView readback stays on the UI thread (unavoidable), but the heavy PNG encode +
    // storage write moved to a background thread so consecutive taps no longer stall playback
    private final java.util.concurrent.ExecutorService shotPool = java.util.concurrent.Executors.newSingleThreadExecutor();
    private int shotSeq = 0;

    private void screenshot() {
        View s = surface();
        if (!(s instanceof TextureView)) { Toast.makeText(this, "لقطة الشاشة مش متاحة", Toast.LENGTH_SHORT).show(); return; }
        final Bitmap bmp;
        try { bmp = ((TextureView) s).getBitmap(); } catch (Throwable t) { Toast.makeText(this, "مقدرتش أخد لقطة", Toast.LENGTH_SHORT).show(); return; }
        if (bmp == null) { Toast.makeText(this, "مفيش صورة أخدها دلوقتي", Toast.LENGTH_SHORT).show(); return; }
        final String fname = "VideoShot_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date())
                + "_" + (++shotSeq) + ".png"; // unique per tap, even within the same second
        shotPool.execute(() -> {
            boolean ok = false;
            try {
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.Images.Media.DISPLAY_NAME, fname);
                cv.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
                if (Build.VERSION.SDK_INT >= 29) {
                    cv.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Screenshots");
                    Uri out = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
                    try (OutputStream os = getContentResolver().openOutputStream(out)) { bmp.compress(Bitmap.CompressFormat.PNG, 100, os); }
                    ok = true;
                } else {
                    File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Screenshots");
                    dir.mkdirs();
                    File f = new File(dir, fname);
                    try (java.io.FileOutputStream os = new java.io.FileOutputStream(f)) { bmp.compress(Bitmap.CompressFormat.PNG, 100, os); }
                    MediaScannerConnection.scanFile(this, new String[]{f.getAbsolutePath()}, null, null);
                    ok = true;
                }
            } catch (Throwable ignored) {
            } finally { try { bmp.recycle(); } catch (Throwable ignored) {} }
            final boolean done = ok;
            ui.post(() -> showIndicator(done ? "اتحفظت اللقطة ✅" : "اللقطة محفظتش ❌"));
        });
    }


    // ---------------------------------------------------------------- bottom controls + delete
    private ImageView smallBtn(int res, int dpSize, View.OnClickListener l) {
        ImageView iv = new ImageView(this);
        iv.setImageResource(res);
        int pad = Util.dp(this, dpSize >= 44 ? 10 : 8);
        iv.setPadding(pad, pad, pad, pad);
        iv.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Util.dp(this, dpSize + 8), Util.dp(this, dpSize + 8));
        lp.gravity = Gravity.CENTER_VERTICAL;
        iv.setLayoutParams(lp);
        return iv;
    }

    private void onDeleteTap() {
        final Vid v = current();
        if (Prefs.deleteConfirm(this)) {
            dlg().setTitle("حذف الفيديو؟").setMessage(v.name + "\nهيتمسح نهائي من التليفون.")
                    .setPositiveButton("احذف", (a, b) -> doDelete()).setNegativeButton("إلغاء", null).show();
        } else doDelete();
    }

    private void doDelete() {
        final int idx = player.getCurrentMediaItemIndex();
        final Uri uri = items.get(idx);
        final Vid v = Util.describe(this, uri);
        boolean ok = false;
        try {
            boolean canFile = v.path != null && (Build.VERSION.SDK_INT >= 30 ? Environment.isExternalStorageManager()
                    : checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) == android.content.pm.PackageManager.PERMISSION_GRANTED);
            if (canFile) {
                ok = new File(v.path).delete();
                if (ok) MediaScannerConnection.scanFile(this, new String[]{v.path}, null, null);
            }
            if (!ok && "content".equals(uri.getScheme()) && MediaStore.AUTHORITY.equals(uri.getAuthority())) {
                if (Build.VERSION.SDK_INT >= 30) {
                    deleteIdx = idx;
                    java.util.List<Uri> l = new ArrayList<>();
                    l.add(uri);
                    startIntentSenderForResult(MediaStore.createDeleteRequest(getContentResolver(), l).getIntentSender(), 31, null, 0, 0, 0);
                    return; // system asks once; result handled in onActivityResult
                } else {
                    try { ok = getContentResolver().delete(uri, null, null) > 0; }
                    catch (SecurityException se) {
                        if (Build.VERSION.SDK_INT >= 29 && se instanceof android.app.RecoverableSecurityException) {
                            deleteIdx = idx;
                            startIntentSenderForResult(((android.app.RecoverableSecurityException) se).getUserAction().getActionIntent().getIntentSender(), 32, null, 0, 0, 0);
                            return;
                        }
                    }
                }
            }
            if (!ok) { try { ok = android.provider.DocumentsContract.deleteDocument(getContentResolver(), uri); } catch (Exception ignored) {} }
        } catch (Exception e) { ok = false; }
        if (ok) afterDeleted(idx);
        else Toast.makeText(this, "مقدرتش أحذف الفيديو ده. أندرويد منع العملية", Toast.LENGTH_LONG).show();
    }

    private void afterDeleted(int idx) {
        Toast.makeText(this, "اتحذف", Toast.LENGTH_SHORT).show();
        items.remove(idx);
        if (items.isEmpty()) { finish(); return; }
        player.removeMediaItem(idx);
        updateTitle();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req == 41 && res == RESULT_OK && data != null && data.getData() != null) {
            File f = copySubToCache(data.getData());
            if (f != null) attachSubtitleExo(f);
            else Toast.makeText(this, "مقدرتش أقرا ملف الترجمة ده", Toast.LENGTH_LONG).show();
            return;
        }
        if ((req == 31 || req == 32) && deleteIdx >= 0) {
            int i = deleteIdx;
            deleteIdx = -1;
            if (res == RESULT_OK && i < items.size()) afterDeleted(i);
            else Toast.makeText(this, "الحذف اتلغى", Toast.LENGTH_SHORT).show();
        }
    }


    // ---------------------------------------------------------------- volume boost
    private void initEnhancer(int session) {
        initEq(session);
        try {
            if (enhancer != null) enhancer.release();
            enhancer = null;
            if (session == C.AUDIO_SESSION_ID_UNSET || session == 0) return;
            enhancer = new android.media.audiofx.LoudnessEnhancer(session);
            applyBoost();
        } catch (Exception e) { enhancer = null; }
    }

    private void applyBoost() {
        if (enhancer == null) return;
        try {
            int mB = boostPct <= 100 ? 0 : (int) Math.round(2000.0 * Math.log10(boostPct / 100.0));
            enhancer.setTargetGain(mB);
            enhancer.setEnabled(boostPct > 100);
        } catch (Exception ignored) {}
    }

    private void setBoost(int pct) {
        boostPct = Math.max(100, Math.min(200, pct));
        applyBoost();
        if (enhancer == null && boostPct > 100) Toast.makeText(this, "التقوية مش مدعومة على التليفون ده", Toast.LENGTH_SHORT).show();
    }

    private void boostDialog() {
        final String[] opts = {"100% (عادي)", "150%", "200% (أعلى حاجة)"};
        final int[] vals = {100, 150, 200};
        int sel = boostPct >= 200 ? 2 : boostPct >= 150 ? 1 : 0;
        dlg().setTitle("تقوية الصوت فوق الحد الأقصى")
                .setSingleChoiceItems(opts, sel, (d, w) -> {
                    if (vals[w] > 100) audio.setStreamVolume(AudioManager.STREAM_MUSIC, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC), 0);
                    setBoost(vals[w]);
                    showIndicator("🔊 " + boostPct + "%");
                    d.dismiss();
                })
                .setMessage(null).show();
    }


    // ================================================================ v1.3 controls
    private static final String[][] OPTS = {
        {"night","الوضع الليلي"},{"ab","تكرار A-B"},{"pip","نافذة صغيرة"},{"eq","الإكوالايزر"},{"mirror","مرآة"},
        {"fill","ملء الشاشة"},{"volume","الصوت"},{"shot","لقطة شاشة"},{"rot","تدوير الشاشة"},{"mute","كتم"},{"bg","تشغيل بالخلفية"},
        {"speed","1.0X"},{"custom","تخصيص"}};
    private static final int[] OPT_ICONS = {R.drawable.ic_moon, R.drawable.ic_repeat, R.drawable.ic_pip, R.drawable.ic_eq, R.drawable.ic_mirror,
        R.drawable.ic_aspect, R.drawable.ic_volume, R.drawable.ic_camera, R.drawable.ic_rotate, R.drawable.ic_mute, R.drawable.ic_headset, R.drawable.ic_speedo, R.drawable.ic_edit};

    private final Runnable autoHide = () -> { if (player != null && player.isPlaying()) setControlsVisible(false); };
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (player != null) {
                long dur = player.getDuration() == C.TIME_UNSET ? 0 : player.getDuration();
                long pos = player.getCurrentPosition();
                if (abState == 2 && pos >= abB) player.seekTo(abA);
                // v1.29: the sleep timer stops playback for real and lets the screen go
                if (sleep != null && sleep.armed()) {
                    if (sleep.kind() == SleepTimer.CLOCK && sleep.remainingMs() <= 0) sleep.fireNow("المؤقت خلص");
                    else if (sleep.kind() == SleepTimer.END_OF_VIDEO && dur > 0 && pos >= dur - 400) sleep.fireNow("الفيديو خلص");
                    if (++sleepUiCnt % 4 == 0) refreshSleepUi();
                }
                // v1.38: the file reached its end - the next one starts by itself. No question, in
                // the full screen and in the small window alike. Sam asked for exactly this: the
                // prompt itself was the thing he was complaining about.
                if (dur > 0 && pos >= dur - 350 && !player.isPlaying() && !endPromptShown
                        && (sleep == null || !sleep.armed())) {
                    endPromptShown = true;
                    advanceAtEnd();
                }
                if (++saveCnt % 20 == 0 && player.isPlaying()) savePos();
                if (!dragging && dur > 0) {
                    seek.setProgress((int) (pos * 1000 / dur));
                    elapsedTv.setText(Util.formatTime(pos));
                    remainTv.setText("-" + Util.formatTime(dur - pos));
                }
                ui.postDelayed(this, 250);
            }
        }
    };

    private void setControlsVisible(boolean v) {
        controlsShown = v;
        controlsGroup.setVisibility(v && !locked ? View.VISIBLE : View.GONE);
        ui.removeCallbacks(autoHide);
        if (v && !locked) ui.postDelayed(autoHide, 4000);
        if (!v) enterImmersive();
    }
    private void showControls() { setControlsVisible(true); }

    private ImageView flat(int res, int dp, View.OnClickListener l) {
        ImageView iv = new ImageView(this);
        iv.setImageResource(res);
        int pad = Util.dp(this, dp >= 44 ? 10 : 7);
        iv.setPadding(pad, pad, pad, pad);
        iv.setBackground(Ui.pill(this, Color.argb(120, 36, 36, 46))); // v1.29
        iv.setColorFilter(Ui.ON_SURFACE);
        iv.setOnClickListener(v -> { showControls(); l.onClick(v); });
        Ui.pressSpring(iv);
        // v1.22: every bottom-row control keeps 8dp of air on each side
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Util.dp(this, dp), Util.dp(this, dp));
        lp.setMargins(Util.dp(this, 4), 0, Util.dp(this, 4), 0);
        iv.setLayoutParams(lp);
        return iv;
    }

    private View fiveBtn(int res, boolean fwd) {
        FrameLayout f = new FrameLayout(this);
        ImageView iv = new ImageView(this);
        iv.setImageResource(res);
        int pad = Util.dp(this, 6);
        iv.setPadding(pad, pad, pad, pad);
        f.addView(iv, new FrameLayout.LayoutParams(-1, -1));
        TextView t = new TextView(this);
        t.setText(String.valueOf(seekStepSec())); t.setTextColor(Color.WHITE); t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9); t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER);
        lp.topMargin = Util.dp(this, 2);
        f.addView(t, lp);
        f.setOnClickListener(v -> { showControls(); player.seekTo(Math.max(0, player.getCurrentPosition() + (fwd ? seekStepMs() : -seekStepMs()))); });
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(Util.dp(this, 46), Util.dp(this, 46));
        flp.setMargins(Util.dp(this, 4), 0, Util.dp(this, 4), 0);
        f.setLayoutParams(flp);
        return f;
    }

    // ---------------------------------------------------------------- v1.23 transport rows
    /** السرعة and ملاءمة الصورة never leave the row. When the width cannot hold everything with real
     *  gaps the row splits in two instead of dropping them, and it is rebuilt on every rotation because
     *  this activity handles rotation itself and the rows used to be built once with portrait widths. */
    private void rebuildTransport() {
        if (bottomPanel == null) return;
        while (bottomPanel.getChildCount() > 1) bottomPanel.removeViewAt(1); // keep the seek row
        int avail = getResources().getDisplayMetrics().widthPixels - Util.dp(this, 24);
        int[] sz = {46, 54, 64};
        int psz = sz[Math.max(0, Math.min(2, Prefs.playSize(this)))];
        int u46 = Util.dp(this, 54);                        // a 46dp target plus its 8dp of air
        int uPlay = Util.dp(this, psz) + Util.dp(this, 12);
        int uSpeed = Util.dp(this, 58) + Util.dp(this, 8);
        boolean nav = items.size() > 1;
        int cost = (nav ? 5 : 3) * u46 + (uPlay - u46);      // replay, prev?, play, next?, forward
        boolean single = cost + u46 + uSpeed + 2 * u46 <= avail; // plus lock, السرعة, ملاءمة, the sheet
        boolean withNav = nav && cost <= avail;
        if (!withNav) cost = 3 * u46 + (uPlay - u46);
        boolean withLock = cost + u46 <= avail;
        if (single) {
            bottomRow = transportRow(psz, true, true, nav);
            bottomPanel.addView(bottomRow, new LinearLayout.LayoutParams(-1, -2));
        } else {
            bottomRow = transportRow(psz, false, withLock, withNav);
            bottomPanel.addView(bottomRow, new LinearLayout.LayoutParams(-1, -2));
            bottomPanel.addView(extrasRow(), new LinearLayout.LayoutParams(-1, -2));
        }
    }

    private View spacer() {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1));
        return v;
    }

    private LinearLayout transportRow(int psz, boolean withExtras, boolean withLock, boolean withNav) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        if (withLock) row.addView(flat(R.drawable.ic_lock, 46, v -> setLocked(true)));
        row.addView(spacer());
        row.addView(fiveBtn(R.drawable.ic_replay, false));
        if (withNav) row.addView(flat(R.drawable.ic_prev, 46, v -> player.seekToPreviousMediaItem()));
        playBtn = flat(R.drawable.ic_play, psz, v -> { if (player.isPlaying()) player.pause(); else player.play(); });
        android.graphics.drawable.GradientDrawable ring = new android.graphics.drawable.GradientDrawable();
        ring.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        ring.setStroke(Util.dp(this, 2), Color.WHITE);
        ring.setColor(Color.TRANSPARENT);
        playBtn.setBackground(ring);
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(Util.dp(this, psz), Util.dp(this, psz));
        pl.setMargins(Util.dp(this, 6), 0, Util.dp(this, 6), 0);
        playBtn.setLayoutParams(pl);
        row.addView(playBtn);
        if (withNav) row.addView(flat(R.drawable.ic_next, 46, v -> player.seekToNextMediaItem()));
        row.addView(fiveBtn(R.drawable.ic_forward, true));
        row.addView(spacer());
        if (withExtras) {
            addExtras(row);
            row.addView(flat(R.drawable.ic_more, 46, v -> openSheet()));
        }
        if (player != null && player.isPlaying()) playBtn.setImageResource(R.drawable.ic_pause);
        return row;
    }

    /** السرعة + ملاءمة + the sheet button on their own row when the transport row is full. */
    private LinearLayout extrasRow() {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(spacer());
        addExtras(row);
        row.addView(spacer());
        row.addView(flat(R.drawable.ic_more, 46, v -> openSheet()));
        return row;
    }

    private void addExtras(LinearLayout row) {
        TextView sp = new TextView(this);
        sp.setText("السرعة");
        sp.setTextColor(Color.WHITE);
        sp.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        sp.setPadding(Util.dp(this, 6), 0, Util.dp(this, 6), 0);
        sp.setGravity(Gravity.CENTER);
        sp.setMinHeight(Util.dp(this, 46));
        sp.setTag("speed");
        sp.setOnClickListener(v -> { showControls(); speedDialog(); });
        LinearLayout.LayoutParams splp = new LinearLayout.LayoutParams(Util.dp(this, 58), Util.dp(this, 46));
        splp.setMargins(Util.dp(this, 4), 0, Util.dp(this, 4), 0);
        row.addView(sp, splp);
        aspectBtn = flat(R.drawable.ic_aspect, 46, v -> cycleResize()); // v1.27: tap cycles
        aspectBtn.setTag("resize");
        aspectBtn.setOnLongClickListener(v -> { showControls(); resizeDialog(); return true; }); // long press: chooser
        row.addView(aspectBtn);
    }

    private void buildControls() {
        nightOverlay = new View(this);
        nightOverlay.setBackgroundColor(Color.parseColor("#55FF8A00"));
        nightOverlay.setVisibility(View.GONE);
        root.addView(nightOverlay, new FrameLayout.LayoutParams(-1, -1));

        controlsGroup = new LinearLayout(this);
        controlsGroup.setOrientation(LinearLayout.VERTICAL);
        controlsGroup.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);

        topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackgroundResource(R.drawable.bar_bg);
        topBar.addView(iconBtn(R.drawable.ic_back, v -> finish()));
        titleView = new TextView(this);
        titleView.setTextColor(Ui.ON_SURFACE);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, Ui.TITLE_MEDIUM);
        titleView.setTypeface(Ui.medium(this));
        titleView.setSingleLine(true);
        titleView.setEllipsize(android.text.TextUtils.TruncateAt.MARQUEE);
        titleView.setSelected(true);
        titleView.setPadding(Util.dp(this, 8), 0, Util.dp(this, 8), 0);
        topBar.addView(titleView, new LinearLayout.LayoutParams(0, -2, 1));
        // v1.12: top delete icon removed per Sam — delete lives only in the ⋮ menu
        buildTopIcons();
        // v1.29: a visible countdown while a sleep timer is armed; tap it to change the timer
        timerChip = Ui.text(this, "", Ui.LABEL_LARGE, Ui.ON_TERTIARY_CONTAINER, Ui.medium(this));
        timerChip.setGravity(Gravity.CENTER);
        timerChip.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 6));
        timerChip.setBackground(Ui.pill(this, Ui.TERTIARY_CONTAINER));
        timerChip.setVisibility(View.GONE);
        timerChip.setOnClickListener(v -> timerDialog());
        // the chip is only added to the bar while a timer is armed, so the bar keeps its usual spacing
        controlsGroup.addView(topBar, new LinearLayout.LayoutParams(-1, -2));
        applyTopSpacing();

        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        optionsRow = new LinearLayout(this);
        optionsRow.setOrientation(LinearLayout.HORIZONTAL);
        optionsRow.setPadding(Util.dp(this, 12), Util.dp(this, 6), Util.dp(this, 12), 0);
        hs.addView(optionsRow);
        hs.setOnTouchListener((v, e) -> { showControls(); return false; });
        controlsGroup.addView(hs, new LinearLayout.LayoutParams(-1, -2));
        rebuildOptions();

        controlsGroup.addView(new View(this), new LinearLayout.LayoutParams(-1, 0, 1));

        bottomPanel = new LinearLayout(this);
        bottomPanel.setOrientation(LinearLayout.VERTICAL);
        bottomPanel.setBackgroundResource(R.drawable.bar_bg_bottom);
        LinearLayout srow = new LinearLayout(this);
        srow.setGravity(Gravity.CENTER_VERTICAL);
        elapsedTv = timeTv();
        remainTv = timeTv();
        seek = new SeekBar(this);
        seek.setMax(1000);
        seek.setProgressTintList(android.content.res.ColorStateList.valueOf(Ui.PRIMARY));
        seek.setThumbTintList(android.content.res.ColorStateList.valueOf(Ui.PRIMARY));
        seek.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(Ui.OUTLINE_VARIANT));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int p, boolean user) {
                if (user && player != null && player.getDuration() > 0) {
                    long t = p * player.getDuration() / 1000;
                    elapsedTv.setText(Util.formatTime(t));
                    remainTv.setText("-" + Util.formatTime(player.getDuration() - t));
                }
            }
            public void onStartTrackingTouch(SeekBar sb) { dragging = true; ui.removeCallbacks(autoHide); }
            public void onStopTrackingTouch(SeekBar sb) {
                dragging = false;
                if (player != null && player.getDuration() > 0) player.seekTo(sb.getProgress() * player.getDuration() / 1000);
                showControls();
            }
        });
        srow.addView(elapsedTv);
        srow.addView(seek, new LinearLayout.LayoutParams(0, Util.dp(this, 36), 1));
        srow.addView(remainTv);
        bottomPanel.addView(srow, new LinearLayout.LayoutParams(-1, -2));

        rebuildTransport(); // v1.23
        controlsGroup.addView(bottomPanel, new LinearLayout.LayoutParams(-1, -2));
        root.addView(controlsGroup, new FrameLayout.LayoutParams(-1, -1));
        buildSheet();
    }

    private TextView timeTv() {
        TextView t = new TextView(this);
        t.setTextColor(Ui.ON_SURFACE_VARIANT);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, Ui.LABEL_MEDIUM);
        t.setTypeface(Ui.medium(this));
        t.setText("00:00");
        t.setPadding(Util.dp(this, 6), 0, Util.dp(this, 6), 0);
        return t;
    }

    private void setupBottomControls() {
        player.addListener(new Player.Listener() {
            @Override public void onIsPlayingChanged(boolean playing) {
                syncPipParams();
                playBtn.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
                if (playing && controlsShown) setControlsVisible(true);
                refreshPipActions();
            }
        });
        playBtn.setImageResource(R.drawable.ic_pause);
        ui.post(tick);
    }

    private void rebuildOptions() {
        optionsRow.removeAllViews();
        optIcons.clear(); optLabels.clear();
        // v1.13: user-defined chip order + spacing
        int sp = Prefs.integer(this, "opt_spacing", 1);
        int chipW = sp == 0 ? 58 : sp == 2 ? 96 : 68;
        java.util.ArrayList<String> order = optOrder();
        order.add("custom"); // the customize entry always stays last
        for (int oi = 0; oi < order.size(); oi++) {
            final String key = order.get(oi);
            final int i = optIndex(key);
            if (i < 0) continue;
            if (!key.equals("custom") && !Prefs.bool(this, "opt_" + key, true)) continue;
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.CENTER_HORIZONTAL);
            ImageView ic = new ImageView(this);
            ic.setImageResource(OPT_ICONS[i]);
            int pd = Util.dp(this, 12);
            ic.setPadding(pd, pd, pd, pd);
            ic.setBackground(Ui.pill(this, Color.argb(150, 36, 36, 46))); // v1.29
            ic.setColorFilter(Ui.ON_SURFACE);
            col.addView(ic, new LinearLayout.LayoutParams(Util.dp(this, 48), Util.dp(this, 48)));
            TextView tv = new TextView(this);
            tv.setText(OPTS[i][1]); tv.setTextColor(Ui.ON_SURFACE); tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, Ui.LABEL_SMALL); tv.setTypeface(Ui.medium(this));
            tv.setGravity(Gravity.CENTER); tv.setMaxLines(2);
            tv.setShadowLayer(4, 0, 0, Color.BLACK);
            col.addView(tv, new LinearLayout.LayoutParams(Util.dp(this, chipW - 2), -2));
            col.setOnClickListener(v -> { showControls(); onOption(key); });
            if (key.equals("rot")) col.setOnLongClickListener(v -> { if (rotMode > 0) rotateFlip(); else Toast.makeText(this, "اقفل التدوير الأول بدوسة، وبعدين دوسة طويلة تبدّل أفقي/عمودي", Toast.LENGTH_SHORT).show(); return true; });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Util.dp(this, chipW), -2);
            optionsRow.addView(col, lp);
            optIcons.put(key, ic); optLabels.put(key, tv);
        }
        refreshOptionState();
    }

    private void paint(String key, boolean on) {
        ImageView ic = optIcons.get(key);
        if (ic != null) ic.setBackground(Util.circle(on ? Util.ACCENT : Color.parseColor("#66000000")));
    }

    private void refreshOptionState() {
        paint("night", nightOn); paint("ab", abState != 0); paint("mirror", mirror); paint("bg", bgOn); paint("mute", muted);
        paint("fill", Prefs.integer(this, "resize_mode", 0) == 1); // v1.23
        paint("eq", eqOn); paint("rot", rotMode <= 0);
        TextView t = optLabels.get("ab");
        if (t != null) t.setText(abState == 0 ? "تكرار A-B" : abState == 1 ? "A محدد" : "تكرار شغال");
        t = optLabels.get("rot");
        if (t != null) t.setText(rotMode == 0 ? "تدوير تلقائي" : rotMode == 1 ? "مقفول أفقي" : rotMode == 2 ? "مقفول عمودي" : "تدوير تلقائي");
        t = optLabels.get("speed");
        if (t != null) t.setText(String.format(Locale.US, "%.2fX", player == null ? 1f : player.getPlaybackParameters().speed).replace("0X", "X").replaceAll("\\.X", ".0X"));
        ImageView m = optIcons.get("mute");
        if (m != null) m.setImageResource(muted ? R.drawable.ic_mute : R.drawable.ic_volume);
    }

    private void onOption(String key) {
        switch (key) {
            case "night": nightOn = !nightOn; nightOverlay.setVisibility(nightOn ? View.VISIBLE : View.GONE); break;
            case "ab":
                if (abState == 0) { abA = player.getCurrentPosition(); abState = 1; showIndicator("A  " + Util.formatTime(abA)); }
                else if (abState == 1) {
                    abB = player.getCurrentPosition();
                    if (abB - abA < 500) { Toast.makeText(this, "النقطة B لازم تكون بعد A", Toast.LENGTH_SHORT).show(); break; }
                    abState = 2; showIndicator("A↔B شغال");
                } else { abState = 0; showIndicator("اتلغى التكرار"); }
                break;
            case "pip": enterPip(); break;
            case "eq": eqDialog(); break;
            case "mirror": mirror = !mirror; applyZoom(); break;
            case "fill": setResize(Prefs.integer(this, "resize_mode", 0) == 1 ? 0 : 1); break; // v1.23
            case "volume": volumeDialog(); break;
            case "shot": screenshot(); break;
            case "rot": rotateCycle(); break;
            case "mute": muted = !muted; player.setVolume(muted ? 0f : 1f); break;
            case "bg": toggleBg(); break;
            case "speed": speedDialog(); break;
            case "custom": customDialog(); break;
        }
        refreshOptionState();
    }

    private boolean isLandscape() { return getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE; }

    private void applyRot() { applyRot(true); }

    private void applyRot(boolean announce) {
        setRequestedOrientation(rotMode == 0 ? ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
                : rotMode == 1 ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE : ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT);
        // v1.13: opening a video applies the saved mode silently; the indicator shows only on a manual tap
        if (announce) showIndicator(rotMode == 0 ? "تدوير تلقائي: بيتابع لفّ الموبايل على طول" : rotMode == 1 ? "مقفول أفقي" : "مقفول عمودي");
    }

    /**
     * v1.25: which files go to the VLC engine. Only the containers media3 cannot demux at all -
     * AVI, MKV, FLV, TS, PS, Ogg, MP4 and the rest stay on the native engine because it opens them.
     */
    static boolean needsVlcFor(String name) {
        String n = name == null ? "" : name.toLowerCase(java.util.Locale.US);
        String[] ex = {".wmv", ".asf", ".rm", ".rmvb", ".mxf", ".m2v", ".dv", ".ogm", ".f4v", ".wma",
                ".avi", ".divx", ".xvid", ".vob", ".mpg", ".mpeg", ".dat", ".mts", ".m2ts", // v1.26
                // v1.31: containers the built-in engine cannot demux, plus raw codec streams
                ".flv", ".ogv", ".oga", ".mka", ".ra", ".ram", ".m1v", ".m2p", ".mpv", ".nut",
                ".nsv", ".rec", ".trp", ".tp", ".tod", ".mod", ".vro", ".ifo", ".smk", ".bik",
                ".pva", ".wtv", ".dvr-ms", ".264", ".h264", ".265", ".hevc", ".av1", ".ivf",
                ".ape", ".wv", ".tta", ".dts", ".ac3", ".eac3", ".mp2", ".amr"};
        for (String e : ex) if (n.endsWith(e)) return true;
        return false;
    }

    /** v1.26: per-file override key, so one file can be sent to VLC (or pulled back) on its own. */
    static String vlcFileKey(Uri u) {
        return "vlcfile_" + Integer.toHexString(u.toString().hashCode());
    }

    private boolean perFileVlc(Uri u) { return Prefs.bool(this, vlcFileKey(u), false); }

    private void setPerFileVlc(Uri u, boolean on) {
        Prefs.sp(this).edit().putBoolean(vlcFileKey(u), on).apply();
    }

    /** v1.26: open this very file in VLC now, and remember the choice for it. */
    private void playThisInVlc() {
        int i = player == null ? 0 : player.getCurrentMediaItemIndex();
        long p = player == null ? 0 : player.getCurrentPosition();
        if (i < 0 || i >= items.size()) return;
        setPerFileVlc(items.get(i), true);
        launchVlc(i, p);
    }

    private boolean shouldUseVlc(Uri u) {
        if (perFileVlc(u)) return true;
        if (!Prefs.bool(this, "use_vlc", true)) return false;
        if (Prefs.bool(this, "vlc_all", false)) return true;
        Vid v = Util.describe(this, u);
        return needsVlcFor(v.name);
    }

    private void launchVlc(int idx, long pos) {
        String[] arr = new String[items.size()];
        for (int i = 0; i < arr.length; i++) arr[i] = items.get(i).toString();
        Intent i = new Intent(this, VlcActivity.class);
        i.putExtra("uris", arr);
        i.putExtra("index", idx);
        i.putExtra("pos", pos);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(i);
        finish();
    }

    /** Tap: switch between auto-rotate and locked at the current orientation. */
    private void rotateCycle() {
        if (rotMode == 0) rotMode = isLandscape() ? 1 : 2; else rotMode = 0;
        try { Prefs.sp(this).edit().putInt("rot_mode", rotMode).apply(); } catch (Throwable ignored) {}
        applyRot();
    }

    /** Long press: while locked, flip between landscape and portrait. */
    private void rotateFlip() {
        rotMode = (rotMode == 1) ? 2 : 1;
        try { Prefs.sp(this).edit().putInt("rot_mode", rotMode).apply(); } catch (Throwable ignored) {}
        applyRot();
        refreshOptionState();
    }

    private String posKey(int idx) {
        if (idx < 0 || idx >= items.size()) return null;
        Vid v = Util.describe(this, items.get(idx));
        return "pos_" + (v.path != null ? v.path : items.get(idx).toString()) + "_" + v.size;
    }

    private long savedPos(int idx) {
        if (!Prefs.resume(this)) return 0;
        String k = posKey(idx);
        return k == null ? 0 : Prefs.lng(this, k, 0);
    }

    private void clearPos(int idx) {
        String k = posKey(idx);
        if (k != null) Prefs.sp(this).edit().remove(k).apply();
    }

    private void savePos() {
        if (player == null || !Prefs.resume(this)) return;
        int idx = player.getCurrentMediaItemIndex();
        long pos = player.getCurrentPosition(), dur = player.getDuration();
        String k = posKey(idx);
        if (k == null || dur == C.TIME_UNSET || dur <= 0) return;
        if (pos > 3000 && pos < dur - 5000) Prefs.sp(this).edit().putLong(k, pos).apply();
        else Prefs.sp(this).edit().remove(k).apply();
    }

    private void toggleBg() {
        bgOn = !bgOn;
        if (bgOn) {
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED)
                requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 12);
            try {
                Intent si = new Intent(this, BgService.class);
                if (Build.VERSION.SDK_INT >= 26) startForegroundService(si); else startService(si);
            } catch (Exception e) { Toast.makeText(this, "أندرويد منع تشغيل الخدمة", Toast.LENGTH_LONG).show(); }
            showIndicator("التشغيل بالخلفية شغال");
        } else {
            savePos();
        stopService(new Intent(this, BgService.class));
            showIndicator("التشغيل بالخلفية اتقفل");
        }
    }

    private float pipRatio() {
        Format f = player.getVideoFormat();
        float r = (f != null && f.width > 0 && f.height > 0) ? (float) f.width / f.height : 16f / 9f;
        return Math.max(0.45f, Math.min(2.35f, r));
    }

    private RemoteAction pipAct(int op, int icon, String label) {
        Intent i = new Intent(PIP_CTL).putExtra("op", op).setPackage(getPackageName());
        PendingIntent pi = PendingIntent.getBroadcast(this, op, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new RemoteAction(Icon.createWithResource(this, icon), label, label, pi);
    }

    private PictureInPictureParams buildPipParams() {
        PictureInPictureParams.Builder b = new PictureInPictureParams.Builder()
                .setAspectRatio(new Rational(Math.round(pipRatio() * 1000), 1000));
        // v1.36: auto-enter only while a video is actually playing, and only if he left the toggle on.
        if (Build.VERSION.SDK_INT >= 31) b.setAutoEnterEnabled(pipAutoWanted());
        if (Build.VERSION.SDK_INT >= 26) {
            ArrayList<RemoteAction> acts = new ArrayList<>();
            int max = getMaxNumPictureInPictureActions();
            boolean playing = player != null && player.isPlaying();
            acts.add(pipAct(1, playing ? R.drawable.ic_pause : R.drawable.ic_play, playing ? "إيقاف مؤقت" : "تشغيل"));
            if (acts.size() < max) acts.add(pipAct(2, R.drawable.ic_replay, seekStepSec() + " ثواني ورا"));
            if (acts.size() < max) acts.add(pipAct(3, R.drawable.ic_forward, seekStepSec() + " ثواني قدام"));
            if (acts.size() < max) acts.add(pipAct(4, R.drawable.ic_prev, "الفيديو السابق"));
            if (acts.size() < max) acts.add(pipAct(5, R.drawable.ic_next, "الفيديو التالي"));
            b.setActions(acts);
        }
        return b.build();
    }

    private void refreshPipActions() {
        if (Build.VERSION.SDK_INT >= 26) {
            try { setPictureInPictureParams(buildPipParams()); } catch (Exception ignored) {}
        }
    }

    private void registerPipReceiver() {
        pipReceiver = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                if (player == null) return;
                switch (i.getIntExtra("op", 0)) {
                    case 1: if (player.isPlaying()) player.pause(); else player.play(); break;
                    case 2: player.seekTo(Math.max(0, player.getCurrentPosition() - seekStepMs())); break;
                    case 3: player.seekTo(player.getCurrentPosition() + seekStepMs()); break;
                    case 4: player.seekToPreviousMediaItem(); break;
                    case 5: player.seekToNextMediaItem(); break;
                }
                refreshPipActions();
            }
        };
        IntentFilter f = new IntentFilter(PIP_CTL);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(pipReceiver, f, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(pipReceiver, f);
    }

    /** v1.36: true when leaving the app should leave the video floating. Never while paused. */
    boolean pipAutoWanted() {
        return Prefs.bool(this, "pip_auto", true) && player != null && player.isPlaying() && !bgOn;
    }

    /** v1.36: the params have to be registered on the activity, or the system never auto-enters.
     *  Before this they were only built when the small-window button was pressed, which is why
     *  nothing happened on Android 12 and newer. */
    void syncPipParams() {
        if (Build.VERSION.SDK_INT < 26) return;
        try { setPictureInPictureParams(buildPipParams()); } catch (Throwable ignored) {}
    }

    @Override
    public void onUserLeaveHint() {
        super.onUserLeaveHint();
        syncPipParams();
        if (Build.VERSION.SDK_INT >= 26 && Build.VERSION.SDK_INT < 31 && pipAutoWanted()) {
            try { setControlsVisible(false); enterPictureInPictureMode(buildPipParams()); } catch (Exception ignored) {}
        }
    }

    /** v1.36: a short vibration so a held gesture is felt, not just seen. */
    private void buzz() {
        try {
            android.os.Vibrator v = (android.os.Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            if (v == null || !v.hasVibrator()) return;
            if (Build.VERSION.SDK_INT >= 26) {
                v.vibrate(android.os.VibrationEffect.createOneShot(30, android.os.VibrationEffect.DEFAULT_AMPLITUDE));
            } else {
                v.vibrate(30);
            }
        } catch (Throwable ignored) {
        }
    }

    private void enterPip() {
        if (Build.VERSION.SDK_INT < 26) { Toast.makeText(this, "النافذة الصغيرة محتاجة أندرويد 8 أو أحدث", Toast.LENGTH_LONG).show(); return; }
        try {
            setControlsVisible(false);
            enterPictureInPictureMode(buildPipParams());
        } catch (Exception e) { Toast.makeText(this, "النافذة الصغيرة مش متاحة، فعّلها من إعدادات التطبيق في أندرويد", Toast.LENGTH_LONG).show(); }
    }

    /** v1.35: the same list as the competitor, 0.25x to 8x. */
    static final float[] SPEEDS = {0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f, 2.5f, 3f, 4f, 6f, 8f};

    private void speedDialog() {
        final float[] v = SPEEDS;
        String[] n = new String[v.length];
        int sel = 3;
        for (int i = 0; i < v.length; i++) { n[i] = String.format(Locale.US, "%.2fx", v[i]); if (Math.abs(v[i] - player.getPlaybackParameters().speed) < 0.01f) sel = i; }
        dlg().setTitle("سرعة التشغيل").setSingleChoiceItems(n, sel, (d, w) -> {
            player.setPlaybackParameters(new PlaybackParameters(v[w]));
            refreshOptionState(); d.dismiss();
        }).show();
    }

    private void subtitleDialog() {
        final List<Tracks.Group> gs = new ArrayList<>();
        List<String> names = new ArrayList<>();
        names.add("⬇ تحميل ترجمة من الإنترنت");
        names.add("📂 ملف ترجمة من الموبايل");
        names.add("إيقاف الترجمة");
        for (Tracks.Group g : player.getCurrentTracks().getGroups()) {
            if (g.getType() == C.TRACK_TYPE_TEXT && g.length > 0) {
                gs.add(g);
                Format f = g.getTrackFormat(0);
                String n = f.label != null ? f.label : f.language != null ? f.language : "ترجمة " + gs.size();
                names.add(n);
            }
        }
        dlg().setTitle("الترجمة").setItems(names.toArray(new String[0]), (d, w) -> {
            if (w == 0) { Vid v = current(); SubSearch.start(this, v.name, this::attachSubtitleExo); return; }
            if (w == 1) { pickSubtitleFile(); return; }
            androidx.media3.common.TrackSelectionParameters.Builder b = player.getTrackSelectionParameters().buildUpon().clearOverridesOfType(C.TRACK_TYPE_TEXT);
            if (w == 2) b.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true);
            else b.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false).setOverrideForType(new TrackSelectionOverride(gs.get(w - 3).getMediaTrackGroup(), 0));
            player.setTrackSelectionParameters(b.build());
        }).show();
    }

    private void pickSubtitleFile() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/x-subrip", "text/*", "application/octet-stream"});
            startActivityForResult(i, 41);
        } catch (Exception e) {
            Toast.makeText(this, "مقدرتش أفتح منتقي الملفات", Toast.LENGTH_LONG).show();
        }
    }

    private File copySubToCache(Uri u) {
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

    private void attachSubtitleExo(File f) { attachSubtitleExo(f, "ترجمة خارجية"); }

    private void attachSubtitleExo(File f, String label) {
        String n = f.getName().toLowerCase();
        String mime = n.endsWith(".srt") ? "application/x-subrip" : n.endsWith(".vtt") ? "text/vtt"
                : (n.endsWith(".ass") || n.endsWith(".ssa")) ? "text/x-ssa" : null;
        if (mime == null) {
            Toast.makeText(this, "الصيغة دي مش مدعومة في المشغل الأساسي (srt و vtt و ass بس)", Toast.LENGTH_LONG).show();
            return;
        }
        try {
            int idx = player.getCurrentMediaItemIndex();
            long pos = player.getCurrentPosition();
            MediaItem.SubtitleConfiguration sc = new MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(f))
                    .setMimeType(mime).setLabel(label).setLanguage("ar")
                    .setSelectionFlags(C.SELECTION_FLAG_DEFAULT).build();
            MediaItem mi = new MediaItem.Builder().setUri(items.get(idx))
                    .setSubtitleConfigurations(java.util.Collections.singletonList(sc)).build();
            player.replaceMediaItem(idx, mi);
            player.seekTo(idx, pos);
            showIndicator("الترجمة اشتغلت");
        } catch (Exception e) {
            Toast.makeText(this, "مقدرتش أشغّل الترجمة دي", Toast.LENGTH_LONG).show();
        }
    }

    private void playlistDialog() {
        String[] n = new String[items.size()];
        for (int i = 0; i < n.length; i++) { Vid v = Util.describe(this, items.get(i)); n[i] = (i == player.getCurrentMediaItemIndex() ? "▶ " : "") + v.name; }
        dlg().setTitle("قايمة التشغيل (" + n.length + ")").setItems(n, (d, w) -> { player.seekTo(w, 0); player.play(); }).show();
    }

    private void volumeDialog() {
        final int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        final TextView lab = new TextView(this);
        lab.setTextColor(Color.WHITE); lab.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18); lab.setGravity(Gravity.CENTER);
        final SeekBar sb = new SeekBar(this);
        sb.setMax(200);
        int cur = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
        sb.setProgress(boostPct > 100 ? boostPct : Math.round(cur * 100f / max));
        lab.setText(sb.getProgress() + "%");
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean u) {
                if (!u) return;
                if (p <= 100) { audio.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(p / 100f * max), 0); setBoost(100); }
                else { audio.setStreamVolume(AudioManager.STREAM_MUSIC, max, 0); setBoost(p); }
                lab.setText(p + "%" + (p > 100 ? " (تقوية)" : ""));
            }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
        });
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(Util.dp(this, 20), Util.dp(this, 16), Util.dp(this, 20), Util.dp(this, 8));
        l.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        l.addView(lab); l.addView(sb);
        dlg().setTitle("الصوت (لحد 200% تقوية)").setView(l).setPositiveButton("تمام", null).show();
    }

    private void initEq(int session) {
        try {
            if (eq != null) eq.release();
            eq = null;
            if (session == C.AUDIO_SESSION_ID_UNSET || session == 0) return;
            eq = new android.media.audiofx.Equalizer(0, session);
            if (eqLevels != null && eqLevels.length == eq.getNumberOfBands()) for (short i = 0; i < eqLevels.length; i++) eq.setBandLevel(i, eqLevels[i]);
            eq.setEnabled(eqOn);
        } catch (Exception e) { eq = null; }
    }

    private void eqDialog() {
        if (eq == null) { Toast.makeText(this, "الإكوالايزر مش مدعوم على التليفون ده", Toast.LENGTH_LONG).show(); return; }
        final short bands = eq.getNumberOfBands();
        final short min = eq.getBandLevelRange()[0], maxL = eq.getBandLevelRange()[1];
        if (eqLevels == null || eqLevels.length != bands) { eqLevels = new short[bands]; for (short i = 0; i < bands; i++) eqLevels[i] = eq.getBandLevel(i); }
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        l.setPadding(Util.dp(this, 20), Util.dp(this, 12), Util.dp(this, 20), Util.dp(this, 8));
        Switch sw = new Switch(this);
        sw.setText("تشغيل الإكوالايزر");
        sw.setTextColor(Color.WHITE);
        sw.setChecked(eqOn);
        sw.setOnCheckedChangeListener((b, on) -> { eqOn = on; try { eq.setEnabled(on); } catch (Exception ignored) {} refreshOptionState(); });
        l.addView(sw);
        final List<SeekBar> bars = new ArrayList<>();
        for (short i = 0; i < bands; i++) {
            final short bi = i;
            TextView t = new TextView(this);
            int hz = eq.getCenterFreq(i) / 1000;
            t.setText(hz >= 1000 ? (hz / 1000) + " kHz" : hz + " Hz");
            t.setTextColor(Color.parseColor("#B0B6C3")); t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            t.setPadding(0, Util.dp(this, 8), 0, 0);
            l.addView(t);
            SeekBar sb = new SeekBar(this);
            sb.setMax(maxL - min);
            sb.setProgress(eqLevels[i] - min);
            sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                public void onProgressChanged(SeekBar s, int p, boolean u) {
                    if (!u) return;
                    eqLevels[bi] = (short) (p + min);
                    try { eq.setBandLevel(bi, eqLevels[bi]); } catch (Exception ignored) {}
                }
                public void onStartTrackingTouch(SeekBar s) {}
                public void onStopTrackingTouch(SeekBar s) {}
            });
            bars.add(sb);
            l.addView(sb);
        }
        ScrollView sv = new ScrollView(this);
        sv.addView(l);
        dlg().setTitle("الإكوالايزر").setView(sv).setPositiveButton("تمام", null)
                .setNeutralButton("إعادة ضبط", (d, w) -> {
                    for (short i = 0; i < bands; i++) { eqLevels[i] = 0; try { eq.setBandLevel(i, (short) 0); } catch (Exception ignored) {} }
                }).show();
    }

    // v1.13: reorder chips (▲▼), show/hide them, and pick the spacing - everything applies live
    private void customDialog() {
        final java.util.ArrayList<String> order = optOrder();
        final android.app.Dialog d = new android.app.Dialog(this, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setBackground(Util.round(Util.CARD, Util.dp(this, 22)));
        box.setPadding(Util.dp(this, 16), Util.dp(this, 16), Util.dp(this, 16), Util.dp(this, 10));

        TextView title = new TextView(this);
        title.setText("تخصيص صف الأزرار");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        box.addView(title);
        TextView hint = new TextView(this);
        hint.setText("ظبط الترتيب بـ ▲ ▼، وسيب العلامة على اللي يظهر في الصف");
        hint.setTextColor(Color.parseColor("#8A90A0"));
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        hint.setPadding(0, Util.dp(this, 4), 0, Util.dp(this, 8));
        box.addView(hint);

        final LinearLayout rowsBox = new LinearLayout(this);
        rowsBox.setOrientation(LinearLayout.VERTICAL);
        box.addView(rowsBox);
        refillCustomRows(rowsBox, order);

        TextView spTitle = new TextView(this);
        spTitle.setText("المسافة بين الأزرار");
        spTitle.setTextColor(Color.WHITE);
        spTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        spTitle.setPadding(0, Util.dp(this, 12), 0, Util.dp(this, 6));
        box.addView(spTitle);
        final LinearLayout spRow = new LinearLayout(this);
        spRow.setOrientation(LinearLayout.HORIZONTAL);
        final String[] spNames = {"ضيقة", "عادية", "واسعة"};
        final TextView[] spBtns = new TextView[3];
        for (int i = 0; i < 3; i++) {
            final int val = i;
            TextView b = new TextView(this);
            b.setText(spNames[i]);
            b.setTextColor(Color.WHITE);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            b.setGravity(Gravity.CENTER);
            b.setPadding(0, Util.dp(this, 8), 0, Util.dp(this, 8));
            b.setOnClickListener(v -> {
                try { Prefs.sp(this).edit().putInt("opt_spacing", val).apply(); } catch (Throwable ignored) {}
                paintSpacing(spBtns, val);
                rebuildOptions();
                applyTopSpacing();
            });
            spBtns[i] = b;
            spRow.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
        }
        paintSpacing(spBtns, Prefs.integer(this, "opt_spacing", 1));
        box.addView(spRow);

        TextView topTitle = new TextView(this);
        topTitle.setText("ترتيب أزرار الشريط اللي فوق");
        topTitle.setTextColor(Color.WHITE);
        topTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        topTitle.setPadding(0, Util.dp(this, 12), 0, Util.dp(this, 6));
        box.addView(topTitle);
        final java.util.ArrayList<String> topOrd = topOrder();
        final LinearLayout topRowsBox = new LinearLayout(this);
        topRowsBox.setOrientation(LinearLayout.VERTICAL);
        box.addView(topRowsBox);
        refillTopRows(topRowsBox, topOrd);

        TextView done = new TextView(this);
        done.setText("تمام");
        done.setTextColor(Color.WHITE);
        done.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        done.setGravity(Gravity.CENTER);
        done.setPadding(0, Util.dp(this, 10), 0, Util.dp(this, 10));
        done.setBackground(Util.round(Util.TEAL, Util.dp(this, 14)));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, -2);
        dlp.topMargin = Util.dp(this, 14);
        done.setOnClickListener(v -> d.dismiss());
        box.addView(done, dlp);

        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        d.setContentView(sv);
        if (d.getWindow() != null) d.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        d.show();
    }

    private void paintSpacing(TextView[] btns, int sel) {
        for (int i = 0; i < btns.length; i++)
            btns[i].setBackground(Util.round(i == sel ? Util.ACCENT : Color.parseColor("#22FFFFFF"), Util.dp(this, 12)));
    }

    private void refillCustomRows(LinearLayout rowsBox, final java.util.ArrayList<String> order) {
        rowsBox.removeAllViews();
        for (int i = 0; i < order.size(); i++) {
            final int pos = i;
            final String key = order.get(i);
            int oi = optIndex(key);
            if (oi < 0) continue;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, Util.dp(this, 4), 0, Util.dp(this, 4));

            android.widget.CheckBox cb = new android.widget.CheckBox(this);
            cb.setText(OPTS[oi][1].equals("1.0X") ? "السرعة" : OPTS[oi][1]);
            cb.setTextColor(Color.WHITE);
            cb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            cb.setChecked(Prefs.bool(this, "opt_" + key, true));
            cb.setOnCheckedChangeListener((bv, c) -> {
                try { Prefs.sp(this).edit().putBoolean("opt_" + key, c).apply(); } catch (Throwable ignored) {}
                rebuildOptions();
            });
            row.addView(cb, new LinearLayout.LayoutParams(0, -2, 1));

            TextView up = arrow("▲", pos > 0);
            up.setOnClickListener(v -> { swapOrder(order, pos, pos - 1); refillCustomRows(rowsBox, order); });
            TextView dn = arrow("▼", pos < order.size() - 1);
            dn.setOnClickListener(v -> { swapOrder(order, pos, pos + 1); refillCustomRows(rowsBox, order); });
            row.addView(up);
            row.addView(dn);
            rowsBox.addView(row);
        }
    }

    private TextView arrow(String s, boolean enabled) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        t.setTextColor(enabled ? Color.WHITE : Color.parseColor("#44FFFFFF"));
        t.setGravity(Gravity.CENTER);
        t.setPadding(Util.dp(this, 10), Util.dp(this, 6), Util.dp(this, 10), Util.dp(this, 6));
        t.setEnabled(enabled);
        return t;
    }

    private void swapOrder(java.util.ArrayList<String> order, int a, int b) {
        if (b < 0 || b >= order.size()) return;
        String tmp = order.get(a);
        order.set(a, order.get(b));
        order.set(b, tmp);
        try {
            StringBuilder sb = new StringBuilder();
            for (String k : order) { if (sb.length() > 0) sb.append(','); sb.append(k); }
            Prefs.sp(this).edit().putString("opt_order", sb.toString()).apply();
        } catch (Throwable ignored) {}
        rebuildOptions();
    }

    /** v1.13: chip order, customizable from the تخصيص dialog; stale keys dropped, new chips appended.
     *  "custom" is managed by the caller. */
    private java.util.ArrayList<String> optOrder() {
        java.util.ArrayList<String> order = new java.util.ArrayList<>();
        try {
            String csv = Prefs.str(this, "opt_order", "");
            if (csv != null && !csv.isEmpty()) {
                for (String k : csv.split(",")) {
                    k = k.trim();
                    if (!k.isEmpty() && !k.equals("custom") && optIndex(k) >= 0 && !order.contains(k)) order.add(k);
                }
            }
        } catch (Throwable ignored) {}
        for (String[] o : OPTS) if (!o[0].equals("custom") && !order.contains(o[0])) order.add(o[0]);
        return order;
    }

    private int optIndex(String key) {
        for (int i = 0; i < OPTS.length; i++) if (OPTS[i][0].equals(key)) return i;
        return -1;
    }

    // v1.13: the top bar icons are reorderable too (Sam: choose first/last, separate neighbors
    // to avoid wrong taps). The back arrow and the title stay fixed at the start.
    private static final String[] TOP_KEYS = {"info", "cc", "pip", "list", "more"};

    private java.util.ArrayList<String> topOrder() {
        java.util.ArrayList<String> order = new java.util.ArrayList<>();
        try {
            String csv = Prefs.str(this, "top_order", "");
            if (csv != null && !csv.isEmpty()) {
                for (String k : csv.split(",")) {
                    k = k.trim();
                    if (topKeyValid(k) && !order.contains(k)) order.add(k);
                }
            }
        } catch (Throwable ignored) {}
        for (String k : TOP_KEYS) if (!order.contains(k)) order.add(k);
        return order;
    }

    private boolean topKeyValid(String k) {
        for (String t : TOP_KEYS) if (t.equals(k)) return true;
        return false;
    }

    private void buildTopIcons() {
        // v1.29: keep the back arrow, the title and the sleep-timer chip; only icon buttons are trimmed
        for (int i = topBar.getChildCount() - 1; i >= 2; i--)
            if (topBar.getChildAt(i) instanceof ImageView) topBar.removeViewAt(i);
        // v1.22: keep the title readable. The bar holds as many icons as fit next to a minimum title
        // width; the ⋮ always keeps its slot because it is the way into the sheet.
        int avail = getResources().getDisplayMetrics().widthPixels - Util.dp(this, 24);
        int slot = Util.dp(this, 46) + Util.dp(this, 8);
        int budget = avail - Util.dp(this, 100) - slot; // minimum title width + back arrow
        if (sleep != null && sleep.armed()) budget -= Util.dp(this, 88); // v1.29: the sleep chip needs room too
        int slots = Math.max(1, budget / slot);
        java.util.ArrayList<String> order = topOrder();
        java.util.ArrayList<String> keep = new java.util.ArrayList<>();
        if (order.contains("more")) keep.add("more");
        for (String k : order) {
            if (keep.size() >= slots) break;
            if (!keep.contains(k)) keep.add(k);
        }
        for (String key : order) {
            if (!keep.contains(key)) continue;
            switch (key) {
                case "info": topBar.addView(iconBtn(R.drawable.ic_info, v -> { showControls(); showInfo(); })); break;
                case "cc": topBar.addView(iconBtn(R.drawable.ic_cc, v -> { showControls(); subtitleDialog(); })); break;
                case "pip": topBar.addView(iconBtn(R.drawable.ic_pip, v -> enterPip())); break;
                case "list": topBar.addView(iconBtn(R.drawable.ic_playlist, v -> { showControls(); playlistDialog(); })); break;
                case "more": topBar.addView(iconBtn(R.drawable.ic_more, v -> openSheet())); break;
            }
        }
    }

    private void swapTopOrder(java.util.ArrayList<String> order, int a, int b) {
        if (b < 0 || b >= order.size()) return;
        String tmp = order.get(a);
        order.set(a, order.get(b));
        order.set(b, tmp);
        try {
            StringBuilder sb = new StringBuilder();
            for (String k : order) { if (sb.length() > 0) sb.append(','); sb.append(k); }
            Prefs.sp(this).edit().putString("top_order", sb.toString()).apply();
        } catch (Throwable ignored) {}
        buildTopIcons();
        applyTopSpacing();
    }

    private void refillTopRows(LinearLayout rowsBox, final java.util.ArrayList<String> order) {
        rowsBox.removeAllViews();
        String[] names = {"معلومات الفيديو", "الترجمة", "التصغير (نافذة صغيرة)", "قائمة التشغيل", "القائمة ⋮"};
        for (int i = 0; i < order.size(); i++) {
            final int pos = i;
            final String key = order.get(i);
            int ki = 0;
            for (int j = 0; j < TOP_KEYS.length; j++) if (TOP_KEYS[j].equals(key)) ki = j;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, Util.dp(this, 4), 0, Util.dp(this, 4));
            TextView name = new TextView(this);
            name.setText(names[ki]);
            name.setTextColor(Color.WHITE);
            name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            row.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
            TextView up = arrow("▲", pos > 0);
            up.setOnClickListener(v -> { swapTopOrder(order, pos, pos - 1); refillTopRows(rowsBox, order); });
            TextView dn = arrow("▼", pos < order.size() - 1);
            dn.setOnClickListener(v -> { swapTopOrder(order, pos, pos + 1); refillTopRows(rowsBox, order); });
            row.addView(up);
            row.addView(dn);
            rowsBox.addView(row);
        }
    }

    /** v1.13: apply the chosen button spacing to the fixed top bar icons (margins). */
    private void applyTopSpacing() {
        try {
            int sp = Prefs.integer(this, "opt_spacing", 1);
            int m = Util.dp(this, sp == 0 ? 2 : sp == 2 ? 6 : 4);
            for (int i = 0; i < topBar.getChildCount(); i++) {
                View ch = topBar.getChildAt(i);
                if (ch instanceof ImageView) {
                    LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) ch.getLayoutParams();
                    lp.setMargins(m, 0, m, 0);
                    ch.setLayoutParams(lp);
                }
            }
        } catch (Throwable ignored) {}
    }

    // ================================================================ v1.7 bottom sheet
    /** v1.28: translucent panel - the video stays visible through it, like the reference menu. */
    private android.graphics.drawable.GradientDrawable sheetBg() {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setOrientation(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM);
        g.setColors(new int[]{Color.parseColor("#F0121212"), Color.parseColor("#D60A0A0A")});
        float r = Util.dp(this, 24);
        g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        return g;
    }

    /** v1.28: side panel in landscape - anchored to the right, translucent, rounded on its inner edge. */
    private android.graphics.drawable.GradientDrawable sheetBgSide() {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setOrientation(android.graphics.drawable.GradientDrawable.Orientation.RIGHT_LEFT);
        g.setColors(new int[]{Color.parseColor("#F0121212"), Color.parseColor("#D60A0A0A")});
        float r = Util.dp(this, 24);
        g.setCornerRadii(new float[]{r, r, 0, 0, 0, 0, r, r}); // panel sits on the right: round its left edge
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
        c.setPadding(0, Util.dp(this, 12), 0, Util.dp(this, 12));
        ImageView iv = new ImageView(this);
        iv.setImageResource(icon);
        int p = Util.dp(this, 15); // v1.28: bigger circles, bigger icons
        iv.setPadding(p, p, p, p);
        iv.setBackground(Util.circle(Color.parseColor("#26FFFFFF")));
        c.addView(iv, new LinearLayout.LayoutParams(Util.dp(this, 58), Util.dp(this, 58)));
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(Color.WHITE);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, Ui.LABEL_LARGE); // v1.29: M3 label large
        t.setTypeface(Ui.medium(this));
        t.setGravity(Gravity.CENTER);
        t.setMaxLines(2);
        t.setPadding(Util.dp(this, 2), Util.dp(this, 8), Util.dp(this, 2), 0);
        c.addView(t, new LinearLayout.LayoutParams(-2, -2));
        c.setOnClickListener(v -> { l.onClick(v); });
        c.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        c.setTag(iv);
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

    private TextView chip(String txt, boolean on) {
        TextView tv = new TextView(this);
        tv.setText(txt);
        tv.setTextColor(on ? Color.WHITE : Color.parseColor("#B0B6C3"));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(Util.round(on ? Util.ACCENT : Color.parseColor("#22FFFFFF"), Util.dp(this, 18)));
        tv.setPadding(Util.dp(this, 18), Util.dp(this, 8), Util.dp(this, 18), Util.dp(this, 8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMargins(Util.dp(this, 4), Util.dp(this, 8), Util.dp(this, 4), Util.dp(this, 4));
        tv.setLayoutParams(lp);
        return tv;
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

        LinearLayout r1 = gridRow();
        r1.addView(sheetCell(R.drawable.ic_note, "مسار الصوت", v -> { closeSheet(); audioTrackDialog(); }));
        r1.addView(sheetCell(R.drawable.ic_cc, "الترجمة", v -> { closeSheet(); subtitleDialog(); }));
        r1.addView(sheetCell(R.drawable.ic_headset, "تشغيل بالخلفية", v -> { toggleBg(); closeSheet(); }));
        r1.addView(sheetCell(R.drawable.ic_pip, "نافذة عائمة", v -> { closeSheet(); enterPip(); }));
        col.addView(r1);

        LinearLayout r2 = gridRow();
        r2.addView(sheetCell(R.drawable.ic_cast, "بث للشاشة", v -> Toast.makeText(this, "البث للشاشة (Cast) مش متوفر في النسخة دي، محتاج خدمات جوجل كاست", Toast.LENGTH_LONG).show()));
        r2.addView(sheetCell(R.drawable.ic_delete, "حذف", v -> { closeSheet(); onDeleteTap(); }));
        r2.addView(sheetCell(R.drawable.ic_bookmark, "إشارة مرجعية", v -> { closeSheet(); bookmarkDialog(); }));
        LinearLayout fav = sheetCell(R.drawable.ic_heart, "المفضلة", v -> toggleFav());
        favIc = (ImageView) fav.getTag();
        r2.addView(fav);
        col.addView(r2);

        col.addView(sheetSection("خيارات التشغيل"));
        LinearLayout r3 = gridRow();
        r3.addView(sheetCell(R.drawable.ic_repeat, "تكرار A-B", v -> { closeSheet(); onOption("ab"); }));
        r3.addView(sheetCell(R.drawable.ic_eq, "الإكوالايزر", v -> { closeSheet(); eqDialog(); }));
        r3.addView(sheetCell(R.drawable.ic_bright, "السطوع", v -> { closeSheet(); brightnessDialog(); }));
        LinearLayout timerCell = sheetCell(R.drawable.ic_timer, "مؤقت النوم", v -> { closeSheet(); timerDialog(); });
        timerCellLabel = (TextView) timerCell.getChildAt(1);
        r3.addView(timerCell);
        col.addView(r3);

        LinearLayout r4 = gridRow();
        r4.addView(sheetCell(R.drawable.ic_hdr, "HDR", v -> Toast.makeText(this, "HDR مش متاح يدويًا في النسخة دي؛ التليفون بيشغّله تلقائي لو الشاشة والفيديو بيدعموه", Toast.LENGTH_LONG).show()));
        r4.addView(sheetCell(R.drawable.ic_camera, "لقطة شاشة", v -> { closeSheet(); screenshot(); }));
        r4.addView(sheetCell(R.drawable.ic_forward, "خطوة التقديم", v -> { closeSheet(); seekStepDialog(); }));
        r4.addView(sheetCell(R.drawable.ic_play, "شغّل الفيديو ده بـ VLC", v -> { closeSheet(); playThisInVlc(); }));
        r4.addView(spaceCell());
        col.addView(r4);

        // v1.30: automatic Arabic subtitles - its own section so no existing control moves
        col.addView(sheetSection("الترجمة الآلية"));
        LinearLayout r5 = gridRow();
        LinearLayout trCell = sheetCell(R.drawable.ic_cc, "ترجمة عربي", v -> { closeSheet(); translateArFlow(); });
        trCellLabel = (TextView) trCell.getChildAt(1);
        r5.addView(trCell);
        r5.addView(spaceCell());
        r5.addView(spaceCell());
        r5.addView(spaceCell());
        col.addView(r5);

        col.addView(sheetSection("وضع التكرار"));
        LinearLayout rr = new LinearLayout(this);
        rr.setOrientation(LinearLayout.HORIZONTAL);
        rr.setWeightSum(5);
        for (int i = 0; i < 5; i++) {
            final int k = i;
            LinearLayout c = sheetCell(REP_ICONS[i], REP_NAMES[i], v -> {
                repIdx = k;
                applyRep();
                showIndicator(REP_NAMES[k]);
            });
            repBtns[i] = (ImageView) c.getTag();
            rr.addView(c);
        }
        col.addView(rr);

        col.addView(sheetSection("أكتر"));
        LinearLayout br = gridRow();
        br.addView(sheetCell(R.drawable.ic_share, "مشاركة", v -> { closeSheet(); shareVideo(); }));
        br.addView(sheetCell(R.drawable.ic_more, "أخرى", v -> { closeSheet(); othersDialog(); }));
        br.addView(spaceCell());
        br.addView(spaceCell());
        col.addView(br);

        sheet.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        int h = (int) (getResources().getDisplayMetrics().heightPixels * 0.80f);
        sheetDim.addView(sheet, new FrameLayout.LayoutParams(-1, h, Gravity.BOTTOM));
        sheetPanel = sheet;
        root.addView(sheetDim, new FrameLayout.LayoutParams(-1, -1));
    }

    private void openSheet() {
        sheetOpen = true;
        setControlsVisible(false);
        refreshRepRow();
        refreshFavIcon();
        // v1.20: in landscape the bottom sheet covered the whole screen. Use a compact
        // side sheet instead (half the width, full height, scrolls inside) so the video
        // stays visible behind it. Portrait keeps the classic bottom sheet.
        boolean landscape = getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        sheetPanel.setBackground(landscape ? sheetBgSide() : sheetBg());
        if (landscape) {
            // v1.28: the panel now sits on the right (the reference layout) and slides in from that edge.
            final int w = (int) (getResources().getDisplayMetrics().widthPixels * 0.52f);
            sheetPanel.setLayoutParams(new FrameLayout.LayoutParams(w, -1, Gravity.RIGHT));
            sheetPanel.setTranslationX(w);
        } else {
            int h = (int) (getResources().getDisplayMetrics().heightPixels * 0.80f);
            sheetPanel.setLayoutParams(new FrameLayout.LayoutParams(-1, h, Gravity.BOTTOM));
            sheetPanel.setTranslationY(h);
        }
        sheetDim.setVisibility(View.VISIBLE);
        sheetDim.setAlpha(0f);
        sheetDim.animate().alpha(1f).setDuration(180).start();
        sheetPanel.animate().translationX(0).translationY(0).setDuration(Ui.DUR_MEDIUM2)
                .setInterpolator(Ui.EMPHASIZED_DECELERATE).start(); // v1.29: M3 emphasized easing
    }

    private void closeSheet() {
        boolean wasOpen = sheetOpen;
        sheetOpen = false;
        if (wasOpen) {
            boolean landscape = getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
            float out = landscape
                    ? (sheetPanel.getWidth() > 0 ? sheetPanel.getWidth() : getResources().getDisplayMetrics().widthPixels * 0.52f)
                    : (sheetPanel.getHeight() > 0 ? sheetPanel.getHeight() : getResources().getDisplayMetrics().heightPixels * 0.80f);
            if (landscape) {
                sheetPanel.animate().translationX(out).setDuration(Ui.DUR_SHORT2)
                        .setInterpolator(Ui.EMPHASIZED_ACCELERATE)
                        .withEndAction(() -> { if (!sheetOpen) sheetDim.setVisibility(View.GONE); }).start();
            } else {
                sheetPanel.animate().translationY(out).setDuration(Ui.DUR_SHORT2)
                        .setInterpolator(Ui.EMPHASIZED_ACCELERATE)
                        .withEndAction(() -> { if (!sheetOpen) sheetDim.setVisibility(View.GONE); }).start();
            }
            sheetDim.animate().alpha(0f).setDuration(180).start();
        } else {
            sheetDim.setVisibility(View.GONE);
        }
        showControls();
    }

    private void refreshRepRow() {
        for (int i = 0; i < 5; i++)
            if (repBtns[i] != null) repBtns[i].setBackground(Util.circle(i == repIdx ? Util.ACCENT : Color.parseColor("#22FFFFFF")));
    }

    private void applyRep() {
        player.setShuffleModeEnabled(repIdx == 2);
        player.setRepeatMode(repIdx == 1 || repIdx == 2 ? Player.REPEAT_MODE_ALL : repIdx == 3 ? Player.REPEAT_MODE_ONE : Player.REPEAT_MODE_OFF);
        refreshRepRow();
    }

    private String favKey(Vid v) {
        return "f_" + (v.path != null ? v.path : v.uri.toString()) + "_" + v.size;
    }

    private Set<String> favs() {
        // v1.10: wrong-typed value (from an old settings import) is removed instead of crashing
        try {
            return new HashSet<>(Prefs.sp(this).getStringSet("favs", new HashSet<String>()));
        } catch (Throwable t) {
            try {
                android.content.SharedPreferences sp2 = Prefs.sp(this);
                Object raw = sp2.getAll().get("favs");
                android.content.SharedPreferences.Editor ed = sp2.edit();
                if (raw != null) ed.putString("favs_legacy_raw", String.valueOf(raw));
                ed.remove("favs").apply();
            } catch (Throwable ignored) {}
            return new HashSet<>();
        }
    }

    private void refreshFavIcon() {
        if (favIc == null) return;
        boolean on = favs().contains(favKey(current()));
        favIc.setColorFilter(on ? Color.parseColor("#FF6B81") : Color.WHITE);
    }

    private void toggleFav() {
        Vid v = current();
        String k = favKey(v);
        Set<String> s = favs();
        boolean on;
        if (s.contains(k)) { s.remove(k); on = false; } else { s.add(k); on = true; }
        Prefs.sp(this).edit().putStringSet("favs", s).apply();
        refreshFavIcon();
        showIndicator(on ? "اتضاف للمفضلة ❤" : "اتشال من المفضلة");
    }

    private void audioTrackDialog() {
        final List<Tracks.Group> gs = new ArrayList<>();
        List<String> names = new ArrayList<>();
        names.add("تلقائي");
        for (Tracks.Group g : player.getCurrentTracks().getGroups()) {
            if (g.getType() == C.TRACK_TYPE_AUDIO && g.length > 0) {
                gs.add(g);
                Format f = g.getTrackFormat(0);
                String n = f.label != null ? f.label : f.language != null ? f.language : "مسار " + gs.size();
                if (f.sampleMimeType != null) n += " (" + f.sampleMimeType.replace("audio/", "") + ")";
                names.add(n);
            }
        }
        if (gs.isEmpty()) { Toast.makeText(this, "الفيديو ده فيه مسار صوت واحد بس", Toast.LENGTH_SHORT).show(); return; }
        dlg().setTitle("مسار الصوت").setItems(names.toArray(new String[0]), (d, w) -> {
            androidx.media3.common.TrackSelectionParameters.Builder b = player.getTrackSelectionParameters().buildUpon().clearOverridesOfType(C.TRACK_TYPE_AUDIO);
            if (w > 0) b.setOverrideForType(new TrackSelectionOverride(gs.get(w - 1).getMediaTrackGroup(), 0));
            player.setTrackSelectionParameters(b.build());
        }).show();
    }

    private void bookmarkDialog() {
        final Vid v = current();
        final String bk = "bm_" + favKey(v);
        final List<Long> marks = new ArrayList<>();
        String raw = Prefs.str(this, bk, "");
        if (raw != null && !raw.isEmpty()) for (String s : raw.split(",")) { try { marks.add(Long.parseLong(s.trim())); } catch (Exception ignored) {} }
        java.util.Collections.sort(marks);
        List<String> names = new ArrayList<>();
        names.add("＋ احفظ المكان الحالي (" + Util.formatTime(player.getCurrentPosition()) + ")");
        for (long m : marks) names.add("⏱ " + Util.formatTime(m));
        androidx.appcompat.app.AlertDialog.Builder b = dlg().setTitle("إشارات الفيديو ده")
                .setItems(names.toArray(new String[0]), (d, w) -> {
                    if (w == 0) {
                        marks.add(player.getCurrentPosition());
                        java.util.Collections.sort(marks);
                        StringBuilder sb = new StringBuilder();
                        for (long m : marks) { if (sb.length() > 0) sb.append(','); sb.append(m); }
                        Prefs.sp(this).edit().putString(bk, sb.toString()).apply();
                        Toast.makeText(this, "اتحفظت الإشارة", Toast.LENGTH_SHORT).show();
                    } else player.seekTo(marks.get(w - 1));
                });
        if (!marks.isEmpty()) b.setNeutralButton("مسح الكل", (d, w) -> {
            Prefs.sp(this).edit().remove(bk).apply();
            Toast.makeText(this, "اتمسحت الإشارات", Toast.LENGTH_SHORT).show();
        });
        b.show();
    }

    /** v1.38: are we the small floating window right now? */
    boolean inPipNow() {
        try {
            return Build.VERSION.SDK_INT >= 24 && isInPictureInPictureMode();
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * v1.38: the end of a file. The next one starts immediately, in the full screen and in the small
     * window alike, with no prompt. The only case that does not advance is the last file in the list.
     */
    void advanceAtEnd() {
        if (player == null) return;
        int next = player.getCurrentMediaItemIndex() + 1;
        if (next >= items.size()) {
            Diag.session(this, "engine=native end pos=" + player.getCurrentPosition()
                    + " dur=" + player.getDuration() + " next=none pip=" + inPipNow());
            showIndicator("الفيديو خلص");
            return;
        }
        Diag.session(this, "engine=native advance pos=" + player.getCurrentPosition()
                + " dur=" + player.getDuration() + " next=" + next + " pip=" + inPipNow());
        endPromptShown = false;
        player.seekToNextMediaItem();
        player.play();
    }

    // ================================================================ v1.30 Arabic subtitles
    private void setTrLabel(String s) {
        if (trCellLabel != null) trCellLabel.setText(s);
    }

    private void translateArFlow() {
        final Vid v = current();
        if (v == null) return;
        final String key = Prefs.str(this, "groq_key", "").trim();
        if (key.isEmpty()) {
            Ui.dialog(this).setTitle("ترجمة عربي")
                    .setMessage("عشان الترجمة تشتغل محتاج مفتاح Groq. اعمل حساب مجاني من console.groq.com/keys "
                            + "وحط المفتاح في الإعدادات ← الترجمة العربية.")
                    .setPositiveButton("افتح الإعدادات", (d, w) -> startActivity(new Intent(this, SettingsActivity.class)))
                    .setNegativeButton("بعدين", null).show();
            return;
        }
        if (TrSubs.has(this, v)) {
            Ui.dialog(this).setTitle("ترجمة عربي")
                    .setMessage("فيه ترجمة عربية محفوظة للفيديو ده من قبل. أشغّلها؟")
                    .setPositiveButton("شغّلها", (d, w) -> attachSubtitleExo(TrSubs.srtFor(this, v), "عربي (آلي)"))
                    .setNeutralButton("اعملها من جديد", (d, w) -> consentThenTranslate(v, key))
                    .setNegativeButton("إلغاء", null).show();
            return;
        }
        consentThenTranslate(v, key);
    }

    /** The consent screen: says exactly what leaves the phone, and cancel does nothing. */
    private void consentThenTranslate(final Vid v, final String key) {
        String name = v.name == null ? "الفيديو الحالي" : v.name;
        Ui.dialog(this).setTitle("ترجمة عربي")
                .setMessage("قبل ما نبدأ، ده اللي هيحصل:\n\n"
                        + "• هيتبعت الصوت بس من الفيديو (من غير الصورة) لخدمة Groq لتحويل الكلام لنص.\n"
                        + "• بعدها النص بيتترجم للعربي عن طريق نفس الخدمة.\n"
                        + "• الفيديو نفسه مش بيتبعت ولا بيترفع على أي حتة.\n"
                        + "• الترجمة بتتخزن على تليفونك، وبعد أول مرة بتشتغل من غير إنترنت.\n\n"
                        + "الملف: " + name)
                .setPositiveButton("ابدأ الترجمة", (d, w) -> startTranslate(v, key))
                .setNegativeButton("إلغاء", null).show();
    }

    private void startTranslate(final Vid v, final String key) {
        LinearLayout box = Ui.column(this);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int pad = Ui.dp(this, 20);
        box.setPadding(pad, Ui.dp(this, 4), pad, Ui.dp(this, 4));
        final TextView st = Ui.text(this, "بيبدأ…", Ui.BODY_MEDIUM, Ui.ON_SURFACE, Ui.regular(this));
        st.setPadding(0, 0, 0, Ui.dp(this, 12));
        final com.google.android.material.progressindicator.LinearProgressIndicator bar =
                new com.google.android.material.progressindicator.LinearProgressIndicator(this);
        bar.setIndeterminate(true);
        bar.setTrackCornerRadius(Ui.dp(this, 4));
        bar.setIndicatorColor(Ui.TERTIARY);
        box.addView(st);
        box.addView(bar, new LinearLayout.LayoutParams(-1, Ui.dp(this, 6)));

        final androidx.appcompat.app.AlertDialog d = Ui.dialog(this)
                .setTitle("ترجمة عربي").setView(box).setCancelable(false)
                .setNegativeButton("إلغاء", null).create();
        d.setOnShowListener(x -> d.getButton(androidx.appcompat.app.AlertDialog.BUTTON_NEGATIVE)
                .setOnClickListener(b -> {
                    if (trJob != null) { trJob.cancel(); trJob = null; }
                    d.dismiss();
                    trProgress = null;
                    setTrLabel("ترجمة عربي");
                    showIndicator("الترجمة اتلغت");
                }));
        trProgress = d;
        d.show();
        setTrLabel("بيترجم…");

        trJob = TrSubs.start(this, v, key, new TrSubs.Cb() {
            @Override public void onProgress(int chunk, int total, String stage) {
                st.setText(stage + " — " + chunk + " من " + total);
                bar.setIndeterminate(false);
                bar.setMax(total);
                bar.setProgress(chunk);
                setTrLabel(stage + " " + chunk + "/" + total);
            }

            @Override public void onDone(File srt) {
                trJob = null;
                if (trProgress != null) { trProgress.dismiss(); trProgress = null; }
                setTrLabel("ترجمة عربي");
                attachSubtitleExo(srt, "عربي (آلي)");
            }

            @Override public void onError(String message) {
                trJob = null;
                if (trProgress != null) { trProgress.dismiss(); trProgress = null; }
                setTrLabel("ترجمة عربي");
                Toast.makeText(PlayerActivity.this, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    // ================================================================ v1.29 sleep timer
    private void timerDialog() {
        final int[] mins = {10, 20, 30, 45, 60, 90};
        final String[] names = {"١٠ دقايق", "٢٠ دقيقة", "٣٠ دقيقة", "٤٥ دقيقة", "ساعة", "ساعة ونص"};

        LinearLayout col = Ui.column(this);
        col.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int pad = Ui.dp(this, 20);
        col.setPadding(pad, Ui.dp(this, 2), pad, Ui.dp(this, 6));

        TextView status = Ui.text(this, sleepStatusText(), Ui.BODY_MEDIUM,
                sleep.armed() ? Ui.TERTIARY : Ui.ON_SURFACE_VARIANT, Ui.regular(this));
        status.setPadding(0, 0, 0, Ui.dp(this, 14));
        col.addView(status);

        java.util.List<MaterialButton> durationBtns = new java.util.ArrayList<>();
        for (int row = 0; row < 2; row++) {
            LinearLayout r = Ui.row(this);
            r.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            for (int i = row * 3; i < row * 3 + 3; i++) {
                final int m = mins[i];
                MaterialButton b = sleepChip(names[i], false);
                durationBtns.add(b);
                b.setTag(m);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
                lp.setMargins(Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3));
                r.addView(b, lp);
            }
            col.addView(r);
        }

        MaterialButton endBtn = sleepChip("وقف بعد الفيديو ده", true);
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(-1, -2);
        elp.setMargins(Ui.dp(this, 3), Ui.dp(this, 10), Ui.dp(this, 3), Ui.dp(this, 3));
        col.addView(endBtn, elp);

        MaterialButton cancelBtn = sleepChip("إلغاء المؤقت", false);
        cancelBtn.setVisibility(sleep.armed() ? View.VISIBLE : View.GONE);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
        clp.setMargins(Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3));
        col.addView(cancelBtn, clp);

        final androidx.appcompat.app.AlertDialog d = Ui.dialog(this)
                .setTitle("مؤقت النوم").setView(col).setNegativeButton("قفل", null).create();

        for (MaterialButton b : durationBtns)
            b.setOnClickListener(v -> { armSleepClock((Integer) v.getTag()); d.dismiss(); });
        endBtn.setOnClickListener(v -> { armSleepEnd(); d.dismiss(); });
        cancelBtn.setOnClickListener(v -> { cancelSleep(); d.dismiss(); });
        d.show();
    }

    private MaterialButton sleepChip(String text, boolean filled) {
        MaterialButton b = new MaterialButton(this, null,
                filled ? 0 : com.google.android.material.R.attr.materialButtonOutlinedStyle);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(Ui.LABEL_LARGE);
        b.setTypeface(Ui.medium(this));
        b.setCornerRadius(Ui.dp(this, 20));
        b.setInsetTop(0);
        b.setInsetBottom(0);
        b.setMinHeight(Ui.dp(this, 48));
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(filled ? Ui.TERTIARY_CONTAINER : Ui.SURFACE_CONTAINER_HIGH));
        b.setTextColor(filled ? Ui.ON_TERTIARY_CONTAINER : Ui.ON_SURFACE);
        b.setStrokeColor(android.content.res.ColorStateList.valueOf(Ui.OUTLINE_VARIANT));
        b.setStrokeWidth(filled ? 0 : Ui.dp(this, 1));
        Ui.pressSpring(b);
        return b;
    }

    private String sleepStatusText() {
        if (sleep == null || !sleep.armed()) return "مفيش مؤقت شغال دلوقتي";
        if (sleep.kind() == SleepTimer.END_OF_VIDEO) return "هيوقف لما الفيديو ده يخلص، والفيديو اللي بعده مش هيبدأ";
        return "فاضل " + Util.formatTime(sleep.remainingMs()) + " وهيوقف التشغيل";
    }

    private void armSleepClock(int mins) {
        sleep.armClock(mins);
        if (player != null) player.setPauseAtEndOfMediaItems(false);
        startSleepService();
        refreshSleepUi();
        showIndicator("هيوقف بعد " + mins + " دقيقة");
    }

    private void armSleepEnd() {
        sleep.armEndOfVideo();
        if (player != null) player.setPauseAtEndOfMediaItems(true); // the next video must not start
        startSleepService();
        refreshSleepUi();
        showIndicator("هيوقف لما الفيديو ده يخلص");
    }

    private void cancelSleep() {
        sleep.cancel();
        if (player != null) player.setPauseAtEndOfMediaItems(false);
        if (!bgOn) stopSleepService();
        refreshSleepUi();
        showIndicator("المؤقت اتلغى");
    }

    /** Keeps the process alive while a timer is armed, so the timer still fires in the background. */
    private void startSleepService() {
        if (bgOn) return; // background playback already keeps the process alive
        try {
            Intent si = new Intent(this, BgService.class).putExtra("sleep", true);
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(si); else startService(si);
        } catch (Throwable ignored) {
        }
    }

    private void stopSleepService() {
        try { stopService(new Intent(this, BgService.class)); } catch (Throwable ignored) {
        }
    }

    private void refreshSleepUi() {
        if (timerChip == null) return;
        boolean armed = sleep != null && sleep.armed();
        timerChip.setVisibility(armed ? View.VISIBLE : View.GONE);
        if (armed != sleepChipShown) {
            sleepChipShown = armed;
            buildTopIcons(); // re-fit the top icons: the chip takes a slot while it is shown
        }
        if (armed && timerChip.getParent() == null) {
            LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(-2, -2);
            chipLp.setMargins(Ui.dp(this, 6), 0, Ui.dp(this, 6), 0);
            topBar.addView(timerChip, chipLp);
        } else if (!armed && timerChip.getParent() != null) {
            topBar.removeView(timerChip);
        }
        if (timerCellLabel != null)
            timerCellLabel.setText(armed
                    ? (sleep.kind() == SleepTimer.END_OF_VIDEO ? "مؤقت النوم • آخر الفيديو" : "مؤقت النوم • " + Util.formatTime(sleep.remainingMs()))
                    : "مؤقت النوم");
        if (!armed) return;
        timerChip.setText(sleep.kind() == SleepTimer.END_OF_VIDEO ? "⏱ بعد الفيديو" : "⏱ " + Util.formatTime(sleep.remainingMs()));
    }

    /** v1.29: the timer really stops playback, releases the screen and drops the background service. */
    private void onSleepFired(String reason) {
        savePos();
        boolean pip = Build.VERSION.SDK_INT >= 24 && isInPictureInPictureMode();
        if (player != null) {
            try { player.setPauseAtEndOfMediaItems(false); } catch (Throwable ignored) {
            }
            try { player.pause(); } catch (Throwable ignored) {
            }
            try { player.stop(); } catch (Throwable ignored) {
            }
        }
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (root != null) root.setKeepScreenOn(false);
        bgOn = false;
        stopSleepService();
        refreshSleepUi();
        if (pip) { finishAndRemoveTask(); return; }
        setControlsVisible(false);
        showIndicator("مؤقت النوم: التشغيل اتوقف والشاشة هتنام");
    }

    private void brightnessDialog() {
        final TextView lab = new TextView(this);
        lab.setTextColor(Color.WHITE); lab.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18); lab.setGravity(Gravity.CENTER);
        final SeekBar sb = new SeekBar(this);
        sb.setMax(100);
        float cur = getWindow().getAttributes().screenBrightness;
        if (cur < 0) {
            try { cur = Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS) / 255f; }
            catch (Exception e) { cur = 0.5f; }
        }
        final float start = cur;
        sb.setProgress(Math.round(cur * 100));
        lab.setText(sb.getProgress() + "%");
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean u) {
                if (!u) return;
                brightness = Math.max(0.01f, p / 100f);
                WindowManager.LayoutParams lp = getWindow().getAttributes();
                lp.screenBrightness = brightness;
                getWindow().setAttributes(lp);
                if (Prefs.rememberBrightness(PlayerActivity.this)) Prefs.saveBrightness(PlayerActivity.this, brightness);
                lab.setText(p + "%");
            }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
        });
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(Util.dp(this, 20), Util.dp(this, 16), Util.dp(this, 20), Util.dp(this, 8));
        l.addView(lab); l.addView(sb);
        dlg().setTitle("السطوع").setView(l).setPositiveButton("تمام", null).show();
    }

    private void shareVideo() {
        Vid v = current();
        Uri share = null;
        if (v.path != null) {
            try { share = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", new File(v.path)); } catch (Exception ignored) {}
        }
        if (share == null && "content".equals(v.uri.getScheme())) share = v.uri;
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

    private void othersDialog() {
        final String[] labels = {"السرعة", "مرآة الفيديو", "الوضع الليلي", "قفل التدوير", "كتم الصوت", "تقوية الصوت", "مكان الملف", "تغيير الاسم", "معلومات الفيديو", "قفل الشاشة", "ملاءمة الصورة", "خطوة التقديم"};
        dlg().setTitle("خيارات تانية").setItems(labels, (d, w) -> {
            switch (w) {
                case 0: speedDialog(); break;
                case 1: mirror = !mirror; applyZoom(); refreshOptionState(); showIndicator(mirror ? "المرآة شغالة" : "المرآة اتقفلت"); break;
                case 2: nightOn = !nightOn; nightOverlay.setVisibility(nightOn ? View.VISIBLE : View.GONE); refreshOptionState(); break;
                case 3: rotateCycle(); break;
                case 4: muted = !muted; player.setVolume(muted ? 0f : 1f); refreshOptionState(); showIndicator(muted ? "مكتوم" : "الصوت رجع"); break;
                case 5: boostDialog(); break;
                case 6: showLocation(); break;
                case 7: renameDialog(); break;
                case 8: showInfo(); break;
                case 9: setLocked(true); break;
                case 10: resizeDialog(); break; // v1.23
                case 11: seekStepDialog(); break; // v1.23
            }
        }).show();
    }

    // ---------------------------------------------------------------- lifecycle
    @Override protected void onPause() {
        super.onPause();
        savePos();
        boolean pip = Build.VERSION.SDK_INT >= 24 && isInPictureInPictureMode();
        if (player != null && !bgOn && !pip) {
            if (player.isPlaying()) resumeInPip = true;
            player.pause();
        }
    }

    @Override
    public void onPictureInPictureModeChanged(boolean in, android.content.res.Configuration c) {
        super.onPictureInPictureModeChanged(in, c);
        // v1.21: the small window gets a fresh window with the phone's own brightness; put the chosen
        // level back right away and again once the transition settles, and again when going full screen
        ui.post(this::applyBrightness);
        ui.postDelayed(this::applyBrightness, 400);
        if (in) {
            wasInPip = true;
            setControlsVisible(false);
            if (shotBtn != null) shotBtn.setVisibility(View.GONE);
            if (resumeInPip && player != null) { resumeInPip = false; player.play(); }
        } else {
            wasInPip = false;
            updateShotBtn();
            if (isFinishing()) onPipWindowClosed(); // ✕ on the small window
        }
    }

    /**
     * v1.23: closing the small window used to leave the sound running behind the app. Closing it, the
     * back button while shrunk, or leaving the app with the window open now stops and releases the player.
     */
    private void onPipWindowClosed() {
        savePos();
        if (player != null) {
            try { player.pause(); } catch (Throwable ignored) {}
            try { player.stop(); } catch (Throwable ignored) {}
            try { player.clearMediaItems(); } catch (Throwable ignored) {}
            try { player.release(); } catch (Throwable ignored) {}
            player = null;
        }
        bgOn = false;
        try { stopService(new Intent(this, BgService.class)); } catch (Throwable ignored) {}
        if (!isFinishing()) finish();
    }

    @Override protected void onStop() {
        super.onStop();
        // v1.23: the activity is only stopped once the small window is really gone - in PiP it stays
        // started - so this catches the ✕ and the back button even on phones that skip the callback.
        if (wasInPip && !isChangingConfigurations()) {
            wasInPip = false;
            onPipWindowClosed();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (live == this) live = null;
        if (sleep != null) sleep.clearListener();
        if (trJob != null) { trJob.cancel(); trJob = null; } // v1.30: never leave a job running
        ui.removeCallbacksAndMessages(null);
        try { if (pipReceiver != null) unregisterReceiver(pipReceiver); } catch (Exception ignored) {}
        stopService(new Intent(this, BgService.class));
        if (enhancer != null) { try { enhancer.release(); } catch (Exception ignored) {} }
        if (player != null) { player.release(); player = null; }
    }
}
