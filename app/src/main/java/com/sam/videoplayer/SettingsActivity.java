package com.sam.videoplayer;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

public class SettingsActivity extends Activity {
    private SharedPreferences sp;
    private LinearLayout col;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        try {
            buildUi();
        } catch (Throwable t) {
            // v1.11: never crash on the settings screen; show a fallback with a diagnostics share
            try {
                LinearLayout root = new LinearLayout(this);
                root.setOrientation(LinearLayout.VERTICAL);
                root.setGravity(Gravity.CENTER);
                root.setBackgroundColor(Util.BG);
                TextView e = new TextView(this);
                e.setText("شاشة الإعدادات فيها مشكلة في العرض. ابعت تقرير حالة للمطوّر عشان تتصلّح.");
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
    }

    private void buildUi() {
        Diag.crumb(this, "settings.buildUi.start");
        sp = Prefs.sp(this);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Util.BG);
        sv.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Util.dp(this, 16), Util.dp(this, 26), Util.dp(this, 16), Util.dp(this, 30));
        sv.addView(col);
        setContentView(sv);

        TextView t = new TextView(this);
        t.setText("الإعدادات");
        t.setTextColor(Color.WHITE);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, Ui.HEADLINE_MEDIUM); // v1.29
        t.setTypeface(Ui.bold(this));
        t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        t.setPadding(Util.dp(this, 6), 0, 0, Util.dp(this, 14));
        col.addView(t);

        section("التشغيل");
        toggle("استكمال الفيديوهات", "يفتح كل فيديو من آخر مكان وقفت عنده", "resume", true);
        toggle("فك ترميز الفيديو البرمجي (تجريبي)", "يفك الفيديو بالبروسيسور لما الموبايل ميعرفش الكودك. ممكن يبطّأ أو يهنج على ملفات كبيرة. سايبه مقفول.", "ffmpeg_video", false);
        toggle("محرك VLC للصيغ الصعبة", "لو المحرك الداخلي مقدرش يفتح الملف (WMV, RMVB, MXF...) يفتحه تلقائي بمحرك VLC", "use_vlc", true);
        // v1.31: force CPU decoding so codecs with no hardware support still open
        toggle("فك الترميز بالبرمجيات دايمًا", "بيفتح أي كوديك مهما كان غريب، لأن التفكيك بيبقى على المعالج مش على هاردوير الموبايل. أبطأ، وملفات 4K في كوديك غريب ممكن تتقطّع. لو مقفول، التطبيق بيجرب الهاردوير الأول وبعدين البرمجيات لو فشل.", "vlc_sw_decode", false);
        toggle("شغّل كل الفيديوهات بمحرك VLC", "يفتح كل حاجة بمحرك VLC بدل المحرك الداخلي", "vlc_all", false);
        toggle("أقصى دعم للصيغ والكودكات", "يفضّل فك الترميز البرمجي (FFmpeg) على فك الترميز اللي في الموبايل. لو مقفول، FFmpeg يشتغل بس لما الموبايل مقدرش يفك الكودك. يتطبق من الفيديو الجاي.", "max_formats", true);
        section("القايمة الرئيسية");
        toggle("عرض الفيديوهات في مجلدات", "مقفول = كل الفيديوهات في قايمة واحدة", "folder_view", true);
        section("المجلدات المستبعدة");
        exclCard = card();
        paintExcl();
        section("التنقل");
        // v1.13: prev/next are now always visible during playback (Sam's explicit request);
        // the toggle is removed instead of leaving a control that does nothing
        section("الحذف");
        toggle("اسألني قبل الحذف", "مقفول = يحذف بدوسة واحدة من قائمة ⋮. على أندرويد 11 وأحدث ممكن النظام نفسه يسألك مرة لو إذن «الوصول لكل الملفات» مش متفعل.", "delete_confirm", false);
        section("زرار التشغيل");
        choice("حجم زرار التشغيل", "play_size", 1, "صغير", "متوسط", "كبير");
        section("السطوع");
        toggle("افتكر آخر سطوع ظبطته", "يطبّقه على كل الفيديوهات الجاية لحد ما تغيّره", "remember_brightness", true);
        TextView reset = new TextView(this);
        reset.setText("نسيان السطوع المحفوظ");
        reset.setTextColor(Util.TEAL);
        reset.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        reset.setPadding(Util.dp(this, 20), Util.dp(this, 6), Util.dp(this, 20), Util.dp(this, 14));
        reset.setOnClickListener(v -> { sp.edit().remove("brightness").apply(); Toast.makeText(this, "اتمسح السطوع المحفوظ", Toast.LENGTH_SHORT).show(); });
        col.addView(reset);
        section("الترجمة العربية");
        LinearLayout kc = card();
        kc.addView(label("مفتاح Groq للترجمة", 16, Color.WHITE));
        TextView ks = label("اعمل حساب مجاني من console.groq.com/keys وانسخ المفتاح هنا. المفتاح بيتخزن على التليفون بس ومش بيتبعت لأي حتة غير Groq.", 12, Color.parseColor("#8A90A0"));
        ks.setPadding(0, Util.dp(this, 3), 0, Util.dp(this, 8));
        kc.addView(ks);
        final android.widget.EditText ke = new android.widget.EditText(this);
        ke.setText(Prefs.str(this, "groq_key", ""));
        ke.setHint("gsk_...");
        ke.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        ke.setTextColor(Color.WHITE);
        ke.setHintTextColor(Color.parseColor("#8A90A0"));
        ke.setSingleLine(true);
        ke.setTypeface(android.graphics.Typeface.MONOSPACE);
        kc.addView(ke);
        LinearLayout kr = new LinearLayout(this);
        kr.setGravity(Gravity.END);
        TextView save = label("حفظ المفتاح", 14, Util.TEAL);
        save.setPadding(Util.dp(this, 12), Util.dp(this, 10), Util.dp(this, 4), Util.dp(this, 4));
        save.setOnClickListener(v -> {
            sp.edit().putString("groq_key", ke.getText().toString().trim()).apply();
            Toast.makeText(this, "المفتاح اتحفظ", Toast.LENGTH_SHORT).show();
        });
        kr.addView(save);
        TextView clear = label("مسح", 14, Color.parseColor("#8A90A0"));
        clear.setPadding(Util.dp(this, 12), Util.dp(this, 10), Util.dp(this, 12), Util.dp(this, 4));
        clear.setOnClickListener(v -> {
            sp.edit().remove("groq_key").apply();
            ke.setText("");
            Toast.makeText(this, "المفتاح اتمسح", Toast.LENGTH_SHORT).show();
        });
        kr.addView(clear);
        kc.addView(kr);
        section("تراخيص المكتبات");
        LinearLayout lc = card();
        lc.addView(label("المكتبات المستخدمة", 16, Color.WHITE));
        TextView lt = label("libVLC (محرك VLC) — LGPL 2.1، نسخة غير معدّلة، المصدر من videolan.org.\n"
                + "AndroidX Media3 — Apache 2.0.\n"
                + "FFmpeg decoder (Jellyfin build) — LGPL 2.1.\n"
                + "Material Components — Apache 2.0.\n\n"
                + "المكتبات دي بتشتغل زي ما هي من غير تعديل، ونص تراخيصها الكامل مع مشروع كل مكتبة على مواقعهم.", 12, Color.parseColor("#8A90A0"));
        lt.setPadding(0, Util.dp(this, 6), 0, 0);
        lc.addView(lt);
        TextView lk = label("videolan.org", 13, Util.TEAL);
        lk.setPadding(0, Util.dp(this, 8), 0, 0);
        lk.setOnClickListener(v -> {
            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.videolan.org/"))); }
            catch (Exception ignored) { }
        });
        lc.addView(lk);
        section("نسخة احتياطية من الإعدادات");
        backupBtn("حفظ الإعدادات في ملف", 91);
        backupBtn("استرجاع الإعدادات من ملف", 92);
        TextView note = new TextView(this);
        note.setText("التغييرات بتتطبق من الفيديو الجاي.");
        note.setTextColor(Color.parseColor("#8A90A0"));
        note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        note.setPadding(Util.dp(this, 6), Util.dp(this, 10), 0, 0);
        col.addView(note);
        Diag.crumb(this, "settings.buildUi.end");
    }

    // v1.18: excluded folders - picked with the same folder browser as Move, removable here.
    private LinearLayout exclCard;

    private java.util.Set<String> exclSet() {
        try {
            return new java.util.HashSet<>(sp.getStringSet("excluded_dirs", new java.util.HashSet<String>()));
        } catch (Throwable t) {
            return new java.util.HashSet<>();
        }
    }

    private void paintExcl() {
        if (exclCard == null) return;
        exclCard.removeAllViews();
        exclCard.addView(label("المجلدات المستبعدة", 16, Color.WHITE));
        TextView sub = label("الفيديوهات اللي في المجلدات دي (وفي أي مجلد جوّاها) مش هتظهر في التطبيق. الملفات نفسها بتفضل على التليفون.", 12, Color.parseColor("#8A90A0"));
        sub.setPadding(0, Util.dp(this, 3), 0, Util.dp(this, 8));
        exclCard.addView(sub);
        final java.util.Set<String> ex = exclSet();
        if (ex.isEmpty()) {
            TextView none = label("مفيش مجلدات مستبعدة", 13, Color.parseColor("#8A90A0"));
            none.setPadding(0, Util.dp(this, 4), 0, Util.dp(this, 8));
            exclCard.addView(none);
        } else {
            java.util.ArrayList<String> sorted = new java.util.ArrayList<>(ex);
            java.util.Collections.sort(sorted, String.CASE_INSENSITIVE_ORDER);
            for (final String path : sorted) {
                LinearLayout row = new LinearLayout(this);
                row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                row.setPadding(0, Util.dp(this, 6), 0, Util.dp(this, 6));
                LinearLayout txt = new LinearLayout(this);
                txt.setOrientation(LinearLayout.VERTICAL);
                String nm = new java.io.File(path).getName();
                txt.addView(label(nm.isEmpty() ? path : nm, 14, Color.WHITE));
                txt.addView(label(path, 11, Color.parseColor("#8A90A0")));
                row.addView(txt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
                TextView rm = label("إزالة", 13, Util.TEAL);
                rm.setPadding(Util.dp(this, 12), Util.dp(this, 6), Util.dp(this, 4), Util.dp(this, 6));
                rm.setOnClickListener(v -> {
                    java.util.Set<String> cur = exclSet();
                    cur.remove(path);
                    sp.edit().putStringSet("excluded_dirs", cur).apply();
                    Toast.makeText(this, "اتشال من الاستبعاد - فيديوهاته هتظهر تاني", Toast.LENGTH_SHORT).show();
                    paintExcl();
                });
                row.addView(rm);
                exclCard.addView(row);
            }
        }
        TextView add = label("＋ إضافة مجلد", 15, Color.WHITE);
        add.setGravity(android.view.Gravity.CENTER);
        add.setPadding(Util.dp(this, 14), Util.dp(this, 12), Util.dp(this, 14), Util.dp(this, 12));
        add.setBackground(Ui.pill(this, Util.ACCENT)); // v1.29
        LinearLayout.LayoutParams addLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        addLp.topMargin = Util.dp(this, 8);
        exclCard.addView(add, addLp);
        add.setOnClickListener(v -> FolderPicker.show(this, "استبعاد المجلد:", dir -> {
            java.util.Set<String> cur = exclSet();
            String path = dir.getAbsolutePath();
            if (cur.add(path)) {
                sp.edit().putStringSet("excluded_dirs", cur).apply();
                Toast.makeText(this, "اتستبعد «" + dir.getName() + "» - فيديوهاته مش هتظهر", Toast.LENGTH_LONG).show();
            } else {
                Toast.makeText(this, "المجلد ده مستبعد أصلاً", Toast.LENGTH_SHORT).show();
            }
            paintExcl();
        }));
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(Ui.rounded(this, Util.CARD, 24)); // v1.29
        c.setPadding(Util.dp(this, 16), Util.dp(this, 14), Util.dp(this, 16), Util.dp(this, 14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Util.dp(this, 10);
        col.addView(c, lp);
        return c;
    }

    private void section(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(Util.TEAL);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        t.setPadding(Util.dp(this, 6), Util.dp(this, 12), 0, Util.dp(this, 8));
        col.addView(t);
    }

    private TextView label(String s, int sp_, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp_);
        return t;
    }

    private void toggle(String title, String sub, String key, boolean def) {
        final LinearLayout c = card();
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout txt = new LinearLayout(this);
        txt.setOrientation(LinearLayout.VERTICAL);
        txt.addView(label(title, 16, Color.WHITE));
        TextView s = label(sub, 12, Color.parseColor("#8A90A0"));
        s.setPadding(0, Util.dp(this, 3), 0, 0);
        txt.addView(s);
        row.addView(txt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Switch sw = new Switch(this);
        sw.setChecked(Prefs.bool(this, key, def));
        sw.setThumbTintList(android.content.res.ColorStateList.valueOf(Color.WHITE));
        sw.setTrackTintList(new android.content.res.ColorStateList(new int[][]{{android.R.attr.state_checked}, {}}, new int[]{Color.parseColor("#22C55E"), Color.BLACK}));
        c.setBackground(Util.round(sw.isChecked() ? Color.parseColor("#14532D") : Color.BLACK, Util.dp(this, 16)));
        sw.setOnCheckedChangeListener((CompoundButton b, boolean on) -> {
            sp.edit().putBoolean(key, on).apply();
            c.setBackground(Util.round(on ? Color.parseColor("#14532D") : Color.BLACK, Util.dp(this, 16)));
        });
        row.addView(sw);
        c.addView(row);
    }

    private void choice(String title, String key, int def, String... opts) {
        LinearLayout c = card();
        c.addView(label(title, 16, Color.WHITE));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, Util.dp(this, 8), 0, 0);
        final TextView[] chips = new TextView[opts.length];
        for (int i = 0; i < opts.length; i++) {
            final int idx = i;
            TextView chip = label(opts[i], 14, Color.WHITE);
            chip.setPadding(Util.dp(this, 14), Util.dp(this, 10), Util.dp(this, 14), Util.dp(this, 10));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Util.dp(this, 6);
            chips[i] = chip;
            chip.setOnClickListener(v -> { sp.edit().putInt(key, idx).apply(); paint(chips, idx); });
            row.addView(chip, lp);
        }
        paint(chips, Prefs.integer(this, key, def));
        c.addView(row);
    }

    private void paint(TextView[] chips, int sel) {
        for (int i = 0; i < chips.length; i++)
            chips[i].setBackground(Util.round(i == sel ? Color.parseColor("#16A34A") : Color.BLACK, Util.dp(this, 12)));
    }

    private void backupBtn(String label, final int req) {
        TextView t = label(label, 15, Color.WHITE);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Util.dp(this, 14), Util.dp(this, 14), Util.dp(this, 14), Util.dp(this, 14));
        t.setBackground(Util.round(Color.parseColor("#16A34A"), Util.dp(this, 14)));
        t.setOnClickListener(v -> {
            if (req == 91) {
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("application/json");
                i.putExtra(Intent.EXTRA_TITLE, "video-player-settings.json");
                startActivityForResult(i, 91);
            } else {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                startActivityForResult(i, 92);
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Util.dp(this, 10);
        col.addView(t, lp);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        Uri u = data.getData();
        try {
            if (req == 91) {
                // v1.32: an explicit allow-list, so credentials in the same store never leave the app
                org.json.JSONObject o = SettingsBackup.export(this);
                try (java.io.OutputStream os = getContentResolver().openOutputStream(u)) {
                    os.write(o.toString(2).getBytes("UTF-8"));
                }
                Toast.makeText(this, "اتحفظت الإعدادات في الملف", Toast.LENGTH_LONG).show();
            } else if (req == 92) {
                java.io.InputStream is = getContentResolver().openInputStream(u);
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[4096]; int n;
                while ((n = is.read(buf)) > 0 && bo.size() < 1000000) bo.write(buf, 0, n);
                is.close();
                org.json.JSONObject o = new org.json.JSONObject(bo.toString("UTF-8"));
                // v1.11: verify this is really a Video Player backup, not another app's settings file
                boolean okFile = false;
                try { okFile = o.has("_app") && "videoplayer-settings".equals(o.getJSONObject("_app").optString("v")); } catch (Exception ignored) {}
                if (!okFile) { Toast.makeText(this, "الملف ده مش ملف إعدادات المشغل", Toast.LENGTH_LONG).show(); return; }
                // v1.32: only allow-listed settings are applied; a credential in the file is refused
                SettingsBackup.Imported r = SettingsBackup.importFrom(this, o);
                int cnt = r.applied;
                if (r.refused > 0) {
                    Toast.makeText(this, "اتسترجعت " + cnt + " إعداد، واترفض " + r.refused + " مفتاح مش من الإعدادات", Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(this, "اتسترجعت " + cnt + " إعداد", Toast.LENGTH_LONG).show();
                }
                recreate();
                return;
            }
        } catch (Exception e) {
            Toast.makeText(this, "فشلت العملية: الملف مش سليم أو مفيش صلاحية", Toast.LENGTH_LONG).show();
        }
    }
}
