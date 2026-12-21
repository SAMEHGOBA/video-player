package com.sam.videoplayer;

import android.app.Activity;
import androidx.appcompat.app.AlertDialog;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SimpleAdapter;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Online subtitle search/download through the OpenSubtitles.com REST API.
 * The user pastes their own free API key (no keys are baked into the app).
 * Optional account login raises the daily download allowance.
 */
public class SubSearch {
    private static final String UA = "SamVideoPlayer v1.8";
    private static final String BASE = "https://api.opensubtitles.com/api/v1";

    public interface Cb { void onSub(File srtFile); }

    private static AlertDialog.Builder dlg(Activity a) {
        return Ui.dialog(a); // v1.29: Material 3 dialog
    }

    private static void toast(final Activity a, final String s) {
        new Handler(Looper.getMainLooper()).post(() -> Toast.makeText(a, s, Toast.LENGTH_LONG).show());
    }

    /** Entry point: makes sure an API key exists, then asks for the search query. */
    public static void start(final Activity act, final String defaultQuery, final Cb cb) {
        String key = Prefs.str(act, "os_key", "").trim();
        if (key.isEmpty()) keyDialog(act, () -> queryDialog(act, defaultQuery, cb));
        else queryDialog(act, defaultQuery, cb);
    }

    private static void keyDialog(final Activity act, final Runnable next) {
        LinearLayout l = new LinearLayout(act);
        l.setOrientation(LinearLayout.VERTICAL);
        int p = Util.dp(act, 20);
        l.setPadding(p, Util.dp(act, 8), p, 0);

        TextView how = new TextView(act);
        how.setText("عشان تبحث في OpenSubtitles (أكبر مكتبة ترجمة) محتاج مفتاح مجاني من حسابك:\n١) افتح opensubtitles.com واعمل حساب مجاني\n٢) من القايمة: API → Consumers → New consumer\n٣) انسخ المفتاح والصقه هنا\n\nاسم المستخدم والباسورد اختياري: من غيرهم تقدر تحمّل ٥ ترجمات في اليوم، وبيهم ٢٠ في اليوم.");
        how.setTextColor(android.graphics.Color.WHITE);
        how.setTextSize(13);
        l.addView(how);

        final EditText keyEt = new EditText(act);
        keyEt.setHint("مفتاح API (إجباري)");
        keyEt.setSingleLine(true);
        keyEt.setInputType(InputType.TYPE_CLASS_TEXT);
        keyEt.setText(Prefs.str(act, "os_key", ""));
        l.addView(keyEt);

        final EditText userEt = new EditText(act);
        userEt.setHint("اسم المستخدم (اختياري)");
        userEt.setSingleLine(true);
        userEt.setText(Prefs.str(act, "os_user", ""));
        l.addView(userEt);

        final EditText passEt = new EditText(act);
        passEt.setHint("الباسورد (اختياري)");
        passEt.setSingleLine(true);
        passEt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        passEt.setText(Prefs.str(act, "os_pass", ""));
        l.addView(passEt);

        dlg(act).setTitle("إعداد OpenSubtitles").setView(l)
                .setPositiveButton("حفظ ومتابعة", (d, w) -> {
                    String k = keyEt.getText().toString().trim();
                    if (k.isEmpty()) { toast(act, "لازم تحط مفتاح API الأول"); return; }
                    String u = userEt.getText().toString().trim(), pw = passEt.getText().toString();
                    String oldU = Prefs.str(act, "os_user", "");
                    Prefs.sp(act).edit().putString("os_key", k).putString("os_user", u).putString("os_pass", pw).apply();
                    if (!u.equals(oldU)) Prefs.sp(act).edit().remove("os_token").remove("os_token_at").apply();
                    toast(act, "اتحفظ");
                    next.run();
                })
                .setNegativeButton("إلغاء", null).show();
    }

