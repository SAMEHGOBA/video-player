package com.sam.videoplayer;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * v1.41: the lock screen. A PIN pad that is always there, and a fingerprint button when the phone
 * has one enrolled. The fingerprint never replaces the PIN — if it is missing, refused or fails,
 * the pad is still the way in.
 */
public class LockActivity extends Activity {

    private LinearLayout col;
    private TextView msg;
    private EditText pin;
    private final Handler ui = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        try {
            build();
            askFingerprint();
        } catch (Throwable t) {
            Diag.logCrash(this, t);
            // never leave him outside his own app: if the lock screen cannot be built, open it
            AppLock.unlockForSession();
            go();
        }
    }

    private void build() {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Util.BG);
        sv.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(Util.dp(this, 22), Util.dp(this, 60), Util.dp(this, 22), Util.dp(this, 30));
        sv.addView(col);
        setContentView(sv);

        TextView lock = new TextView(this);
        lock.setText("🔒");
        lock.setTextSize(TypedValue.COMPLEX_UNIT_SP, 40);
        lock.setGravity(Gravity.CENTER);
        col.addView(lock);

        TextView t = new TextView(this);
        t.setText("البرنامج مقفول");
        t.setTextColor(Color.WHITE);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, Util.dp(this, 10), 0, Util.dp(this, 6));
        col.addView(t);

        msg = new TextView(this);
        msg.setText("اكتب الرقم السري");
        msg.setTextColor(Color.parseColor("#B9BEC9"));
        msg.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        msg.setGravity(Gravity.CENTER);
        msg.setPadding(0, 0, 0, Util.dp(this, 16));
        col.addView(msg);

        pin = new EditText(this);
        pin.setHint("الرقم السري");
        pin.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        pin.setSingleLine(true);
        pin.setTextColor(Color.WHITE);
        pin.setHintTextColor(Color.parseColor("#8A90A0"));
        pin.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        pin.setGravity(Gravity.CENTER);
        pin.setBackground(Util.round(Util.CARD, Util.dp(this, 14)));
        pin.setPadding(Util.dp(this, 12), Util.dp(this, 14), Util.dp(this, 12), Util.dp(this, 14));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.bottomMargin = Util.dp(this, 12);
        col.addView(pin, plp);

        TextView open = new TextView(this);
        open.setText("افتح");
        open.setTextColor(Color.WHITE);
        open.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        open.setGravity(Gravity.CENTER);
        open.setPadding(Util.dp(this, 14), Util.dp(this, 15), Util.dp(this, 14), Util.dp(this, 15));
        open.setBackground(Util.round(Util.TEAL, Util.dp(this, 14)));
        open.setOnClickListener(v -> tryPin());
        col.addView(open, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (AppLock.fingerprintReady(this)) {
            TextView fp = new TextView(this);
            fp.setText("👆 استخدم البصمة");
            fp.setTextColor(Color.WHITE);
            fp.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            fp.setGravity(Gravity.CENTER);
            fp.setPadding(Util.dp(this, 14), Util.dp(this, 14), Util.dp(this, 14), Util.dp(this, 14));
            fp.setBackground(Util.round(Color.parseColor("#262A33"), Util.dp(this, 14)));
            LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            flp.topMargin = Util.dp(this, 10);
            fp.setOnClickListener(v -> askFingerprint());
            col.addView(fp, flp);
        }

        TextView hint = new TextView(this);
        hint.setText("لو نسيت الرقم السري مفيش طريقة نرجّعه — الحل الوحيد مسح بيانات التطبيق من إعدادات أندرويد.");
        hint.setTextColor(Color.parseColor("#8A90A0"));
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, Util.dp(this, 24), 0, 0);
        col.addView(hint);

        updateWaitLabel();
    }

    private void tryPin() {
        long wait = AppLock.waitSeconds(this);
        if (wait > 0) {
            updateWaitLabel();
            return;
        }
        if (AppLock.checkPin(this, pin.getText().toString())) {
            Diag.crumb(this, "lock.open.ok");
            go();
        } else {
            Diag.crumb(this, "lock.open.fail");
            pin.setText("");
            long now = AppLock.waitSeconds(this);
            if (now > 0) {
                msg.setText("محاولات كتير. استنى " + now + " ثانية.");
                Toast.makeText(this, "استنى " + now + " ثانية وجرّب تاني", Toast.LENGTH_LONG).show();
            } else {
                msg.setText("الرقم غلط. جرّب تاني.");
            }
        }
    }

    private void updateWaitLabel() {
        long wait = AppLock.waitSeconds(this);
        if (wait > 0) {
            msg.setText("استنى " + wait + " ثانية قبل المحاولة الجاية.");
            ui.postDelayed(this::updateWaitLabel, 1000);
        }
    }

    private void askFingerprint() {
        if (Build.VERSION.SDK_INT < 28 || !AppLock.fingerprintReady(this)) return;
        try {
            final BiometricPrompt prompt = new BiometricPrompt.Builder(this)
                    .setTitle("افتح البرنامج")
                    .setNegativeButton("استخدم الرقم السري", getMainExecutor(), (d, w) -> {
                        if (pin != null) pin.requestFocus();
                    })
                    .build();
            prompt.authenticate(new CancellationSignal(), getMainExecutor(),
                    new BiometricPrompt.AuthenticationCallback() {
                        @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                            AppLock.unlockForSession();
                            Diag.crumb(LockActivity.this, "lock.open.finger");
                            go();
                        }

                        @Override public void onAuthenticationError(int code, CharSequence text) {
                            // refused, cancelled or no finger: the pad is still there
                            Diag.crumb(LockActivity.this, "lock.finger.err=" + code);
                        }
                    });
        } catch (Throwable t) {
            Diag.crumb(this, "lock.finger.unavailable");
        }
    }

    private void go() {
        try {
            Intent i = new Intent(this, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
            startActivity(i);
        } catch (Throwable ignored) {
        }
        finish();
    }

    @Override
    public void onBackPressed() {
        // back must not slip past the lock into the app behind it
        moveTaskToBack(true);
    }

    /** Used by Settings to switch the lock on: asks for a PIN twice before turning it on. */
    public static void setup(final Activity a) {
        final EditText p1 = new EditText(a);
        p1.setHint("رقم سري من ٤ لـ٦ أرقام");
        p1.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        p1.setSingleLine(true);
        final EditText p2 = new EditText(a);
        p2.setHint("الرقم تاني");
        p2.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        p2.setSingleLine(true);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Util.dp(a, 16), Util.dp(a, 8), Util.dp(a, 16), 0);
        box.addView(p1);
        box.addView(p2);
        TextView warn = new TextView(a);
        warn.setText("لو نسيت الرقم مفيش استعادة — الحل الوحيد مسح بيانات التطبيق.");
        warn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        warn.setTextColor(Color.parseColor("#8A90A0"));
        warn.setPadding(0, Util.dp(a, 8), 0, 0);
        box.addView(warn);
        new android.app.AlertDialog.Builder(a)
                .setTitle("اقفل البرنامج برقم سري")
                .setView(box)
                .setPositiveButton("فعّل القفل", (d, w) -> {
                    String one = p1.getText().toString();
                    String two = p2.getText().toString();
                    if (!AppLock.validPin(one)) {
                        Toast.makeText(a, "الرقم لازم يكون من ٤ لـ٦ أرقام", Toast.LENGTH_LONG).show();
                        return;
                    }
                    if (!one.equals(two)) {
                        Toast.makeText(a, "الرقمين مش زي بعض", Toast.LENGTH_LONG).show();
                        return;
                    }
                    if (AppLock.setPin(a, one)) {
                        AppLock.setEnabled(a, true);
                        Toast.makeText(a, "القفل اتفعّل", Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(a, "مقدرتش أحفظ الرقم", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    static void toast(Context c, String s) {
        Toast.makeText(c, s, Toast.LENGTH_SHORT).show();
    }
}
