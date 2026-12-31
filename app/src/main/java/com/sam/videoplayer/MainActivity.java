package com.sam.videoplayer;

import android.Manifest;
import android.app.Activity;
import android.content.ContentUris;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Size;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private final List<Vid> all = new ArrayList<>();
    private final List<Vid> shown = new ArrayList<>();   // videos currently playable (playlist)
    private final List<Row> rows = new ArrayList<>();
    private String currentDir = null;
    private TextView titleTv;
    private static class Row { Vid v; boolean folder; String dir; String title, meta; }
    static final String FAVDIR = "\u0001fav";
    private static String favKey(Vid v) { return "f_" + (v.path != null ? v.path : (v.uri != null ? v.uri.toString() : String.valueOf(v.name))) + "_" + v.size; }
    private Adapter adapter;
    private TextView empty;
    private TextView count;
    private TextView diagBtn;
    private TextView permBtn;
    // v1.15: home view modes (folders / flat list / grid) + long-press selection with Move
    private GridView list;
    private boolean grid = false;
    private boolean selecting = false;
    private final java.util.Set<Long> selectedIds = new java.util.HashSet<>();
    private LinearLayout selBar;
    private TextView selCount;
    private TextView selAll;
    private final ExecutorService pool = Executors.newFixedThreadPool(3);
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final android.util.LruCache<Long, Bitmap> cache = new android.util.LruCache<>(150);

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        // v1.13: any startup failure shows a real screen with a report button instead of
        // the app silently vanishing right after launch (Sam's launcher icon instant-exit)
        try {
        // v1.41: the lock comes before anything else is built, and never builds the app behind it
        if (AppLock.shouldLock(this)) {
            AppLock.gate(this);
            return;
        }
        Diag.crumb(this, "main.onCreate.start");
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Util.BG);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        // header
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(Util.dp(this, 20), Util.dp(this, 22), Util.dp(this, 12), Util.dp(this, 10));
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(this);
        title.setText("مشغل فيديو");
        titleTv = title;
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, Ui.HEADLINE_MEDIUM); // v1.29: M3 headline
        title.setTypeface(Ui.bold(this));
        title.setTypeface(Typeface.DEFAULT_BOLD);
        count = new TextView(this);
        count.setTextColor(Color.parseColor("#8A90A0"));
        count.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        titles.addView(title);
        titles.addView(count);
        header.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        // v1.22: the side drawer's handle
        ImageView menu = new ImageView(this);
        menu.setImageResource(R.drawable.ic_menu);
        menu.setPadding(Util.dp(this, 11), Util.dp(this, 11), Util.dp(this, 11), Util.dp(this, 11));
        menu.setBackground(Util.circle(Util.CARD));
        menu.setContentDescription("القايمة");
        menu.setOnClickListener(v -> openDrawer());
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(Util.dp(this, 46), Util.dp(this, 46));
        mlp.setMarginEnd(Util.dp(this, 10));
        header.addView(menu, mlp);

        ImageView open = new ImageView(this);
        open.setImageResource(R.drawable.ic_folder);
        open.setPadding(Util.dp(this, 11), Util.dp(this, 11), Util.dp(this, 11), Util.dp(this, 11));
        open.setBackground(Util.circle(Util.CARD));
        open.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("video/*");
            startActivityForResult(i, 77);
        });
        header.addView(open, new LinearLayout.LayoutParams(Util.dp(this, 46), Util.dp(this, 46)));
        // v1.15: visible view-mode switch (Sam asked where it is; it was buried in Settings)
        ImageView viewBtn = new ImageView(this);
        viewBtn.setImageResource(R.drawable.ic_grid);
        viewBtn.setPadding(Util.dp(this, 11), Util.dp(this, 11), Util.dp(this, 11), Util.dp(this, 11));
        viewBtn.setBackground(Util.circle(Util.CARD));
        viewBtn.setOnClickListener(v -> cycleHomeMode());
        LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(Util.dp(this, 46), Util.dp(this, 46));
        vp.setMarginStart(Util.dp(this, 8));
        header.addView(viewBtn, vp);
        // v1.16: visible sort control (newest/oldest/name/size/duration)
        ImageView sortBtn = new ImageView(this);
        sortBtn.setImageResource(R.drawable.ic_sort);
        sortBtn.setPadding(Util.dp(this, 11), Util.dp(this, 11), Util.dp(this, 11), Util.dp(this, 11));
        sortBtn.setBackground(Util.circle(Util.CARD));
        sortBtn.setOnClickListener(v -> sortDialog());
        LinearLayout.LayoutParams sbp = new LinearLayout.LayoutParams(Util.dp(this, 46), Util.dp(this, 46));
        sbp.setMarginStart(Util.dp(this, 8));
        header.addView(sortBtn, sbp);
        ImageView gear = new ImageView(this);
        gear.setImageResource(R.drawable.ic_settings);
        gear.setPadding(Util.dp(this, 11), Util.dp(this, 11), Util.dp(this, 11), Util.dp(this, 11));
        gear.setBackground(Util.circle(Util.CARD));
        gear.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(Util.dp(this, 46), Util.dp(this, 46));
        gp.setMarginStart(Util.dp(this, 8));
        header.addView(gear, gp);
        root.addView(header);

        // v1.36: the update card. Invisible until the release body says there is a newer versionCode.
        updateCard = new LinearLayout(this);
        updateCard.setOrientation(LinearLayout.VERTICAL);
        updateCard.setBackground(Util.round(Color.parseColor("#1E3A5F"), Util.dp(this, 16)));
        updateCard.setPadding(Util.dp(this, 14), Util.dp(this, 12), Util.dp(this, 14), Util.dp(this, 12));
        updateCard.setVisibility(View.GONE);
        updateTitle = new TextView(this);
        updateTitle.setTextColor(Color.WHITE);
        updateTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        updateCard.addView(updateTitle);
        updateSub = new TextView(this);
        updateSub.setTextColor(Color.parseColor("#B9BEC9"));
        updateSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        updateSub.setPadding(0, Util.dp(this, 4), 0, Util.dp(this, 8));
        updateCard.addView(updateSub);
        TextView updateBtn = new TextView(this);
        updateBtn.setText("نزّل التحديث");
        updateBtn.setTextColor(Color.WHITE);
        updateBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        updateBtn.setGravity(Gravity.CENTER);
        updateBtn.setPadding(Util.dp(this, 12), Util.dp(this, 10), Util.dp(this, 12), Util.dp(this, 10));
        updateBtn.setBackground(Util.round(Util.TEAL, Util.dp(this, 12)));
        updateBtn.setOnClickListener(v -> askUpdate());
        updateCard.addView(updateBtn);
        LinearLayout.LayoutParams uclp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        uclp.setMargins(Util.dp(this, 16), 0, Util.dp(this, 16), Util.dp(this, 6));
        root.addView(updateCard, uclp);

        // search
        EditText search = new EditText(this);
        search.setHint("ابحث عن فيديو");
        search.setHintTextColor(Color.parseColor("#6B7280"));
        search.setTextColor(Color.WHITE);
        search.setSingleLine(true);
        search.setBackground(Ui.rounded(this, Util.CARD, 20)); // v1.29
        search.setPadding(Util.dp(this, 16), Util.dp(this, 12), Util.dp(this, 16), Util.dp(this, 12));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.setMargins(Util.dp(this, 16), Util.dp(this, 4), Util.dp(this, 16), Util.dp(this, 8));
        root.addView(search, sp);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) { filter(s.toString()); }
            public void afterTextChanged(Editable s) {}
        });

        FrameLayout body = new FrameLayout(this);
        grid = homeMode() == 2;
        list = new GridView(this);
        list.setNumColumns(grid ? 2 : 1);
        list.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        list.setSelector(android.R.color.transparent);
        list.setClipToPadding(false);
        list.setPadding(Util.dp(this, 12), 0, Util.dp(this, 12), Util.dp(this, 16));
        adapter = new Adapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, pos, id) -> onRow(pos));
        // v1.15: long-press a video to select it; then tap more, and use the Move bar
        list.setOnItemLongClickListener((p, v, pos, id) -> {
            Row r = rows.get(pos);
            // v1.39: a folder is never excluded from here any more. Sam asked for this by name: a
            // press on a folder opens it, and nothing asks him about excluding anything. Excluding
            // lives in Settings -> المجلدات المستبعدة, where he adds and removes by hand.
            if (r.folder) return false;
            if (r.v == null) return false;
            selecting = true;
            selectedIds.add(r.v.id);
            updateSelBar();
            adapter.notifyDataSetChanged();
            return true;
        });
        body.addView(list);
        empty = new TextView(this);
        empty.setTextColor(Color.parseColor("#8A90A0"));
        empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(Util.dp(this, 32), 0, Util.dp(this, 32), 0);
        body.addView(empty, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        diagBtn = new TextView(this);
        diagBtn.setText("📤 ابعت تقرير حالة للمطوّر");
        diagBtn.setTextColor(Color.WHITE);
        diagBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        diagBtn.setGravity(Gravity.CENTER);
        diagBtn.setPadding(Util.dp(this, 20), Util.dp(this, 12), Util.dp(this, 20), Util.dp(this, 12));
        diagBtn.setBackground(Util.round(Util.TEAL, Util.dp(this, 14)));
        diagBtn.setVisibility(View.GONE);
        diagBtn.setOnClickListener(v -> Diag.share(this));
        FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        dlp.bottomMargin = Util.dp(this, 28);
        body.addView(diagBtn, dlp);
        // v1.14: explicit grant button - the launch path never auto-requests the permission
        permBtn = new TextView(this);
        permBtn.setText("✅ السماح بالوصول للفيديوهات");
        permBtn.setTextColor(Color.WHITE);
        permBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        permBtn.setGravity(Gravity.CENTER);
        permBtn.setPadding(Util.dp(this, 20), Util.dp(this, 12), Util.dp(this, 20), Util.dp(this, 12));
        permBtn.setBackground(Ui.pill(this, Util.ACCENT)); // v1.29
        permBtn.setVisibility(View.GONE);
        permBtn.setOnClickListener(v -> askPermission());
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        plp.bottomMargin = Util.dp(this, 84);
        body.addView(permBtn, plp);
        // v1.16: selection action bar - move / copy / share / delete + select-all / cancel
        selBar = new LinearLayout(this);
        selBar.setOrientation(LinearLayout.VERTICAL);
        selBar.setGravity(Gravity.CENTER);
        selBar.setBackground(Ui.rounded(this, Util.CARD, 24)); // v1.29
        selBar.setPadding(Util.dp(this, 10), Util.dp(this, 8), Util.dp(this, 10), Util.dp(this, 8));
        selBar.setVisibility(View.GONE);
        LinearLayout selRow1 = new LinearLayout(this);
        selRow1.setOrientation(LinearLayout.HORIZONTAL);
        selRow1.setGravity(Gravity.CENTER);
        LinearLayout selRow2 = new LinearLayout(this);
        selRow2.setOrientation(LinearLayout.HORIZONTAL);
        selRow2.setGravity(Gravity.CENTER);
        selCount = selBtn("نقل", true);
        selCount.setOnClickListener(v -> startMoveSelection());
        addSelBtn(selRow1, selCount);
        TextView copyBtn = selBtn("نسخ", false);
        copyBtn.setOnClickListener(v -> startCopySelection());
        addSelBtn(selRow1, copyBtn);
        TextView shareBtn = selBtn("مشاركة", false);
        shareBtn.setOnClickListener(v -> shareSelected());
        addSelBtn(selRow1, shareBtn);
        TextView delBtn = selBtn("حذف", false);
        delBtn.setOnClickListener(v -> deleteSelected());
        addSelBtn(selRow1, delBtn);
        selAll = selBtn("تحديد الكل", false);
        selAll.setOnClickListener(v -> toggleSelectAll());
        addSelBtn(selRow2, selAll);
        TextView cancelSel = selBtn("إلغاء", false);
        cancelSel.setOnClickListener(v -> { selecting = false; selectedIds.clear(); updateSelBar(); adapter.notifyDataSetChanged(); });
        addSelBtn(selRow2, cancelSel);
        selBar.addView(selRow1);
        selBar.addView(selRow2);
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        slp.bottomMargin = Util.dp(this, 140);
        body.addView(selBar, slp);
        root.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        // v1.22: the content sits in a shell so the side drawer can slide over it
        FrameLayout shell = new FrameLayout(this);
        shell.addView(root, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(shell);
        buildDrawer(shell);

        Diag.crumb(this, "main.onCreate.content");
        checkCrashReport();
        checkUpdate();
        ensurePermission();
        } catch (Throwable t) {
            Diag.crumb(this, "main.onCreate.failed");
            Diag.logCrash(this, t);
            showFatal("الشاشة الرئيسية مقدرتش تفتح صح. التقرير الفني اتسجّل، ابعته للمطوّر من الزرار تحت.");
        }
    }

    /** v1.13: guaranteed-visible fallback when startup fails before the normal UI is ready. */
    private void showFatal(String msg) {
        try {
            LinearLayout root = new LinearLayout(this);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setGravity(Gravity.CENTER);
            root.setBackgroundColor(Util.BG);
            TextView e = new TextView(this);
            e.setText(msg);
            e.setTextColor(Color.WHITE);
            e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            e.setGravity(Gravity.CENTER);
            e.setPadding(Util.dp(this, 32), 0, Util.dp(this, 32), Util.dp(this, 24));
            root.addView(e);
            TextView btn = new TextView(this);
            btn.setText("📤 ابعت تقرير حالة");
            btn.setTextColor(Color.WHITE);
            btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            btn.setGravity(Gravity.CENTER);
            btn.setPadding(Util.dp(this, 20), Util.dp(this, 12), Util.dp(this, 20), Util.dp(this, 12));
            btn.setBackground(Util.round(Util.TEAL, Util.dp(this, 14)));
            btn.setOnClickListener(v -> Diag.share(this));
            root.addView(btn);
            setContentView(root);
        } catch (Throwable ignored) {}
    }

    private String perm() {
        return Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_VIDEO : Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    private void ensurePermission() {
        if (checkSelfPermission(perm()) == PackageManager.PERMISSION_GRANTED) {
            if (permBtn != null) permBtn.setVisibility(View.GONE);
            load();
        } else {
            // v1.14: never auto-request at launch. The system permission dialog is the only
            // non-view system interaction on the launch path, and on some phones it can kill
            // the caller mid-startup; asking on a deliberate tap is the safe moment.
            Diag.crumb(this, "main.perm.denied");
            empty.setText("محتاج إذن الوصول للفيديوهات عشان أعرض اللي على تليفونك.\nدوس الزرار تحت للسماح.");
            if (permBtn != null) permBtn.setVisibility(View.VISIBLE);
        }
    }

    /** v1.14: user-initiated permission request, guarded and logged; falls back to app settings. */
    private void askPermission() {
        Diag.crumb(this, "main.perm.requesting");
        try {
            requestPermissions(new String[]{perm()}, 5);
        } catch (Throwable t) {
            Diag.crumb(this, "main.perm.request.failed");
            Diag.logCrash(this, t);
            Toast.makeText(this, "مقدرتش أفتح طلب الإذن. هفتح إعدادات التطبيق، امنح إذن الفيديوهات من هناك.", Toast.LENGTH_LONG).show();
            try { startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))); } catch (Throwable ignored) {}
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        try {
            Diag.crumb(this, "main.perm.result");
            if (r.length > 0 && r[0] == PackageManager.PERMISSION_GRANTED) {
                if (permBtn != null) permBtn.setVisibility(View.GONE);
                load();
            } else {
                empty.setText("من غير الإذن مش هقدر أعرض الفيديوهات. تقدر تفتح فيديو بزرار المجلد فوق، أو تدي الإذن من إعدادات التطبيق.");
            }
        } catch (Throwable t) {
            Diag.crumb(this, "main.perm.result.failed");
            Diag.logCrash(this, t);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        try {
            if (checkSelfPermission(perm()) == PackageManager.PERMISSION_GRANTED) load();
        } catch (Throwable t) {
            // v1.13: record, never die silently
            Diag.crumb(this, "main.onResume.failed");
            Diag.logCrash(this, t);
        }
    }

    private LinearLayout updateCard;
    private TextView updateTitle, updateSub;
    private Updater.Release updateRelease;

    /** v1.36: ask GitHub once per launch. Silence on any failure — never a made-up update. */
    private void checkUpdate() {
        try {
            Updater.check(this, r -> {
                if (r == null || isFinishing() || updateCard == null) return;
                updateRelease = r;
                updateTitle.setText("فيه تحديث جديد — " + r.name);
                updateSub.setText("النسخة اللي عندك " + Updater.installedCode(this) + "، والجديدة " + r.versionCode);
                updateCard.setVisibility(View.VISIBLE);
            });
        } catch (Throwable ignored) {
        }
    }

    private void askUpdate() {
        if (updateRelease == null) return;
        new android.app.AlertDialog.Builder(this)
                .setTitle("أنزّل التحديث؟")
                .setMessage("هينزل ملف التطبيق الجديد، وبعدها النظام هيسألك تأكّد التثبيت.\n\nإعداداتك وفيديوهاتك مش هتتأثر.")
                .setPositiveButton("نزّل", (d, w) -> {
                    updateSub.setText("بنزّل… سيبه شغال لحد ما يخلص");
                    Updater.downloadAndInstall(this, updateRelease, res -> {
                        if (res != null) updateSub.setText("التحديث نزل. كمل التثبيت من الشاشة اللي فتحت.");
                    });
                })
                .setNegativeButton("بعدين", null)
                .show();
    }

    android.widget.AbsListView testList() { return list; } // v1.39

    private void load() {
        pool.execute(() -> {
            List<Vid> out = new ArrayList<>();
            String[] proj = {MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME,
                    MediaStore.Video.Media.SIZE, MediaStore.Video.Media.DURATION, MediaStore.Video.Media.DATA,
                    MediaStore.Video.Media.DATE_ADDED};
            // v1.35: every storage volume, not just the primary one. Before this a video on a memory
            // card was simply missing from the list, with nothing on screen saying why.
            for (Uri volume : videoVolumes()) {
                try (Cursor c = getContentResolver().query(volume, proj, null, null,
                        MediaStore.Video.Media.DATE_ADDED + " DESC")) {
                    while (c != null && c.moveToNext()) {
                        Vid v = new Vid();
                        v.id = c.getLong(0);
                        v.name = c.getString(1);
                        v.size = c.getLong(2);
                        v.duration = c.getLong(3);
                        v.path = c.getString(4);
                        v.added = c.getLong(5);
                        v.uri = ContentUris.withAppendedId(volume, v.id);
                        if (v.path != null) {
                            File p = new File(v.path).getParentFile();
                            v.folder = p != null ? p.getName() : "";
                        } else v.folder = "";
                        out.add(v);
                    }
                } catch (Exception e) {
                    Diag.crumb(this, "main.load.volume.fail");
                }
            }
            java.util.Collections.sort(out, (x, y) -> Long.compare(y.added, x.added));
            ui.post(() -> {
                all.clear();
                all.addAll(out);
                Diag.crumb(this, "main.load.count=" + out.size());
                filter("");
            });
        });
    }

    /**
     * v1.35: one URI per mounted storage volume. MediaStore's "external" is an aggregate on API 29+,
     * but asking each volume by name is explicit and also covers a card the aggregate misses.
     */
    java.util.List<Uri> videoVolumes() {
        java.util.List<Uri> uris = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                for (String vol : MediaStore.getExternalVolumeNames(this)) {
                    uris.add(MediaStore.Video.Media.getContentUri(vol));
                }
            } catch (Throwable ignored) {
            }
        }
        if (uris.isEmpty()) uris.add(MediaStore.Video.Media.EXTERNAL_CONTENT_URI);
        return uris;
    }

    private String lastQuery = "";

    private void filter(String q) { lastQuery = q; refresh(); }

    /** v1.11: a rendering failure shows an error + diagnostics button instead of crashing or a dead black page. */
    private void refresh() {
        try {
            refreshInner();
        } catch (Throwable t) {
            try {
                rows.clear();
                adapter.notifyDataSetChanged();
                empty.setText("حصل خطأ في عرض القايمة. ابعت تقرير حالة للمطوّر من الزرار تحت.");
            } catch (Throwable ignored) {}
        }
        try { if (diagBtn != null) diagBtn.setVisibility(rows.isEmpty() ? View.VISIBLE : View.GONE); } catch (Throwable ignored) {}
    }

    private void refreshInner() {
        boolean folderView = homeMode() == 0;
        String lq = lastQuery.trim().toLowerCase();
        rows.clear();
        shown.clear();
        if (!folderView) currentDir = null;
        final java.util.Set<String> excl = exclSet();
        // v1.22: the drawer's date filter narrows the folder list and the video list the same way
        final int dateFilter = Prefs.integer(this, "date_filter", 0);
        final long nowMs = System.currentTimeMillis();
        if (folderView && currentDir == null && lq.isEmpty()) {
            java.util.LinkedHashMap<String, Row> m = new java.util.LinkedHashMap<>();
            java.util.Map<String, Integer> cnt = new java.util.HashMap<>();
            java.util.Map<String, Long> sz = new java.util.HashMap<>();
            for (Vid v : all) {
                String d = dirOf(v);
                if (Util.isExcluded(excl, d)) continue;
                if (!inDateWindow(v.added, dateFilter, nowMs)) continue;
                Row r = m.get(d);
                if (r == null) {
                    r = new Row(); r.folder = true; r.dir = d; r.v = v;
                    r.title = d.isEmpty() ? "أخرى" : new File(d).getName();
                    m.put(d, r);
                }
                cnt.put(d, cnt.containsKey(d) ? cnt.get(d) + 1 : 1);
                sz.put(d, (sz.containsKey(d) ? sz.get(d) : 0L) + v.size);
            }
            for (Row r : m.values()) {
                r.meta = cnt.get(r.dir) + " فيديو  •  " + Util.formatSize(sz.get(r.dir)) + (r.dir.isEmpty() ? "" : "\n" + r.dir);
                rows.add(r);
            }
            java.util.Set<String> favs = favSet();
            if (!favs.isEmpty()) {
                int fc = 0;
                for (Vid v : all) if (!Util.isExcluded(excl, dirOf(v)) && inDateWindow(v.added, dateFilter, nowMs) && favs.contains(favKey(v))) fc++;
                Row fr = new Row();
                fr.folder = true; fr.dir = FAVDIR; fr.title = "⭐ المفضلة"; fr.meta = fc + " فيديو";
                rows.add(0, fr);
            }
            titleTv.setText("مشغل فيديو");
            int visibleCount = 0;
            for (Vid v : all) if (!Util.isExcluded(excl, dirOf(v)) && inDateWindow(v.added, dateFilter, nowMs)) visibleCount++;
            count.setText(rows.size() + " مجلد  •  " + visibleCount + " فيديو");
        } else {
            boolean favMode = FAVDIR.equals(currentDir);
            java.util.Set<String> favs2 = favSet();
            java.util.ArrayList<Vid> ordered = new java.util.ArrayList<>(all);
            applySort(ordered);
            for (Vid v : ordered) {
                if (Util.isExcluded(excl, dirOf(v))) continue;
                if (!inDateWindow(v.added, dateFilter, nowMs)) continue;
                if (favMode && !favs2.contains(favKey(v))) continue;
                if (folderView && currentDir != null && !favMode && lq.isEmpty() && !dirOf(v).equals(currentDir)) continue;
                if (folderView && currentDir != null && !favMode && !lq.isEmpty() && !dirOf(v).equals(currentDir)) continue;
                if (!lq.isEmpty() && (v.name == null || !v.name.toLowerCase().contains(lq))) continue;
                Row r = new Row(); r.v = v; r.title = v.name;
                r.meta = Util.formatTime(v.duration) + "  •  " + Util.formatSize(v.size)
                        + (!folderView && v.folder != null && !v.folder.isEmpty() ? "  •  " + v.folder : "");
                rows.add(r);
                shown.add(v);
            }
            if (favMode) titleTv.setText("المفضلة");
            else if (currentDir != null) titleTv.setText(currentDir.isEmpty() ? "أخرى" : new File(currentDir).getName());
            else titleTv.setText("مشغل فيديو");
            count.setText(shown.size() + " فيديو");
        }
        adapter.notifyDataSetChanged();
        if (rows.isEmpty()) empty.setText(all.isEmpty() ? "مفيش فيديوهات لسه. تقدر تفتح ملف بزرار المجلد فوق." : (dateFilter > 0 ? "مفيش فيديوهات في الفترة اللي اخترتها" : "مفيش نتايج"));
        else empty.setText("");
        Diag.crumb(this, "main.refresh.rows=" + rows.size() + ",all=" + all.size());
    }

    /** v1.18: read excluded folders defensively (same pattern as favorites). */
    private java.util.Set<String> exclSet() {
        try {
            return new java.util.HashSet<>(Prefs.sp(this).getStringSet("excluded_dirs", new java.util.HashSet<String>()));
        } catch (Throwable t) {
            return new java.util.HashSet<>();
        }
    }

    /** v1.10: read favorites defensively; a wrong-typed value is removed instead of crashing. */
    private java.util.Set<String> favSet() {
        try {
            return new java.util.HashSet<>(Prefs.sp(this).getStringSet("favs", new java.util.HashSet<String>()));
        } catch (Throwable t) {
            try {
                android.content.SharedPreferences sp2 = Prefs.sp(this);
                Object raw = sp2.getAll().get("favs");
                android.content.SharedPreferences.Editor ed = sp2.edit();
                if (raw != null) ed.putString("favs_legacy_raw", String.valueOf(raw));
                ed.remove("favs").apply();
            } catch (Throwable ignored) {}
            return new java.util.HashSet<>();
        }
    }

    /** v1.10: if the app crashed last time, offer to send or clear the saved report. */
    private void checkCrashReport() {
        try {
            final File f = new File(getFilesDir(), "crash.log");
            if (!f.exists() || f.length() == 0) return;
            Ui.dialog(this)
                    .setTitle("البرنامج قفل لوحده المرة اللي فاتت")
                    .setMessage("حصل خطأ غير متوقع واتسجّل تقرير فني عنه. ابعت التقرير للمطوّر عشان يقدر يصلّح المشكلة، أو امسحه لو الموضوع اتحل.")
                    .setPositiveButton("إرسال التقرير", (d, w) -> shareCrash(f))
                    .setNegativeButton("مسح التقرير", (d, w) -> { try { f.delete(); } catch (Throwable ignored) {} })
                    .setNeutralButton("بعدين", null)
                    .show();
        } catch (Throwable ignored) {}
    }

    private void shareCrash(File f) {
        try {
            // v1.11: share a redacted copy; file paths/URIs in stack traces are masked
            File out = new File(getFilesDir(), "crash_shared.txt");
            java.io.BufferedReader br = new java.io.BufferedReader(new java.io.FileReader(f));
            java.io.PrintWriter pw = new java.io.PrintWriter(new java.io.FileWriter(out, false));
            String line;
            int n = 0;
            while ((line = br.readLine()) != null && n < 200) { pw.println(Diag.redact(line)); n++; }
            br.close();
            pw.close();
            Uri u = androidx.core.content.FileProvider.getUriForFile(this, "com.sam.videoplayer.fileprovider", out);
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("text/plain");
            i.putExtra(Intent.EXTRA_STREAM, u);
            i.putExtra(Intent.EXTRA_SUBJECT, "Video Player crash report");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(i, "إرسال تقرير المشكلة"));
        } catch (Throwable t) {
            Toast.makeText(this, "مقدرتش أفتح المشاركة", Toast.LENGTH_LONG).show();
        }
    }

    private String dirOf(Vid v) {
        if (v.path == null) return "";
        File p = new File(v.path).getParentFile();
        return p == null ? "" : p.getAbsolutePath();
    }

    private void onRow(int pos) {
        Row r = rows.get(pos);
        if (selecting) {
            if (r.folder || r.v == null) return;
            if (selectedIds.contains(r.v.id)) selectedIds.remove(r.v.id); else selectedIds.add(r.v.id);
            if (selectedIds.isEmpty()) selecting = false;
            updateSelBar();
            adapter.notifyDataSetChanged();
            return;
        }
        if (r.folder) { currentDir = r.dir; refresh(); return; }
        play(shown.indexOf(r.v));
    }

    @Override
    public void onBackPressed() {
        if (drawerOpen) { closeDrawer(); return; }
        if (selecting) {
            selecting = false;
            selectedIds.clear();
            updateSelBar();
            adapter.notifyDataSetChanged();
            return;
        }
        if (currentDir != null && homeMode() == 0) { currentDir = null; refresh(); }
        else super.onBackPressed();
    }

    /** v1.15: home view mode - 0 folders, 1 flat list, 2 grid. Migrates from the old folder_view boolean. */
    private int homeMode() {
        return Prefs.integer(this, "home_mode", Prefs.bool(this, "folder_view", true) ? 0 : 1);
    }

    private void cycleHomeMode() {
        int m = (homeMode() + 1) % 3;
        Toast.makeText(this, m == 0 ? "العرض: مجلدات" : m == 1 ? "العرض: كل الفيديوهات" : "العرض: شبكة", Toast.LENGTH_SHORT).show();
        setHomeMode(m);
        refresh();
    }

    /** v1.22: set the home view mode from the drawer or the header button. */
    private void setHomeMode(int m) {
        Prefs.sp(this).edit().putInt("home_mode", m).apply();
        grid = m == 2;
        if (list != null) list.setNumColumns(grid ? 2 : 1);
        selecting = false;
        selectedIds.clear();
        updateSelBar();
    }

    // ================================================================ v1.22 side drawer
    private View drawerDim;
    private LinearLayout drawerPanel;
    private LinearLayout drawerCol;
    private boolean drawerOpen = false;
    private static final String[] DATE_NAMES = {"كل الفيديوهات", "اليوم", "آخر أسبوع", "آخر شهر"};

    /** Which videos the drawer's date filter lets through: 0 all, 1 today, 2 last 7 days, 3 last 30 days. */
    static boolean inDateWindow(long addedSeconds, int filter, long nowMs) {
        if (filter <= 0) return true;
        if (addedSeconds <= 0) return true; // no date from MediaStore: never hide a file over that
        long t = addedSeconds * 1000L;
        long day = 24L * 60L * 60L * 1000L;
        if (filter == 1) {
            java.util.Calendar c = java.util.Calendar.getInstance();
            c.setTimeInMillis(nowMs);
            c.set(java.util.Calendar.HOUR_OF_DAY, 0);
            c.set(java.util.Calendar.MINUTE, 0);
            c.set(java.util.Calendar.SECOND, 0);
            c.set(java.util.Calendar.MILLISECOND, 0);
            return t >= c.getTimeInMillis();
        }
        if (filter == 2) return t >= nowMs - 7 * day;
        return t >= nowMs - 30 * day;
    }

    private void buildDrawer(FrameLayout shell) {
        drawerDim = new View(this);
        drawerDim.setBackgroundColor(Color.parseColor("#99000000"));
        drawerDim.setVisibility(View.GONE);
        drawerDim.setOnClickListener(v -> closeDrawer());
        shell.addView(drawerDim, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        drawerPanel = new LinearLayout(this);
        drawerPanel.setOrientation(LinearLayout.VERTICAL);
        drawerPanel.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(Util.CARD);
        float r = Util.dp(this, 22);
        bg.setCornerRadii(new float[]{r, r, 0, 0, 0, 0, r, r}); // the panel sits on the right: round its left edge
        drawerPanel.setBackground(bg);
        drawerPanel.setPadding(Util.dp(this, 14), Util.dp(this, 24), Util.dp(this, 14), Util.dp(this, 18));
        drawerPanel.setClickable(true);

        TextView head = new TextView(this);
        head.setText("مشغل فيديو");
        head.setTextColor(Color.WHITE);
        head.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        head.setTypeface(Typeface.DEFAULT_BOLD);
        head.setPadding(Util.dp(this, 10), 0, Util.dp(this, 10), Util.dp(this, 10));
        drawerPanel.addView(head);

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        drawerCol = new LinearLayout(this);
        drawerCol.setOrientation(LinearLayout.VERTICAL);
        sv.addView(drawerCol);
        drawerPanel.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        int w = drawerWidth();
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(w, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.RIGHT);
        shell.addView(drawerPanel, plp);
        drawerPanel.setTranslationX(w);
    }

    private int drawerWidth() {
        int max = Util.dp(this, 320);
        return Math.min(max, (int) (getResources().getDisplayMetrics().widthPixels * 0.84f));
    }

    /** Rebuilt on every open so the tick marks follow the current sort and date filter. */
    private void refillDrawer() {
        if (drawerCol == null) return;
        drawerCol.removeAllViews();
        final int sort = Prefs.integer(this, "home_sort", 0);
        final int dateFilter = Prefs.integer(this, "date_filter", 0);

        drawerCol.addView(drawerSection("المكتبة"));
        drawerCol.addView(drawerRow(R.drawable.ic_play, "الفيديوهات", () -> {
            closeDrawer();
            setHomeMode(1);
            currentDir = null;
            refresh();
        }));
        drawerCol.addView(drawerRow(R.drawable.ic_folder, "المجلدات", () -> {
            closeDrawer();
            setHomeMode(0);
            currentDir = null;
            refresh();
        }));
        drawerCol.addView(drawerRow(R.drawable.ic_heart, "المفضلة", () -> {
            closeDrawer();
            setHomeMode(0);
            currentDir = FAVDIR;
            refresh();
        }));

        drawerCol.addView(drawerSection("ترتيب العرض"));
        for (int i = 0; i < SORT_NAMES.length; i++) {
            final int idx = i;
            drawerCol.addView(drawerChoice(SORT_NAMES[i], i == sort, () -> {
                Prefs.sp(this).edit().putInt("home_sort", idx).apply();
                refillDrawer();
                refresh();
            }));
        }

        drawerCol.addView(drawerSection("الفترة"));
        for (int i = 0; i < DATE_NAMES.length; i++) {
            final int idx = i;
            drawerCol.addView(drawerChoice(DATE_NAMES[i], i == dateFilter, () -> {
                Prefs.sp(this).edit().putInt("date_filter", idx).apply();
                refillDrawer();
                refresh();
            }));
        }

        drawerCol.addView(drawerSection("التطبيق"));
        drawerCol.addView(drawerRow(R.drawable.ic_delete, "المجلدات المستبعدة", () -> {
            closeDrawer();
            startActivity(new Intent(this, SettingsActivity.class));
        }));
        drawerCol.addView(drawerRow(R.drawable.ic_settings, "الإعدادات", () -> {
            closeDrawer();
            startActivity(new Intent(this, SettingsActivity.class));
        }));
        drawerCol.addView(drawerRow(R.drawable.ic_info, "تقرير الحالة", () -> {
            closeDrawer();
            startActivity(new Intent(this, DiagActivity.class));
        }));
    }

    private TextView drawerSection(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(Color.parseColor("#8A90A0"));
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        t.setPadding(Util.dp(this, 10), Util.dp(this, 14), Util.dp(this, 10), Util.dp(this, 4));
        return t;
    }

    private LinearLayout drawerRow(int icon, String label, Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Util.dp(this, 10), Util.dp(this, 6), Util.dp(this, 10), Util.dp(this, 6));
        ImageView iv = new ImageView(this);
        iv.setImageResource(icon);
        int p = Util.dp(this, 10);
        iv.setPadding(p, p, p, p);
        iv.setBackground(Util.circle(Color.parseColor("#22FFFFFF")));
        row.addView(iv, new LinearLayout.LayoutParams(Util.dp(this, 44), Util.dp(this, 44)));
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(Color.WHITE);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        tlp.setMarginStart(Util.dp(this, 12));
        row.addView(t, tlp);
        row.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.setMargins(0, Util.dp(this, 2), 0, Util.dp(this, 2));
        row.setLayoutParams(rlp);
        return row;
    }

    private TextView drawerChoice(String label, boolean selected, Runnable action) {
        TextView tv = new TextView(this);
        tv.setText((selected ? "✓  " : "      ") + label);
        tv.setTextColor(selected ? Util.TEAL : Color.parseColor("#D6DAE2"));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        tv.setPadding(Util.dp(this, 14), Util.dp(this, 10), Util.dp(this, 14), Util.dp(this, 10));
        tv.setOnClickListener(v -> action.run());
        return tv;
    }

    void openDrawer() {
        if (drawerPanel == null) return;
        refillDrawer();
        drawerOpen = true;
        drawerDim.setVisibility(View.VISIBLE);
        int w = drawerWidth();
        drawerPanel.setLayoutParams(new FrameLayout.LayoutParams(w, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.RIGHT));
        drawerPanel.setTranslationX(w);
        drawerPanel.animate().translationX(0).setDuration(200).start();
    }

    private void closeDrawer() {
        if (!drawerOpen) return;
        drawerOpen = false;
        drawerDim.setVisibility(View.GONE);
        drawerPanel.setTranslationX(drawerWidth());
    }

    // test hooks (package-private)
    LinearLayout testDrawerCol() { return drawerCol; }
    boolean testDrawerOpen() { return drawerOpen; }

    private void updateSelBar() {
        if (selBar == null) return;
        selBar.setVisibility(selecting ? View.VISIBLE : View.GONE);
        selCount.setText("نقل (" + selectedIds.size() + ")");
        if (selAll != null) {
            boolean allIn = true;
            int visible = 0;
            for (Row r : rows) if (!r.folder && r.v != null) { visible++; if (!selectedIds.contains(r.v.id)) allIn = false; }
            selAll.setText(visible > 0 && allIn ? "إلغاء تحديد الكل" : "تحديد الكل");
        }
    }

    private TextView selBtn(String label, boolean accent) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(Color.WHITE);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Util.dp(this, 12), Util.dp(this, 8), Util.dp(this, 12), Util.dp(this, 8));
        t.setBackground(Util.round(accent ? Util.TEAL : Color.parseColor("#262A33"), Util.dp(this, 12)));
        return t;
    }

    private void addSelBtn(LinearLayout row, TextView t) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(Util.dp(this, 4), Util.dp(this, 3), Util.dp(this, 4), Util.dp(this, 3));
        row.addView(t, lp);
    }

    /** v1.16: the videos currently in the selection. */
    private java.util.ArrayList<Vid> selVids() {
        java.util.ArrayList<Vid> vs = new java.util.ArrayList<>();
        for (Vid v : all) if (selectedIds.contains(v.id)) vs.add(v);
        return vs;
    }

    private void clearSel() {
        selecting = false;
        selectedIds.clear();
        updateSelBar();
        adapter.notifyDataSetChanged();
    }

    /** v1.16: select/deselect everything currently listed. */
    private void toggleSelectAll() {
        java.util.ArrayList<Long> visible = new java.util.ArrayList<>();
        for (Row r : rows) if (!r.folder && r.v != null) visible.add(r.v.id);
        if (visible.isEmpty()) return;
        if (selectedIds.containsAll(visible)) selectedIds.removeAll(visible);
        else selectedIds.addAll(visible);
        if (selectedIds.isEmpty()) selecting = false;
        updateSelBar();
        adapter.notifyDataSetChanged();
    }

    /** v1.16: copy the selection anywhere (originals stay in place). */
    private void startCopySelection() {
        java.util.ArrayList<File> targets = new java.util.ArrayList<>();
        for (Vid v2 : selVids()) if (v2.path != null) targets.add(new File(v2.path));
        clearSel();
        if (targets.isEmpty()) {
            Toast.makeText(this, "مفيش ملفات قابلة للنسخ في التحديد", Toast.LENGTH_SHORT).show();
            return;
        }
        FolderPicker.show(this, "نسخ " + targets.size() + " فيديو إلى:", dir -> doCopy(targets, dir));
    }

    /** v1.16: share the selection through any app (WhatsApp, Telegram, ...). */
    private void shareSelected() {
        java.util.ArrayList<Uri> uris = new java.util.ArrayList<>();
        for (Vid v2 : selVids()) if (v2.uri != null) uris.add(v2.uri);
        if (uris.isEmpty()) {
            Toast.makeText(this, "مفيش فيديوهات في التحديد", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            Intent i = new Intent(Intent.ACTION_SEND_MULTIPLE);
            i.setType("video/*");
            i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(i, "مشاركة الفيديوهات"));
        } catch (Throwable t) {
            Toast.makeText(this, "مقدرتش أفتح المشاركة", Toast.LENGTH_LONG).show();
        }
    }

    /** v1.16: delete the selection. On Android 11+ the system shows one confirmation for the batch. */
    private void deleteSelected() {
        final java.util.ArrayList<Vid> vs = selVids();
        if (vs.isEmpty()) {
            Toast.makeText(this, "مفيش فيديوهات في التحديد", Toast.LENGTH_SHORT).show();
            return;
        }
        final Runnable go = () -> {
            if (Build.VERSION.SDK_INT >= 30) {
                try {
                    java.util.ArrayList<Uri> uris = new java.util.ArrayList<>();
                    for (Vid v2 : vs) if (v2.uri != null) uris.add(v2.uri);
                    android.app.PendingIntent pi = MediaStore.createDeleteRequest(getContentResolver(), uris);
                    startIntentSenderForResult(pi.getIntentSender(), 41, null, 0, 0, 0);
                } catch (Throwable t) {
                    Diag.crumb(this, "main.delete.request.failed");
                    Diag.logCrash(this, t);
                    Toast.makeText(this, "مقدرتش أطلب الحذف من النظام", Toast.LENGTH_LONG).show();
                }
                return;
            }
            pool.execute(() -> {
                int ok = 0, fail = 0;
                for (Vid v2 : vs) {
                    boolean done = false;
                    try { if (v2.path != null) done = new File(v2.path).delete(); } catch (Throwable ignored) {}
                    if (!done) try { done = getContentResolver().delete(v2.uri, null, null) > 0; } catch (Throwable ignored) {}
                    if (done) ok++; else fail++;
                }
                final int fok = ok, ffail = fail;
                ui.post(() -> {
                    Toast.makeText(this, ffail == 0 ? "اتحذف " + fok + " فيديو" : "اتحذف " + fok + " ومقدرتش أحذف " + ffail, Toast.LENGTH_LONG).show();
                    load();
                });
            });
        };
        clearSel();
        if (Prefs.deleteConfirm(this)) {
            Ui.dialog(this)
                    .setTitle("حذف " + vs.size() + " فيديو؟")
                    .setMessage("هيتمسحوا نهائي من التليفون.")
                    .setPositiveButton("احذف", (d, w) -> go.run())
                    .setNegativeButton("إلغاء", null).show();
        } else go.run();
    }

    /** v1.15: collect the selected videos and ask where to move them. */
    private void startMoveSelection() {
        java.util.ArrayList<File> targets = new java.util.ArrayList<>();
        for (Vid v2 : all) if (selectedIds.contains(v2.id) && v2.path != null) targets.add(new File(v2.path));
        selecting = false;
        selectedIds.clear();
        updateSelBar();
        adapter.notifyDataSetChanged();
        if (targets.isEmpty()) {
            Toast.makeText(this, "مفيش ملفات قابلة للنقل في التحديد", Toast.LENGTH_SHORT).show();
            return;
        }
        moveDialog(targets);
    }

    /** v1.16: file-manager-style picker - browse ANY folder on the device from the storage root. */
    private void moveDialog(final java.util.List<File> sources) {
        FolderPicker.show(this, "نقل " + sources.size() + " فيديو إلى:", dir -> doMove(sources, dir));
    }

    private void doMove(final java.util.List<File> sources, final File dest) {
        Toast.makeText(this, "بيتم النقل...", Toast.LENGTH_SHORT).show();
        pool.execute(() -> Move.perform(this, sources, dest, (ok, fail) -> ui.post(() -> {
            if (fail == 0) {
                Toast.makeText(this, "اتنقل " + ok + " فيديو لـ \"" + dest.getName() + "\"", Toast.LENGTH_LONG).show();
            } else {
                Toast.makeText(this, "اتنقل " + ok + " واتخطّى " + fail + " (موجود بنفس الاسم، أو أندرويد منع النقل - فعّل صلاحية «كل الملفات» من إعدادات التطبيق)", Toast.LENGTH_LONG).show();
            }
            load();
        })));
    }

    /** v1.16: copy instead of move; originals stay. */
    private void doCopy(final java.util.List<File> sources, final File dest) {
        Toast.makeText(this, "بيتم النسخ...", Toast.LENGTH_SHORT).show();
        pool.execute(() -> Move.copy(this, sources, dest, (ok, fail) -> ui.post(() -> {
            if (fail == 0) {
                Toast.makeText(this, "اتنسخ " + ok + " فيديو لـ \"" + dest.getName() + "\" - الأصل مكانه", Toast.LENGTH_LONG).show();
            } else {
                Toast.makeText(this, "اتنسخ " + ok + " واتخطّى " + fail + " (موجود بنفس الاسم، أو أندرويد منع النسخ - فعّل صلاحية «كل الملفات» من إعدادات التطبيق)", Toast.LENGTH_LONG).show();
            }
            load();
        })));
    }

    private static final String[] SORT_NAMES = {"الأحدث", "الأقدم", "بالاسم", "بالحجم (الأكبر أولاً)", "بالمدة (الأطول أولاً)"};

    /** v1.16: dark, clean sort chooser matching the app's own theme. */
    private void sortDialog() {
        final int cur = Prefs.integer(this, "home_sort", 0);
        final android.app.Dialog d = new android.app.Dialog(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(Ui.rounded(this, Util.CARD, 24)); // v1.29
        box.setPadding(Util.dp(this, 8), Util.dp(this, 14), Util.dp(this, 8), Util.dp(this, 10));
        TextView t = new TextView(this);
        t.setText("ترتيب العرض");
        t.setTextColor(Color.WHITE);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(Util.dp(this, 14), 0, Util.dp(this, 14), Util.dp(this, 8));
        box.addView(t);
        for (int i = 0; i < SORT_NAMES.length; i++) {
            final int idx = i;
            TextView row = new TextView(this);
            row.setText((i == cur ? "✓ " : "") + SORT_NAMES[i]);
            row.setTextColor(i == cur ? Util.TEAL : Color.WHITE);
            row.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            row.setPadding(Util.dp(this, 16), Util.dp(this, 13), Util.dp(this, 16), Util.dp(this, 13));
            row.setOnClickListener(v -> {
                Prefs.sp(this).edit().putInt("home_sort", idx).apply();
                d.dismiss();
                Toast.makeText(this, "الترتيب: " + SORT_NAMES[idx], Toast.LENGTH_SHORT).show();
                refresh();
            });
            box.addView(row);
        }
        d.setContentView(box);
        d.show();
        android.view.Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(Util.round(Util.CARD, Util.dp(this, 18)));
            w.setLayout(getResources().getDisplayMetrics().widthPixels - Util.dp(this, 48), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    /** v1.16: home sort - 0 newest (MediaStore default), 1 oldest, 2 name, 3 size, 4 duration. */
    private void applySort(java.util.ArrayList<Vid> vs) {
        final int s = Prefs.integer(this, "home_sort", 0);
        if (s == 0) return;
        if (s == 1) { java.util.Collections.reverse(vs); return; }
        java.util.Collections.sort(vs, (x, y) -> {
            if (s == 2) return String.CASE_INSENSITIVE_ORDER.compare(x.name != null ? x.name : "", y.name != null ? y.name : "");
            if (s == 3) return Long.compare(y.size, x.size);
            if (s == 4) return Long.compare(y.duration, x.duration);
            return 0;
        });
    }

    private void play(int pos) {
        String[] uris = new String[shown.size()];
        for (int i = 0; i < uris.length; i++) uris[i] = shown.get(i).uri.toString();
        Intent i = new Intent(this, PlayerActivity.class);
        i.putExtra("uris", uris);
        i.putExtra("index", pos);
        startActivity(i);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req == 41) {
            // v1.16: result of the system batch-delete confirmation
            Toast.makeText(this, res == RESULT_OK ? "اتحذف" : "اتلغى الحذف", Toast.LENGTH_SHORT).show();
            load();
            return;
        }
        if (req == 77 && res == RESULT_OK && data != null && data.getData() != null) {
            Uri u = data.getData();
            try {
                getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception ignored) {}
            Intent i = new Intent(this, PlayerActivity.class);
            i.setData(u);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(i);
        }
    }

    private class Adapter extends BaseAdapter {
        public int getCount() { return rows.size(); }
        public Object getItem(int i) { return rows.get(i); }
        public long getItemId(int i) { return i; }

        public View getView(int pos, View cv, ViewGroup parent) {
            Holder h = null;
            if (cv != null) {
                h = (Holder) cv.getTag();
                if (h == null || h.grid != grid) { cv = null; h = null; } // layout type changed with the view mode
            }
            if (cv == null) {
                if (grid) {
                    // v1.15: grid cell - big thumbnail on top, title + meta below
                    LinearLayout cell = new LinearLayout(MainActivity.this);
                    cell.setOrientation(LinearLayout.VERTICAL);
                    cell.setPadding(Util.dp(MainActivity.this, 6), Util.dp(MainActivity.this, 6), Util.dp(MainActivity.this, 6), Util.dp(MainActivity.this, 6));
                    ImageView th = new ImageView(MainActivity.this);
                    th.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    th.setBackground(Util.round(Color.parseColor("#262A33"), Util.dp(MainActivity.this, 12)));
                    th.setClipToOutline(true);
                    cell.addView(th, new LinearLayout.LayoutParams(-1, Util.dp(MainActivity.this, 110)));
                    TextView name = new TextView(MainActivity.this);
                    name.setTextColor(Color.WHITE);
                    name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                    name.setMaxLines(2);
                    name.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    name.setPadding(Util.dp(MainActivity.this, 4), Util.dp(MainActivity.this, 6), Util.dp(MainActivity.this, 4), 0);
                    cell.addView(name);
                    TextView meta = new TextView(MainActivity.this);
                    meta.setTextColor(Color.parseColor("#8A90A0"));
                    meta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                    meta.setPadding(Util.dp(MainActivity.this, 4), Util.dp(MainActivity.this, 2), Util.dp(MainActivity.this, 4), 0);
                    cell.addView(meta);
                    h = new Holder();
                    h.th = th; h.name = name; h.meta = meta; h.grid = true;
                    cell.setTag(h);
                    cv = cell;
                } else {
                LinearLayout row = new LinearLayout(MainActivity.this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(Util.dp(MainActivity.this, 10), Util.dp(MainActivity.this, 10), Util.dp(MainActivity.this, 14), Util.dp(MainActivity.this, 10));
                row.setBackground(Ui.rounded(MainActivity.this, Util.CARD, 20)); // v1.29
                AbsLP lp = new AbsLP();
                ImageView th = new ImageView(MainActivity.this);
                th.setScaleType(ImageView.ScaleType.CENTER_CROP);
                th.setBackground(Util.round(Color.parseColor("#262A33"), Util.dp(MainActivity.this, 12)));
                th.setClipToOutline(true);
                row.addView(th, new LinearLayout.LayoutParams(Util.dp(MainActivity.this, 104), Util.dp(MainActivity.this, 64)));
                LinearLayout txt = new LinearLayout(MainActivity.this);
                txt.setOrientation(LinearLayout.VERTICAL);
                txt.setPadding(Util.dp(MainActivity.this, 12), 0, 0, 0);
                TextView name = new TextView(MainActivity.this);
                name.setTextColor(Color.WHITE);
                name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
                name.setMaxLines(2);
                name.setEllipsize(android.text.TextUtils.TruncateAt.END);
                TextView meta = new TextView(MainActivity.this);
                meta.setTextColor(Color.parseColor("#8A90A0"));
                meta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                meta.setPadding(0, Util.dp(MainActivity.this, 4), 0, 0);
                txt.addView(name);
                txt.addView(meta);
                row.addView(txt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
                FrameLayout wrap = new FrameLayout(MainActivity.this);
                wrap.setPadding(0, Util.dp(MainActivity.this, 4), 0, Util.dp(MainActivity.this, 4));
                wrap.addView(row);
                h = new Holder();
                h.th = th; h.name = name; h.meta = meta;
                wrap.setTag(h);
                cv = wrap;
                }
                h.root = cv;
            }
            final Row row = rows.get(pos);
            final Vid v = row.v;
            // v1.15: highlight selected videos in selection mode
            boolean sel = selecting && !row.folder && row.v != null && selectedIds.contains(row.v.id);
            h.root.setBackgroundColor(sel ? Color.parseColor("#3D6C63FF") : Color.TRANSPARENT);
            h.name.setText(row.folder ? (FAVDIR.equals(row.dir) ? row.title : "📁  " + row.title) : row.title);
            h.meta.setText(row.meta);
            h.th.setTag(v.id);
            Bitmap bm = cache.get(v.id);
            if (bm != null) h.th.setImageBitmap(bm);
            else {
                h.th.setImageDrawable(null);
                final ImageView target = h.th;
                pool.execute(() -> {
                    Bitmap t = thumb(v);
                    if (t == null) return;
                    cache.put(v.id, t);
                    ui.post(() -> { if (target.getTag() != null && target.getTag().equals(v.id)) target.setImageBitmap(t); });
                });
            }
            return cv;
        }
    }

    private static class AbsLP {}
    private static class Holder { ImageView th; TextView name, meta; View root; boolean grid; }

    private Bitmap thumb(Vid v) {
        try {
            if (Build.VERSION.SDK_INT >= 29)
                return getContentResolver().loadThumbnail(v.uri, new Size(320, 200), null);
            return MediaStore.Video.Thumbnails.getThumbnail(getContentResolver(), v.id, MediaStore.Video.Thumbnails.MINI_KIND, null);
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        pool.shutdownNow();
    }
}