    private static void queryDialog(final Activity act, final String defaultQuery, final Cb cb) {
        LinearLayout l = new LinearLayout(act);
        l.setOrientation(LinearLayout.VERTICAL);
        int p = Util.dp(act, 20);
        l.setPadding(p, Util.dp(act, 8), p, 0);
        final EditText q = new EditText(act);
        q.setText(cleanQuery(defaultQuery));
        q.setSelectAllOnFocus(true);
        q.setSingleLine(true);
        q.setInputType(InputType.TYPE_CLASS_TEXT);
        l.addView(q);
        final CheckBox en = new CheckBox(act);
        en.setText("دور بالإنجليزي كمان (مش عربي بس)");
        en.setTextColor(android.graphics.Color.WHITE);
        l.addView(en);
        TextView edit = new TextView(act);
        edit.setText("تغيير مفتاح API أو بيانات الدخول");
        edit.setTextColor(Util.TEAL);
        edit.setTextSize(13);
        edit.setPadding(0, Util.dp(act, 10), 0, 0);
        edit.setOnClickListener(v -> keyDialog(act, () -> queryDialog(act, defaultQuery, cb)));
        l.addView(edit);

        dlg(act).setTitle("تحميل ترجمة من OpenSubtitles").setView(l)
                .setPositiveButton("ابحث", (d, w) -> {
                    String query = q.getText().toString().trim();
                    if (query.isEmpty()) return;
                    doSearch(act, query, en.isChecked(), cb);
                })
                .setNegativeButton("إلغاء", null).show();
    }

    static String cleanQuery(String name) {
        if (name == null) return "";
        String n = name;
        int dot = n.lastIndexOf('.');
        if (dot > 0) n = n.substring(0, dot);
        n = n.replaceAll("[._\\[\\](){}-]+", " ");
        n = n.replaceAll("(?i)\\b(480p|720p|1080p|2160p|4320p|4k|8k|10bit|x264|x265|h264|h265|hevc|avc|web[- ]?dl|webrip|web|bluray|bdrip|brrip|hdrip|dvdrip|dvdscr|cam|ts|hd-ts|hdr|sdr|aac|ac3|eac3|dts|mp3|yify|yts|rarbg|amzn|amazon|nf|netflix|dsnp|hulu|atvp|proper|repack|extended|unrated|remastered|complete|internal|multi|dual|audio|subs?|ita|eng|ger|fre|spa)\\b", " ");
        n = n.replaceAll("\\b\\d{3,4}p\\b", " ");
        n = n.replaceAll("\\s+", " ").trim();
        return n.isEmpty() ? (name == null ? "" : name) : n;
    }

    private static String key(Activity a) { return Prefs.str(a, "os_key", "").trim(); }

    /** Logs in if user/pass are set and there is no fresh token; returns token or null. */
    private static String ensureToken(Activity a) {
        String u = Prefs.str(a, "os_user", "").trim();
        String pw = Prefs.str(a, "os_pass", "");
        if (u.isEmpty() || pw.isEmpty()) return null;
        String tok = Prefs.str(a, "os_token", "");
        long at = Prefs.lng(a, "os_token_at", 0);
        if (!tok.isEmpty() && System.currentTimeMillis() - at < 20L * 3600 * 1000) return tok;
        try {
            JSONObject body = new JSONObject();
            body.put("username", u);
            body.put("password", pw);
            JSONObject r = req("POST", BASE + "/login", a, null, body.toString());
            if (r != null && r.optInt("status", 0) == 200 && r.has("token")) {
                String t = r.getString("token");
                Prefs.sp(a).edit().putString("os_token", t).putLong("os_token_at", System.currentTimeMillis()).apply();
                return t;
            }
        } catch (Exception ignored) {}
        return null;
    }

