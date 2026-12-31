package com.sam.videoplayer;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/** v1.35: the album's three screens actually open, and the lock actually keeps it shut. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class VaultUiTest {

    private static View findText(View v, String text) {
        if (v instanceof TextView && String.valueOf(((TextView) v).getText()).contains(text)) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View hit = findText(g.getChildAt(i), text);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    private static List<EditText> fields(View v) {
        List<EditText> out = new ArrayList<>();
        collect(v, out);
        return out;
    }

    private static void collect(View v, List<EditText> out) {
        if (v instanceof EditText) out.add((EditText) v);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collect(g.getChildAt(i), out);
        }
    }

    @Test
    public void firstRunSetsAPasswordAndOpensTheList() {
        Vault.clearPassword(RuntimeEnvironment.getApplication());
        VaultActivity a = Robolectric.buildActivity(VaultActivity.class).setup().get();
        View root = a.getWindow().getDecorView();
        assertNotNull("the first-run screen did not appear", findText(root, "دي أول مرة"));

        List<EditText> f = fields(root);
        assertTrue("expected two password fields", f.size() >= 2);
        f.get(0).setText("1234");
        f.get(1).setText("1234");
        findText(root, "احفظ كلمة السر").performClick();

        assertTrue("the password was not stored", Vault.hasPassword(RuntimeEnvironment.getApplication()));
        assertNotNull("the album list did not open", findText(root, "ضيف فيديو للألبوم"));
        assertNotNull("the explanation of what happens to the file is missing", findText(root, "إيه اللي بيحصل للملف؟"));
    }

    @Test
    public void aWrongPasswordKeepsTheAlbumShut() {
        Vault.clearPassword(RuntimeEnvironment.getApplication());
        Vault.setPassword(RuntimeEnvironment.getApplication(), "1234");
        VaultActivity a = Robolectric.buildActivity(VaultActivity.class).setup().get();
        View root = a.getWindow().getDecorView();
        assertNotNull(findText(root, "الألبوم مقفول"));

        fields(root).get(0).setText("9999");
        findText(root, "افتح").performClick();
        assertNull("the list opened with a wrong password", findText(root, "ضيف فيديو للألبوم"));

        fields(root).get(0).setText("1234");
        findText(root, "افتح").performClick();
        assertNotNull("the right password did not open it", findText(root, "ضيف فيديو للألبوم"));
        Vault.clearPassword(RuntimeEnvironment.getApplication());
    }
}
