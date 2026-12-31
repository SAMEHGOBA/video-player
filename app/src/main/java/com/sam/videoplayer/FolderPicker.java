package com.sam.videoplayer;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;

/**
 * v1.16: file-manager-style destination picker for Move. Starts at the storage root and lets
 * Sam walk into ANY folder on the device, create a new one, and tap "اختيار المجلد ده".
 * Dark, clean RTL layout (replaces the v1.15 stock dialog that stacked long paths).
 * Browsing and writing most folders on Android 11+ needs all-files access; when it is missing
 * the picker shows a banner with a direct button to the system toggle instead of failing blind.
 */
public class FolderPicker {

    public interface Pick {
        void pick(File dir);
    }

    /** Visible directories, sorted by name (case-insensitive). Dot-folders only when showHidden. Null-safe. */
    static ArrayList<File> visibleSorted(File[] files, boolean showHidden) {
        ArrayList<File> out = new ArrayList<>();
        if (files == null) return out;
        for (File f : files) {
            if (f == null || !f.isDirectory()) continue;
            if (!showHidden && f.getName().startsWith(".")) continue;
            out.add(f);
        }
        Collections.sort(out, (x, y) -> String.CASE_INSENSITIVE_ORDER.compare(x.getName(), y.getName()));
        return out;
    }