    /** One HTTP call. token may be null (anonymous). Returns parsed JSON or null on error; errors toasted. */
    private static JSONObject req(String method, String url, Activity a, String token, String body) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setRequestMethod(method);
            c.setConnectTimeout(15000);
            c.setReadTimeout(20000);
            c.setRequestProperty("Api-Key", key(a));
            c.setRequestProperty("User-Agent", UA);
            c.setRequestProperty("Accept", "application/json");
            if (token != null) c.setRequestProperty("Authorization", "Bearer " + token);
            if (body != null) {
                c.setRequestProperty("Content-Type", "application/json");
                c.setDoOutput(true);
                OutputStream os = c.getOutputStream();
                os.write(body.getBytes("UTF-8"));
                os.close();
            }
            int code = c.getResponseCode();
            InputStream is = code >= 200 && code < 300 ? c.getInputStream() : c.getErrorStream();
            BufferedReader br = new BufferedReader(new InputStreamReader(is, "UTF-8"));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            br.close();
            if (code == 401 || code == 403) { toast(a, "مفتاح API مش مظبوط أو بيانات الدخول غلط. راجعها من «تغيير مفتاح API»"); return null; }
            if (code == 429) { toast(a, "ضغطت كتير بسرعة، استنى ثواني وجرب تاني"); return null; }
            if (code < 200 || code >= 300) { toast(a, "OpenSubtitles رد بخطأ (" + code + ")"); return null; }
            return new JSONObject(sb.toString());
        } catch (Exception e) {
            toast(a, "مفيش نت أو في مشكلة في الاتصال");
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static void doSearch(final Activity act, final String query, final boolean withEn, final Cb cb) {
        toast(act, "بدور على ترجمات...");
        new Thread(() -> {
            try {
                String langs = withEn ? "ar,en" : "ar";
                JSONObject r = req("GET", BASE + "/subtitles?query=" + URLEncoder.encode(query, "UTF-8") + "&languages=" + langs, act, null, null);
                if (r == null) return;
                JSONArray data = r.optJSONArray("data");
                final List<Map<String, String>> rows = new ArrayList<>();
                final List<Long> fileIds = new ArrayList<>();
                if (data != null) {
                    for (int i = 0; i < data.length() && rows.size() < 40; i++) {
                        JSONObject at = data.getJSONObject(i).optJSONObject("attributes");
                        if (at == null) continue;
                        JSONArray files = at.optJSONArray("files");
                        if (files == null || files.length() == 0) continue;
                        long fid = files.getJSONObject(0).optLong("file_id", 0);
                        if (fid == 0) continue;
                        String rel = at.optString("release", "?");
                        String lang = at.optString("language", "?");
                        long dls = at.optLong("download_count", 0);
                        JSONObject fd = at.optJSONObject("feature_details");
                        String movie = fd != null ? fd.optString("movie_name", fd.optString("title", "")) : "";
                        Map<String, String> m = new HashMap<>();
                        m.put("t1", ("ar".equals(lang) ? "🇪🇬 عربي" : "🇬🇧 إنجليزي") + "  •  " + movie);
                        m.put("t2", rel + "  •  " + dls + " تحميل");
                        rows.add(m);
                        fileIds.add(fid);
                    }
                }
                new Handler(Looper.getMainLooper()).post(() -> {
                    if (rows.isEmpty()) { toast(act, "ملقتش ترجمات للاسم ده. جرب اسم أبسط (اسم الفيلم والسنة بس)"); return; }
                    resultsDialog(act, rows, fileIds, cb);
                });
            } catch (Exception e) {
                toast(act, "حصل خطأ أثناء البحث");
            }
        }).start();
    }

    private static void resultsDialog(final Activity act, final List<Map<String, String>> rows, final List<Long> fileIds, final Cb cb) {
        SimpleAdapter ad = new SimpleAdapter(act, rows, android.R.layout.simple_list_item_2,
                new String[]{"t1", "t2"}, new int[]{android.R.id.text1, android.R.id.text2});
        dlg(act).setTitle("النتايج (" + rows.size() + ")").setAdapter(ad, (d, w) -> download(act, fileIds.get(w), cb)).show();
    }

    private static void download(final Activity act, final long fileId, final Cb cb) {
        toast(act, "بحمّل الترجمة...");
        new Thread(() -> {
            try {
                String token = ensureToken(act);
                JSONObject body = new JSONObject();
                body.put("file_id", fileId);
                JSONObject r = req("POST", BASE + "/download", act, token, body.toString());
                if (r == null) return;
                String link = r.optString("link", "");
                if (link.isEmpty()) { toast(act, "التحميل اترفض. ممكن تكون خلّصت عدد التحميلات المجاني النهارده"); return; }
                int remaining = r.optInt("remaining", -1);

                HttpURLConnection c = (HttpURLConnection) new URL(link).openConnection();
                c.setConnectTimeout(15000);
                c.setReadTimeout(30000);
                c.setRequestProperty("User-Agent", UA);
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                InputStream is = c.getInputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = is.read(buf)) != -1) bos.write(buf, 0, n);
                is.close();
                c.disconnect();
                if (bos.size() < 20) { toast(act, "الملف اللي نزل فاضي أو مش مظبوط"); return; }

                File dir = new File(act.getCacheDir(), "subs");
                dir.mkdirs();
                File f = new File(dir, "sub_" + fileId + ".srt");
                FileOutputStream fos = new FileOutputStream(f);
                fos.write(bos.toByteArray());
                fos.close();

                final int rem = remaining;
                new Handler(Looper.getMainLooper()).post(() -> {
                    toast(act, rem >= 0 ? "الترجمة اتحمّلت واشتغلت (فاضلك " + rem + " تحميل النهارده)" : "الترجمة اتحمّلت واشتغلت");
                    cb.onSub(f);
                });
            } catch (Exception e) {
                toast(act, "التحميل ماكمّلش");
            }
        }).start();
    }
}
