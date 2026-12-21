package com.sam.videoplayer;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;

/**
 * v1.11: directly launchable diagnostics route (own launcher icon "VP Diagnostics").
 * Works even when the main library is empty/black and Settings cannot open.
 * v1.13: fully guarded so it survives whatever breaks the main UI, and shows the
 * last recorded crash on screen (redacted) so a photo of it helps even if sharing fails.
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
        root.setLayoutDirection(android.view.View.LAYOUT_DIRECTION_RTL);

        TextView t = new TextView(this);
        t.setText("تقرير حالة المشغل");
        t.setTextColor(Color.WHITE);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.CENTER);
        root.addView(t);

        TextView d = new TextView(this);
        d.setText("دوس الزرار تحت وابعت الملف اللي هيظهر للمطوّر.\n\nالتقرير فيه معلومات فنية بس: نسخة البرنامج والنظام، حالة إذن الوصول للفيديوهات، عدد الفيديوهات اللي النظام شايفها، وأنواع الإعدادات. مفيهوش أسماء ملفات أو مسارات أو أي بيانات شخصية.");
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

        // v1.13: on-screen preview of the last recorded crash (redacted, no paths/URIs)
        try {
            File f = new File(getFilesDir(), "crash.log");
            if (f.exists() && f.length() > 0) {
                StringBuilder sb = new StringBuilder();
                // v1.31: the last failed files, extension/engine/codec/error only
                try {
                    java.io.File ff = new java.io.File(getFilesDir(), "failures.log");
                    if (ff.exists()) {
                        sb.append("--- failed files ---\n");
                        java.io.BufferedReader fr = new java.io.BufferedReader(new java.io.FileReader(ff));
                        String fl;
                        int fn = 0;
                        while ((fl = fr.readLine()) != null) {
                            if (fn++ >= 6) break;
                            sb.append(fl).append('\n');
                        }
                        fr.close();
                    }
                } catch (Throwable ignored) {
                }
                // v1.31: how the last playback sessions ended
                try {
                    java.io.File sf = new java.io.File(getFilesDir(), "sessions.log");
                    if (sf.exists()) {
                        sb.append("--- sessions ---\n");
                        java.io.BufferedReader sr = new java.io.BufferedReader(new java.io.FileReader(sf));
                        String sl;
                        int sn = 0;
                        while ((sl = sr.readLine()) != null) {
                            if (sn++ >= 6) break;
                            sb.append(sl).append('\n');
                        }
                        sr.close();
                    }
                } catch (Throwable ignored) {
                }
                java.io.BufferedReader br = new java.io.BufferedReader(new java.io.FileReader(f));
                String line;
                int n = 0;
                while ((line = br.readLine()) != null && n < 12) { sb.append(Diag.redact(line)).append('\n'); n++; }
                br.close();

                TextView ct = new TextView(this);
                ct.setText("آخر خطأ متسجّل (ممكن تصوّره للمطوّر):");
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
                cv.setLayoutDirection(android.view.View.LAYOUT_DIRECTION_LTR);
                cv.setPadding(Util.dp(this, 10), Util.dp(this, 10), Util.dp(this, 10), Util.dp(this, 10));
                cv.setBackground(Util.round(Color.parseColor("#22FFFFFF"), Util.dp(this, 10)));
                ScrollView sv = new ScrollView(this);
                sv.addView(cv);
                root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
            }
        } catch (Throwable ignored) {}

        setContentView(root);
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