    /**
     * v1.35: every storage volume the phone has, primary first. Before this the picker was rooted at
     * the primary storage only, so a video on a memory card could not even be found by hand.
     */
    public static java.util.List<File> roots(Context c) {
        java.util.List<File> out = new java.util.ArrayList<>();
        File primary = Environment.getExternalStorageDirectory();
        if (primary != null) out.add(primary);
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                android.os.storage.StorageManager sm =
                        (android.os.storage.StorageManager) c.getSystemService(Context.STORAGE_SERVICE);
                if (sm != null) for (android.os.storage.StorageVolume v : sm.getStorageVolumes()) {
                    File d = v.getDirectory();
                    if (d != null && !out.contains(d)) out.add(d);
                }
            } else {
                for (File d : c.getExternalFilesDirs(null)) {
                    if (d == null) continue;
                    File up = d;
                    for (int i = 0; i < 4 && up != null && !"Android".equals(up.getName()); i++) up = up.getParentFile();
                    if (up != null) up = up.getParentFile();
                    if (up != null && !out.contains(up)) out.add(up);
                }
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    public static boolean hasAllFiles() {
        return Build.VERSION.SDK_INT < 30 || Environment.isExternalStorageManager();
    }

    public static void showAllFilesSettings(Activity a) {
        try {
            a.startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + a.getPackageName())));
        } catch (Exception e) {
            try {
                a.startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
            } catch (Exception ignored) {
            }
        }
    }

    public static void show(final Activity a, final String title, final Pick cb) {
        final File root = Environment.getExternalStorageDirectory();
        final java.util.List<File> allRoots = roots(a);
        final java.util.Map<File, String> labels = new java.util.HashMap<>();
        for (int i = 1; i < allRoots.size(); i++)
            labels.put(allRoots.get(i), "كارت الميموري (" + allRoots.get(i).getName() + ")");
        final Dialog d = new Dialog(a);
        final ArrayList<File> rows = new ArrayList<>();
        final File[] current = {root};
        final Runnable[] refresh = new Runnable[1];

        // ---- container ----
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(Util.round(Util.CARD, Util.dp(a, 18)));

        // ---- header: back button + title/path ----
        LinearLayout header = new LinearLayout(a);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        int padH = Util.dp(a, 14);
        header.setPadding(padH, Util.dp(a, 12), padH, Util.dp(a, 10));

        final ImageView up = new ImageView(a);
        up.setImageResource(R.drawable.ic_back);
        up.setColorFilter(Util.TEAL);
        GradientDrawable upBg = Util.circle(Color.parseColor("#262A33"));
        up.setBackground(upBg);
        int upSize = Util.dp(a, 38);
        int upPad = Util.dp(a, 9);
        up.setPadding(upPad, upPad, upPad, upPad);
        LinearLayout.LayoutParams upLp = new LinearLayout.LayoutParams(upSize, upSize);
        header.addView(up, upLp);

        LinearLayout titles = new LinearLayout(a);
        titles.setOrientation(LinearLayout.VERTICAL);
        TextView titleTv = new TextView(a);
        titleTv.setText(title);
        titleTv.setTextColor(Color.WHITE);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        titleTv.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        final TextView pathTv = new TextView(a);
        pathTv.setTextColor(Color.parseColor("#8A90A0"));
        pathTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        pathTv.setSingleLine(true);
        pathTv.setEllipsize(TextUtils.TruncateAt.START);
        titles.addView(titleTv);
        titles.addView(pathTv);
        LinearLayout.LayoutParams titlesLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        int gap = Util.dp(a, 12);
        titlesLp.setMargins(gap, 0, gap, 0);
        header.addView(titles, titlesLp);
        box.addView(header);

        View div1 = divider(a);
        box.addView(div1);

        // ---- v1.17: show-hidden toggle, remembered, off by default ----
        LinearLayout hiddenRow = new LinearLayout(a);
        hiddenRow.setOrientation(LinearLayout.HORIZONTAL);
        hiddenRow.setGravity(Gravity.CENTER_VERTICAL);
        hiddenRow.setPadding(Util.dp(a, 16), Util.dp(a, 2), Util.dp(a, 16), Util.dp(a, 2));
        TextView hiddenTv = new TextView(a);
        hiddenTv.setText("إظهار المجلدات المخفية");
        hiddenTv.setTextColor(Color.parseColor("#8A90A0"));
        hiddenTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        hiddenRow.addView(hiddenTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final android.widget.Switch hiddenSw = new android.widget.Switch(a);
        hiddenSw.setChecked(Prefs.bool(a, "picker_show_hidden", false));
        hiddenRow.addView(hiddenSw);
        hiddenSw.setOnCheckedChangeListener((btn, on) -> {
            Prefs.sp(a).edit().putBoolean("picker_show_hidden", on).apply();
            refresh[0].run();
        });
        hiddenTv.setOnClickListener(v -> hiddenSw.toggle());
        box.addView(hiddenRow);

        // ---- all-files permission banner ----
        final LinearLayout banner = new LinearLayout(a);
        banner.setOrientation(LinearLayout.HORIZONTAL);
        banner.setGravity(Gravity.CENTER_VERTICAL);
        int bPad = Util.dp(a, 12);
        banner.setPadding(bPad, bPad, bPad, bPad);
        GradientDrawable bannerBg = Util.round(Color.parseColor("#332F1A"), Util.dp(a, 12));
        banner.setBackground(bannerBg);
        LinearLayout.LayoutParams bannerLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        int bm = Util.dp(a, 12);
        bannerLp.setMargins(bm, bm, bm, 0);
        banner.setLayoutParams(bannerLp);
        TextView bannerTv = new TextView(a);
        bannerTv.setText("عشان تتصفح وتنقل لأي مجلد، فعّل صلاحية «الوصول لكل الملفات»");
        bannerTv.setTextColor(Color.parseColor("#F5C76B"));
        bannerTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        bannerTv.setLineSpacing(0, 1.15f);
        banner.addView(bannerTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView bannerBtn = new TextView(a);
        bannerBtn.setText("تفعيل");
        bannerBtn.setTextColor(Color.WHITE);
        bannerBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        bannerBtn.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        bannerBtn.setGravity(Gravity.CENTER);
        bannerBtn.setBackground(Util.round(Util.ACCENT, Util.dp(a, 10)));
        int vPad = Util.dp(a, 8);
        bannerBtn.setPadding(bPad, vPad, bPad, vPad);
        LinearLayout.LayoutParams bannerBtnLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bannerBtnLp.setMargins(Util.dp(a, 10), 0, 0, 0);
        banner.addView(bannerBtn, bannerBtnLp);
        bannerBtn.setOnClickListener(v -> showAllFilesSettings(a));
        box.addView(banner);

        // ---- folder list ----
        final ListView lv = new ListView(a);
        lv.setDivider(null);
        lv.setDividerHeight(0);
        lv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout.LayoutParams lvLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        lvLp.setMargins(0, Util.dp(a, 6), 0, 0);
        box.addView(lv, lvLp);

        final TextView empty = new TextView(a);
        empty.setTextColor(Color.parseColor("#8A90A0"));
        empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(bPad, Util.dp(a, 30), bPad, Util.dp(a, 30));
        empty.setVisibility(View.GONE);
        box.addView(empty, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        final BaseAdapter ad = new BaseAdapter() {
            @Override
            public int getCount() {
                return rows.size();
            }

            @Override
            public Object getItem(int i) {
                return rows.get(i);
            }

            @Override
            public long getItemId(int i) {
                return i;
            }

            @Override
            public View getView(int i, View cv, ViewGroup parent) {
                LinearLayout row;
                ImageView ic;
                TextView name;
                if (cv instanceof LinearLayout && cv.getTag() instanceof TextView) {
                    row = (LinearLayout) cv;
                    ic = (ImageView) row.getChildAt(0);
                    name = (TextView) row.getChildAt(1);
                } else {
                    row = new LinearLayout(a);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    int rp = Util.dp(a, 16);
                    int rv = Util.dp(a, 13);
                    row.setPadding(rp, rv, rp, rv);
                    TypedValue tv = new TypedValue();
                    a.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
                    row.setBackgroundResource(tv.resourceId);
                    ic = new ImageView(a);
                    ic.setImageResource(R.drawable.ic_folder);
                    ic.setColorFilter(Util.TEAL);
                    row.addView(ic, new LinearLayout.LayoutParams(Util.dp(a, 24), Util.dp(a, 24)));
                    name = new TextView(a);
                    name.setTextColor(Color.WHITE);
                    name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
                    name.setSingleLine(true);
                    name.setEllipsize(TextUtils.TruncateAt.END);
                    LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                    nLp.setMargins(Util.dp(a, 14), 0, 0, 0);
                    row.addView(name, nLp);
                    row.setTag(name);
                }
                File f = rows.get(i);
                String n = labels.containsKey(f) ? labels.get(f) : f.getName();
                name.setText(n.isEmpty() ? f.getAbsolutePath() : n);
                return row;
            }
        };
        lv.setAdapter(ad);
        lv.setEmptyView(empty);
        lv.setOnItemClickListener((p, v, i, id) -> {
            current[0] = rows.get(i);
            refresh[0].run();
        });

        // ---- footer buttons ----
        View div2 = divider(a);
        box.addView(div2);
        LinearLayout footer = new LinearLayout(a);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setPadding(padH, Util.dp(a, 12), padH, Util.dp(a, 14));

        final TextView newBtn = new TextView(a);
        newBtn.setText("＋ مجلد جديد");
        newBtn.setTextColor(Color.WHITE);
        newBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        newBtn.setGravity(Gravity.CENTER);
        GradientDrawable newBg = Util.round(Color.parseColor("#262A33"), Util.dp(a, 12));
        newBg.setStroke(Util.dp(a, 1), Color.parseColor("#3A3F4B"));
        newBtn.setBackground(newBg);
        LinearLayout.LayoutParams nbLp = new LinearLayout.LayoutParams(0, Util.dp(a, 46), 1f);
        nbLp.setMargins(0, 0, Util.dp(a, 6), 0);
        footer.addView(newBtn, nbLp);

        final TextView pickBtn = new TextView(a);
        pickBtn.setText("اختيار المجلد ده");
        pickBtn.setTextColor(Color.WHITE);
        pickBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        pickBtn.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        pickBtn.setGravity(Gravity.CENTER);
        pickBtn.setBackground(Util.round(Util.ACCENT, Util.dp(a, 12)));
        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(0, Util.dp(a, 46), 1f);
        pbLp.setMargins(Util.dp(a, 6), 0, 0, 0);
        footer.addView(pickBtn, pbLp);
        box.addView(footer);

        // ---- behavior ----
        refresh[0] = new Runnable() {
            @Override
            public void run() {
                rows.clear();
                boolean atPrimary = current[0].getAbsolutePath().equals(root.getAbsolutePath());
                if (atPrimary) {
                    for (int i = 1; i < allRoots.size(); i++) {
                        File r = allRoots.get(i);
                        if (r != null && r.exists()) rows.add(r);
                    }
                }
                rows.addAll(visibleSorted(current[0].listFiles(), Prefs.bool(a, "picker_show_hidden", false)));
                ad.notifyDataSetChanged();
                String disp = current[0].getAbsolutePath();
                String rootPath = root.getAbsolutePath();
                if (disp.startsWith(rootPath)) disp = "التخزين الداخلي" + disp.substring(rootPath.length());
                pathTv.setText(disp.isEmpty() ? "/" : disp);
                boolean atRoot = current[0].getAbsolutePath().equals(rootPath);
                up.setAlpha(atRoot ? 0.3f : 1f);
                up.setEnabled(!atRoot);
                empty.setText(hasAllFiles()
                        ? "مفيش مجلدات جوه المجلد ده"
                        : "مش قادر أشوف المجلدات هنا - فعّل صلاحية «كل الملفات» من فوق");
                banner.setVisibility(hasAllFiles() ? View.GONE : View.VISIBLE);
            }
        };

        up.setOnClickListener(v -> {
            File p = current[0].getParentFile();
            if (p != null && !current[0].getAbsolutePath().equals(root.getAbsolutePath())) {
                current[0] = p;
                refresh[0].run();
            }
        });

        pickBtn.setOnClickListener(v -> {
            if (!hasAllFiles()) {
                Toast.makeText(a, "فعّل صلاحية «كل الملفات» الأول من زرار «تفعيل» فوق", Toast.LENGTH_LONG).show();
                return;
            }
            d.dismiss();
            cb.pick(current[0]);
        });

        newBtn.setOnClickListener(v -> newFolderDialog(a, current[0], dir -> {
            d.dismiss();
            cb.pick(dir);
        }));

        d.setContentView(box);
        d.setOnKeyListener((dlg, keyCode, event) -> {
            if (keyCode == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP) {
                File p = current[0].getParentFile();
                if (p != null && !current[0].getAbsolutePath().equals(root.getAbsolutePath())) {
                    current[0] = p;
                    refresh[0].run();
                } else {
                    d.dismiss();
                }
                return true;
            }
            return false;
        });
        d.show();
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(Util.round(Util.CARD, Util.dp(a, 18)));
            int width = a.getResources().getDisplayMetrics().widthPixels - Util.dp(a, 28);
            int height = (int) (a.getResources().getDisplayMetrics().heightPixels * 0.8f);
            w.setLayout(width, height);
            w.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS);
        }
        refresh[0].run();
    }

    private static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(Color.parseColor("#262A33"));
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Util.dp(c, 1)));
        return v;
    }

    /** Create a folder inside parent; on success the picker finishes with it as the destination. */
    private static void newFolderDialog(final Activity a, final File parent, final Pick cb) {
        final Dialog d = new Dialog(a);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Util.dp(a, 18);
        box.setPadding(pad, pad, pad, pad);
        box.setBackground(Util.round(Util.CARD, Util.dp(a, 18)));

        TextView t = new TextView(a);
        t.setText("مجلد جديد");
        t.setTextColor(Color.WHITE);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        box.addView(t);

        TextView sub = new TextView(a);
        sub.setText("هيتعمل جوه: " + parent.getName());
        sub.setTextColor(Color.parseColor("#8A90A0"));
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.setMargins(0, Util.dp(a, 4), 0, Util.dp(a, 14));
        box.addView(sub, subLp);

        final EditText input = new EditText(a);
        input.setHint("اسم المجلد");
        input.setHintTextColor(Color.parseColor("#6B7280"));
        input.setTextColor(Color.WHITE);
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        input.setSingleLine(true);
        input.setBackground(Util.round(Color.parseColor("#262A33"), Util.dp(a, 10)));
        int iPad = Util.dp(a, 14);
        input.setPadding(iPad, iPad, iPad, iPad);
        box.addView(input, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout btns = new LinearLayout(a);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams btnsLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        btnsLp.setMargins(0, Util.dp(a, 16), 0, 0);
        btns.setLayoutParams(btnsLp);

        TextView cancel = new TextView(a);
        cancel.setText("إلغاء");
        cancel.setTextColor(Color.parseColor("#8A90A0"));
        cancel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        cancel.setGravity(Gravity.CENTER);
        cancel.setBackground(Util.round(Color.parseColor("#262A33"), Util.dp(a, 12)));
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, Util.dp(a, 46), 1f);
        cLp.setMargins(0, 0, Util.dp(a, 6), 0);
        btns.addView(cancel, cLp);

        TextView create = new TextView(a);
        create.setText("إنشاء ونقل هنا");
        create.setTextColor(Color.WHITE);
        create.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        create.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        create.setGravity(Gravity.CENTER);
        create.setBackground(Util.round(Util.ACCENT, Util.dp(a, 12)));
        LinearLayout.LayoutParams crLp = new LinearLayout.LayoutParams(0, Util.dp(a, 46), 1f);
        crLp.setMargins(Util.dp(a, 6), 0, 0, 0);
        btns.addView(create, crLp);
        box.addView(btns);

        cancel.setOnClickListener(v -> d.dismiss());
        create.setOnClickListener(v -> {
            String name = input.getText().toString().trim().replace("/", "").replace("\\", "");
            if (name.isEmpty()) {
                Toast.makeText(a, "اكتب اسم المجلد الأول", Toast.LENGTH_SHORT).show();
                return;
            }
            if (!hasAllFiles()) {
                Toast.makeText(a, "فعّل صلاحية «كل الملفات» الأول", Toast.LENGTH_LONG).show();
                return;
            }
            File dir = new File(parent, name);
            if (!dir.exists() && !dir.mkdirs()) {
                Toast.makeText(a, "مقدرتش أعمل المجلد هنا - أندرويد منع الإنشاء، جرّب مكان تاني", Toast.LENGTH_LONG).show();
                return;
            }
            d.dismiss();
            cb.pick(dir);
        });

        d.setContentView(box);
        d.show();
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(Util.round(Util.CARD, Util.dp(a, 18)));
            int width = a.getResources().getDisplayMetrics().widthPixels - Util.dp(a, 40);
            w.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        }
        input.requestFocus();
    }
}
