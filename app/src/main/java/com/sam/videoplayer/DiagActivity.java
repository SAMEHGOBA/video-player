package com.sam.videoplayer;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.List;

/**
 * v1.11: directly launchable diagnostics route (own launcher icon "VP Diagnostics").
 * Works even when the main library is empty/black and Settings cannot open.
 * v1.13: fully guarded so it survives whatever breaks the main UI, and shows the
 * last recorded crash on screen (redacted) so a photo of it helps even if sharing fails.
 * v1.33: the preview shows the failed-file and session lines even when nothing crashed,
 * and a «امسح السجل» button wipes every log after a confirmation.
 */
public class DiagActivity extends Activity {
    private boolean shared = false;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        try {
            buildUi();
        } catch (Throwable t) {
            Diag.logCrash(this, t);
            // last-resort minimal screen: one tappable line that still shares the report
            try {
                TextView tv = new TextView(this);
                tv.setText("تقرير الحالة جاهز. دوس هنا لإرساله.");
                tv.setTextColor(Color.WHITE);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
                tv.setGravity(Gravity.CENTER);
                tv.setPadding(40, 80, 40, 80);
                tv.setBackgroundColor(Color.BLACK);
                tv.setOnClickListener(v -> Diag.share(this));
                setContentView(tv);
            } catch (Throwable ignored) {}
        }
    }

    private void buildUi() {
        Diag.crumb(this, "diag.open");
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setBackgroundColor(Util.BG);
        root.setPadding(Util.dp(this, 28), Util.dp(this, 40), Util.dp(this, 28), Util.dp(this, 40));
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        TextView t = new TextView(this);
        t.setText("تقرير حالة المشغل");
        t.setTextColor(Color.WHITE);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.CENTER);
        root.addView(t);

        TextView d = new TextView(this);
        d.setText("دوس الزرار تحت وابعت الملف اللي هيظهر للمطوّر.\n\n"
                + "التقرير فيه معلومات فنية بس: نسخة البرنامج والنظام، حالة إذن الوصول للفيديوهات، "
                + "عدد الفيديوهات اللي النظام شايفها، أنواع الإعدادات، وآخر فيديوهات وقفت وسبب الوقوف. "
                + "مفيهوش أسماء ملفات ولا مسارات ولا أي بيانات شخصية.");
        d.setTextColor(Color.parseColor("#B9BEC9"));
        d.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        d.setGravity(Gravity.CENTER);
        d.setPadding(0, Util.dp(this, 18), 0, Util.dp(this, 28));
        root.addView(d);

        TextView btn = new TextView(this);
        btn.setText("📤 ابعت التقرير");
        btn.setTextColor(Color.WHITE);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(Util.dp(this, 24), Util.dp(this, 16), Util.dp(this, 24), Util.dp(this, 16));
        btn.setBackground(Util.round(Util.TEAL, Util.dp(this, 16)));
        btn.setOnClickListener(v -> { shared = true; Diag.share(this); });
        root.addView(btn);

        // v1.33: wipe every diagnostic log, after one confirmation so a crash report is not lost by a stray tap
        TextView clr = new TextView(this);
        clr.setText("🧹 امسح السجل");
        clr.setTextColor(Color.parseColor("#E6E9EF"));
        clr.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        clr.setGravity(Gravity.CENTER);
        clr.setPadding(Util.dp(this, 20), Util.dp(this, 12), Util.dp(this, 20), Util.dp(this, 12));
        clr.setBackground(Util.round(Color.parseColor("#22FFFFFF"), Util.dp(this, 14)));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-2, -2);
        clp.topMargin = Util.dp(this, 12);
        clr.setOnClickListener(v -> confirmClear());
        root.addView(clr, clp);

        // v1.13/v1.31/v1.33: on-screen preview of the recorded logs (redacted, no paths/URIs)
        try {
            StringBuilder sb = new StringBuilder();
            appendSection(sb, "failures.log", "--- failed files ---", 6);
            appendSection(sb, "sessions.log", "--- sessions ---", 6);
            appendSection(sb, "crash.log", "--- last crash ---", 12);
            appendSection(sb, "crumbs.log", "--- breadcrumbs ---", 12);
            if (sb.length() > 0) {
                TextView ct = new TextView(this);
                ct.setText("آخر السجلات (ممكن تصوّرها للمطوّر):");
                ct.setTextColor(Color.parseColor("#B9BEC9"));
                ct.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                ct.setGravity(Gravity.CENTER);
                ct.setPadding(0, Util.dp(this, 24), 0, Util.dp(this, 8));
                root.addView(ct);

                TextView cv = new TextView(this);
                cv.setText(sb.toString());
                cv.setTextColor(Color.parseColor("#8A90A0"));
                cv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
                cv.setTypeface(android.graphics.Typeface.MONOSPACE);
                cv.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
                cv.setPadding(Util.dp(this, 10), Util.dp(this, 10), Util.dp(this, 10), Util.dp(this, 10));
                cv.setBackground(Util.round(Color.parseColor("#22FFFFFF"), Util.dp(this, 10)));
                ScrollView sv = new ScrollView(this);
                sv.addView(cv);
                root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
            }
        } catch (Throwable ignored) {}

        setContentView(root);
    }

    /** v1.33: appends the newest {@code max} redacted lines of one log file, if it has any. */
    private void appendSection(StringBuilder sb, String name, String title, int max) {
        List<String> lines = Diag.tail(new File(getFilesDir(), name), max);
        if (lines.isEmpty()) return;
        sb.append(title).append('\n');
        for (String l : lines) sb.append(l).append('\n');
    }

    private void confirmClear() {
        try {
            new AlertDialog.Builder(this)
                    .setTitle("امسح السجل؟")
                    .setMessage("هيمسح تقرير آخر كراش وكل السجلات اللي على الشاشة دي. إعداداتك وفيديوهاتك مش هتتأثر.")
                    .setPositiveButton("امسح", (dg, w) -> {
                        Diag.clearLogs(this);
                        Toast.makeText(this, "اتمسح السجل", Toast.LENGTH_SHORT).show();
                        try {
                            buildUi();
                        } catch (Throwable t) {
                            Diag.logCrash(this, t);
                        }
                    })
                    .setNegativeButton("إلغاء", null)
                    .show();
        } catch (Throwable t) {
            Diag.clearLogs(this);
            Toast.makeText(this, "اتمسح السجل", Toast.LENGTH_SHORT).show();
            try { buildUi(); } catch (Throwable ignored) {}
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!shared) {
            shared = true;
            try { Diag.share(this); } catch (Throwable ignored) {}
        }
    }
}
