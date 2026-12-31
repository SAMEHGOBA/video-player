package com.sam.videoplayer;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * v1.35: the private album.
 *
 * Three screens in one: set the password the first time, unlock, then the list. The explanation of
 * what happens to the original file, and how to get a file back out, is on the first two screens and
 * not hidden behind a help button — a private album nobody can get out of is a trap.
 */
public class VaultActivity extends Activity {

    private static final int REQ_ADD = 501;
    private static final int REQ_DELETE = 502;

    private boolean unlocked = false;
    private LinearLayout col;
    private final List<Uri> pendingDeletes = new ArrayList<>();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        try {
            build();
        } catch (Throwable t) {
            Diag.logCrash(this, t);
            Toast.makeText(this, "شاشة الألبوم فيها مشكلة. ابعت تقرير حالة.", Toast.LENGTH_LONG).show();
            finish();
        }
    }

    private void build() {
        Diag.crumb(this, "vault.open");
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Util.BG);
        sv.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Util.dp(this, 16), Util.dp(this, 26), Util.dp(this, 16), Util.dp(this, 30));
        sv.addView(col);
        setContentView(sv);

        TextView t = new TextView(this);
        t.setText("الألبوم الخاص");
        t.setTextColor(Color.WHITE);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        t.setPadding(Util.dp(this, 6), 0, 0, Util.dp(this, 6));
        col.addView(t);

        if (!Vault.hasPassword(this)) {
            buildSetPassword();
        } else if (!unlocked) {
            buildUnlock();
        } else {
            buildList();
        }
    }

    // ---------------------------------------------------------------- first run

    private void buildSetPassword() {
        explain("دي أول مرة تفتح الألبوم. اختار كلمة سر من ٤ حروف أو أرقام على الأقل.\n"
                + "مفيش طريقة نستعيدها لو نسيتها، فاختار حاجة تفتكرها.");

        final EditText p1 = field("كلمة السر");
        final EditText p2 = field("كلمة السر تاني");
        col.addView(p1);
        col.addView(p2);

        TextView ok = button("احفظ كلمة السر", Color.parseColor("#16A34A"));
        ok.setOnClickListener(v -> {
            String a = p1.getText().toString();
            String b = p2.getText().toString();
            if (a.trim().length() < 4) {
                Toast.makeText(this, "كلمة السر قصيرة", Toast.LENGTH_SHORT).show();
                return;
            }
            if (!a.equals(b)) {
                Toast.makeText(this, "الكلمتين مش زي بعض", Toast.LENGTH_SHORT).show();
                return;
            }
            if (Vault.setPassword(this, a)) {
                unlocked = true;
                Diag.crumb(this, "vault.password.set");
                rebuild();
            } else {
                Toast.makeText(this, "مقدرتش أحفظ كلمة السر", Toast.LENGTH_SHORT).show();
            }
        });
        col.addView(ok);
        addWhatHappens();
    }

    private void buildUnlock() {
        explain("الألبوم مقفول. اكتب كلمة السر.");
        final EditText p = field("كلمة السر");
        p.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        col.addView(p);
        TextView ok = button("افتح", Util.TEAL);
        ok.setOnClickListener(v -> {
            if (Vault.check(this, p.getText().toString())) {
                unlocked = true;
                Diag.crumb(this, "vault.unlock.ok");
                rebuild();
            } else {
                Diag.crumb(this, "vault.unlock.fail");
                Toast.makeText(this, "كلمة السر غلط", Toast.LENGTH_SHORT).show();
            }
        });
        col.addView(ok);
    }

    // ---------------------------------------------------------------- the list

    private void buildList() {
        List<Vault.Item> items = Vault.list(this);

        TextView add = button("➕ ضيف فيديو للألبوم", Color.parseColor("#6D28D9"));
        add.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("video/*");
            try {
                startActivityForResult(i, REQ_ADD);
            } catch (Throwable e) {
                Toast.makeText(this, "مفيش تطبيق بيختار فيديو", Toast.LENGTH_LONG).show();
            }
        });
        col.addView(add);

        if (items.isEmpty()) {
            TextView e = new TextView(this);
            e.setText("الألبوم فاضي. أي فيديو تضيفه هنا بيتنقل لمساحة التطبيق الخاصة، ويختفي من المعرض.");
            e.setTextColor(Color.parseColor("#8A90A0"));
            e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            e.setPadding(Util.dp(this, 6), Util.dp(this, 16), 0, 0);
            col.addView(e);
        }

        for (final Vault.Item it : items) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(Util.round(Util.CARD, Util.dp(this, 16)));
            card.setPadding(Util.dp(this, 14), Util.dp(this, 12), Util.dp(this, 14), Util.dp(this, 10));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = Util.dp(this, 10);

            TextView n = new TextView(this);
            n.setText(it.name);
            n.setTextColor(Color.WHITE);
            n.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            card.addView(n);

            TextView m = new TextView(this);
            m.setText(Util.formatSize(it.size) + " • في الألبوم");
            m.setTextColor(Color.parseColor("#8A90A0"));
            m.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            m.setPadding(0, Util.dp(this, 2), 0, Util.dp(this, 8));
            card.addView(m);

            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(small("▶ شغّل", Util.TEAL, v -> play(it)));
            row.addView(small("استرجع", Color.parseColor("#16A34A"), v -> restore(it)));
            row.addView(small("امسح", Color.parseColor("#DC2626"), v -> deleteForever(it)));
            card.addView(row);
            col.addView(card, lp);
        }

        TextView lock = button("🔒 اقفل الألبوم", Color.parseColor("#262A33"));
        lock.setOnClickListener(v -> {
            unlocked = false;
            rebuild();
        });
        col.addView(lock);

        addWhatHappens();
    }

    // ---------------------------------------------------------------- actions

    private void play(Vault.Item it) {
        Intent i = new Intent(this, PlayerActivity.class);
        i.putExtra("uris", new String[]{Uri.fromFile(it.file).toString()});
        i.putExtra("index", 0);
        try {
            startActivity(i);
        } catch (Throwable t) {
            Toast.makeText(this, "مقدرتش أشغل الملف", Toast.LENGTH_SHORT).show();
        }
    }

    private void restore(final Vault.Item it) {
        new AlertDialog.Builder(this)
                .setTitle("أرجّع الفيديو للمعرض؟")
                .setMessage("هيترجع لمجلد Movies/Video Player على التليفون، وهيبان في المعرض تاني، وهيتشال من الألبوم.")
                .setPositiveButton("رجّعه", (d, w) -> {
                    boolean ok = Vault.restore(this, it, "Video Player");
                    Toast.makeText(this, ok ? "رجع للمجلد Movies/Video Player" : "مقدرتش أرجّعه", Toast.LENGTH_LONG).show();
                    Diag.crumb(this, "vault.restore " + (ok ? "ok" : "fail"));
                    rebuild();
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private void deleteForever(final Vault.Item it) {
        new AlertDialog.Builder(this)
                .setTitle("امسح الفيديو نهائي؟")
                .setMessage("مش هيترجع تاني، ومفيش نسخة تانية في المعرض.")
                .setPositiveButton("امسح", (d, w) -> {
                    boolean ok = Vault.deleteForever(it);
                    Toast.makeText(this, ok ? "اتمسح" : "مقدرتش أمسحه", Toast.LENGTH_SHORT).show();
                    rebuild();
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req == REQ_ADD) {
            if (res != RESULT_OK || data == null || data.getData() == null) return;
            Uri u = data.getData();
            String name = nameOf(u);
            Vault.Moved m = Vault.moveIn(this, u, name);
            if (!m.copied) {
                Diag.crumb(this, "vault.move fail " + m.error);
                Toast.makeText(this, "مقدرتش أنقله، والملف زي ما هو مكانه", Toast.LENGTH_LONG).show();
                return;
            }
            Diag.crumb(this, "vault.move ok deleted=" + m.originalDeleted);
            if (m.originalLeft != null) {
                // the copy is safe; the system still wants his confirmation before the original goes
                if (Build.VERSION.SDK_INT >= 30) {
                    pendingDeletes.add(m.originalLeft);
                    try {
                        PendingIntent pi = MediaStore.createDeleteRequest(getContentResolver(), pendingDeletes);
                        startIntentSenderForResult(pi.getIntentSender(), REQ_DELETE, null, 0, 0, 0);
                    } catch (Throwable t) {
                        Toast.makeText(this, "الفيديو في الألبوم. امسح الأصل من المعرض بنفسك عشان يختفي.",
                                Toast.LENGTH_LONG).show();
                    }
                } else {
                    Toast.makeText(this, "الفيديو في الألبوم. امسح الأصل من المعرض بنفسك عشان يختفي.",
                            Toast.LENGTH_LONG).show();
                }
            } else {
                Toast.makeText(this, "الفيديو بقى في الألبوم، والأصل اتمسح من المعرض", Toast.LENGTH_LONG).show();
            }
            rebuild();
            return;
        }
        if (req == REQ_DELETE) {
            pendingDeletes.clear();
            Diag.crumb(this, "vault.delete.request " + (res == RESULT_OK ? "ok" : "cancelled"));
            Toast.makeText(this, res == RESULT_OK
                    ? "الأصل اتمسح من المعرض"
                    : "الأصل لسه في المعرض، والنسخة في الألبوم", Toast.LENGTH_LONG).show();
            rebuild();
        }
    }

    private String nameOf(Uri u) {
        try {
            Vid v = Util.describe(this, u);
            if (v != null && v.name != null) return v.name;
        } catch (Throwable ignored) {
        }
        String last = u.getLastPathSegment();
        return last == null ? "video.mp4" : last;
    }

    // ---------------------------------------------------------------- ui helpers

    private void rebuild() {
        col.removeAllViews();
        build();
    }

    /** The plain answer to "what happens to my file", on every screen. */
    private void addWhatHappens() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Util.round(Color.parseColor("#1B2430"), Util.dp(this, 16)));
        card.setPadding(Util.dp(this, 14), Util.dp(this, 12), Util.dp(this, 14), Util.dp(this, 12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Util.dp(this, 18);

        TextView h = new TextView(this);
        h.setText("إيه اللي بيحصل للملف؟");
        h.setTextColor(Color.WHITE);
        h.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        card.addView(h);

        TextView b = new TextView(this);
        b.setText("• الفيديو بيتنقل لمساحة التطبيق الخاصة، فالمعرض وتطبيقات تانية مش بيشوفوه.\n"
                + "• الأصل بيتحذف من التليفون بعد ما نتأكد إن النسخة سليمة. لو النسخة فشلت، الأصل بيفضل مكانه.\n"
                + "• ترجّعه في أي وقت من زرار «استرجع»: بيرجع لمجلد Movies/Video Player ويبان في المعرض تاني.\n"
                + "• الملفات مش مشفّرة. حد ماسك تليفونك المفتوح مش هيشوفها من غير كلمة السر، لكن ده مش حماية من حد عنده صلاحية كاملة على الجهاز.");
        b.setTextColor(Color.parseColor("#B9BEC9"));
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        b.setPadding(0, Util.dp(this, 6), 0, 0);
        card.addView(b);
        col.addView(card, lp);
    }

    private void explain(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(Color.parseColor("#B9BEC9"));
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        t.setPadding(Util.dp(this, 6), Util.dp(this, 6), 0, Util.dp(this, 14));
        col.addView(t);
    }

    private EditText field(String hint) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setSingleLine(true);
        e.setTextColor(Color.WHITE);
        e.setHintTextColor(Color.parseColor("#8A90A0"));
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        e.setBackground(Util.round(Util.CARD, Util.dp(this, 12)));
        e.setPadding(Util.dp(this, 12), Util.dp(this, 10), Util.dp(this, 12), Util.dp(this, 10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Util.dp(this, 10);
        e.setLayoutParams(lp);
        return e;
    }

    private TextView button(String label, int color) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(Color.WHITE);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Util.dp(this, 14), Util.dp(this, 14), Util.dp(this, 14), Util.dp(this, 14));
        t.setBackground(Util.round(color, Util.dp(this, 14)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Util.dp(this, 10);
        lp.bottomMargin = Util.dp(this, 6);
        t.setLayoutParams(lp);
        return t;
    }

    private TextView small(String label, int color, View.OnClickListener l) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        t.setPadding(Util.dp(this, 10), Util.dp(this, 8), Util.dp(this, 10), Util.dp(this, 8));
        t.setOnClickListener(l);
        return t;
    }
}
