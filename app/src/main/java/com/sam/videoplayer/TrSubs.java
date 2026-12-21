package com.sam.videoplayer;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * v1.30: turns a video's audio into an Arabic subtitle file.
 *
 * Nothing here runs by itself: the player asks for consent first, then this class pulls the audio
 * track out of the file (audio only, never the video), cuts it into chunks under the service's
 * request cap, sends each chunk to Groq for speech-to-text, translates the text lines to Arabic in
 * batches, and writes a standard SRT next to the app's own data.
 *
 * The SRT is keyed by the file's identity (path, size, modified time) so a second play is instant.
 */
public class TrSubs {

    public interface Cb {
        void onProgress(int chunk, int total, String stage);

        void onDone(File srt);

        void onError(String message);
    }

    /** A running job: cancel stops the work at the next safe point and removes its temp files. */
    public static class Job {
        volatile boolean cancelled;
        Thread thread;

        public void cancel() {
            cancelled = true;
            if (thread != null) thread.interrupt();
        }

        public boolean isCancelled() {
            return cancelled;
        }
    }

    static final String API = "https://api.groq.com/openai/v1";
    static final String ASR_MODEL = "whisper-large-v3";
    /** Models tried in order for the translation step; the first one that answers wins. */
    static final String[] MT_MODELS = {"llama-3.3-70b-versatile", "llama-3.1-8b-instant", "openai/gpt-oss-20b"};

    static final long MAX_CHUNK_BYTES = 18L * 1024 * 1024;   // the service caps a request at 25 MB
    static final long MAX_CHUNK_US = 10L * 60L * 1000000L;   // and 10 minutes keeps the rate limits happy

    // ------------------------------------------------------------------ storage

    static File dir(Context c) {
        File d = new File(c.getFilesDir(), "ar_subs");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    /** Stable key for a file's identity, so the same video always maps to the same subtitle file. */
    static String keyFor(String pathOrUri, long size, long modified) {
        String id = pathOrUri + "|" + size + "|" + modified;
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] h = md.digest(id.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 10; i++) sb.append(String.format(Locale.US, "%02x", h[i]));
            return sb.toString() + "_ar.srt";
        } catch (Exception e) {
            return Math.abs(id.hashCode()) + "_ar.srt";
        }
    }

    static File srtFor(Context c, Vid v) {
        long mod = 0;
        if (v.path != null) {
            File f = new File(v.path);
            if (f.exists()) mod = f.lastModified();
        }
        String id = v.path != null ? v.path : String.valueOf(v.uri);
        return new File(dir(c), keyFor(id, v.size, mod));
    }

    public static boolean has(Context c, Vid v) {
        File f = srtFor(c, v);
        return f.exists() && f.length() > 8;
    }

    // ------------------------------------------------------------------ chunk plan

    /** How many chunks a file needs, given its duration and audio bitrate. */
    static int chunkCount(long durationUs, int bitrate) {
        long maxUs = chunkLengthUs(bitrate);
        if (durationUs <= 0) return 1;
        return (int) Math.max(1, (durationUs + maxUs - 1) / maxUs);
    }

    static long chunkLengthUs(int bitrate) {
        long byBytes = MAX_CHUNK_BYTES * 8L * 1000000L / Math.max(32000, bitrate);
        return Math.min(MAX_CHUNK_US, byBytes);
    }

    // ------------------------------------------------------------------ entry point

    public static Job start(final Context c, final Vid v, final String apiKey, final Cb cb) {
        final Job job = new Job();
        final Context app = c.getApplicationContext();
        job.thread = new Thread(() -> {
            File tmpDir = new File(app.getCacheDir(), "artmp");
            try {
                File out = srtFor(app, v);
                if (out.exists() && out.length() > 8) {
                    done(cb, out);
                    return;
                }
                if (tmpDir.exists()) deleteAll(tmpDir);
                tmpDir.mkdirs();

                // 1. pull the audio track out in chunks
                List<File> chunks = new ArrayList<>();
                List<Long> bases = new ArrayList<>();
                int total = extractAudio(app, v, chunks, bases, job);
                if (job.cancelled) { deleteAll(tmpDir); return; }
                if (chunks.isEmpty()) throw new IOException("مفيش صوت في الملف ده");

                // 2. speech to text, chunk by chunk
                List<double[]> times = new ArrayList<>();
                List<String> lines = new ArrayList<>();
                for (int i = 0; i < chunks.size(); i++) {
                    if (job.cancelled) { deleteAll(tmpDir); return; }
                    progress(cb, i + 1, chunks.size(), "بيفهم الكلام");
                    long base = i < bases.size() ? bases.get(i) : 0;
                    transcribe(chunks.get(i), apiKey, base, times, lines);
                }
                if (lines.isEmpty()) throw new IOException("مفيش كلام مفهوم في الفيديو ده");
                deleteAll(tmpDir);

                // 3. translate the lines to Arabic
                List<String> arabic = new ArrayList<>();
                int batch = 40;
                for (int i = 0; i < lines.size(); i += batch) {
                    if (job.cancelled) return;
                    progress(cb, i + 1, lines.size(), "بيترجم للعربي");
                    arabic.addAll(translateBatch(lines.subList(i, Math.min(lines.size(), i + batch)), apiKey, job));
                }
                if (job.cancelled) return;

                // 4. write the SRT
                writeSrt(out, times, arabic);
                done(cb, out);
            } catch (Throwable t) {
                deleteAll(tmpDir);
                String msg = t.getMessage();
                if (msg == null || msg.isEmpty()) msg = "الترجمة ماكمّلتش، جرب تاني";
                if (job.cancelled) msg = "الترجمة اتلغت";
                fail(cb, msg);
            }
        }, "vp-translate");
        job.thread.start();
        return job;
    }

    private static void done(final Cb cb, final File f) {
        if (cb == null) return;
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> cb.onDone(f));
    }

    private static void fail(final Cb cb, final String m) {
        if (cb == null) return;
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> cb.onError(m));
    }

    private static void progress(final Cb cb, final int chunk, final int total, final String stage) {
        if (cb == null) return;
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> cb.onProgress(chunk, total, stage));
    }

    // ------------------------------------------------------------------ audio extraction

    /**
     * Copies the audio track into chunk files without re-encoding, so it is fast and the size stays
     * small. Returns the number of chunks; fills the file list and the per-chunk start offsets.
     */
    static int extractAudio(Context c, Vid v, List<File> out, List<Long> bases, Job job) throws Exception {
        MediaExtractor ex = new MediaExtractor();
        try {
            ex.setDataSource(c, v.uri, null);
            int track = -1;
            MediaFormat fmt = null;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat f = ex.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) { track = i; fmt = f; break; }
            }
            if (track < 0 || fmt == null) throw new IOException("مفيش صوت في الملف ده");
            ex.selectTrack(track);

            long durUs = fmt.containsKey(MediaFormat.KEY_DURATION) ? fmt.getLong(MediaFormat.KEY_DURATION) : 0;
            int bitrate = 128000;
            try {
                Integer br = fmt.containsKey(MediaFormat.KEY_BIT_RATE) ? fmt.getInteger(MediaFormat.KEY_BIT_RATE) : null;
                if (br != null && br > 0) bitrate = br;
            } catch (Throwable ignored) {
            }
            long stepUs = chunkLengthUs(bitrate);
            int total = chunkCount(durUs, bitrate);

            for (int i = 0; i < total; i++) {
                if (job != null && job.cancelled) break;
                long startUs = i * stepUs;
                File f = new File(c.getCacheDir(), "artmp/chunk_" + i + ".m4a");
                f.getParentFile().mkdirs();
                long base = cut(ex, fmt, startUs, startUs + stepUs, f);
                if (f.length() > 0) { out.add(f); bases.add(base); }
            }
            return total;
        } finally {
            try { ex.release(); } catch (Exception ignored) { }
        }
    }

    /** Cuts one chunk out of the selected audio track; returns the timestamp of its first sample. */
    private static long cut(MediaExtractor ex, MediaFormat fmt, long fromUs, long toUs, File outFile) throws IOException {
        MediaMuxer mux = new MediaMuxer(outFile.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        int outTrack;
        try {
            outTrack = mux.addTrack(fmt);
        } catch (Exception e) {
            try { mux.release(); } catch (Exception ignored) { }
            throw new IOException("الصوت في الملف ده مش بيتحول للترجمة (صيغة الصوت مش مدعومة)");
        }
        mux.start();
        long base = -1;
        try {
            ex.seekTo(fromUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC);
            java.nio.ByteBuffer buf = java.nio.ByteBuffer.allocate(1 << 20);
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            while (true) {
                int size = ex.readSampleData(buf, 0);
                if (size < 0) break;
                long t = ex.getSampleTime();
                if (t < 0) break;
                if (t >= toUs) break;
                if (t < fromUs - 200000L) { ex.advance(); continue; }
                if (base < 0) base = t;
                info.set(0, size, t - base, ex.getSampleFlags());
                mux.writeSampleData(outTrack, buf, info);
                ex.advance();
            }
        } finally {
            try { mux.stop(); } catch (Exception ignored) { }
            try { mux.release(); } catch (Exception ignored) { }
        }
        return Math.max(0, base);
    }

    // ------------------------------------------------------------------ speech to text

    private static void transcribe(File f, String key, long baseUs, List<double[]> times, List<String> lines) throws Exception {
        String boundary = "----vp" + System.nanoTime();
        HttpURLConnection c = (HttpURLConnection) new URL(API + "/audio/transcriptions").openConnection();
        c.setDoOutput(true);
        c.setRequestMethod("POST");
        c.setConnectTimeout(30000);
        c.setReadTimeout(240000);
        c.setRequestProperty("Authorization", "Bearer " + key);
        c.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);

        OutputStream os = c.getOutputStream();
        field(os, boundary, "model", ASR_MODEL);
        field(os, boundary, "response_format", "verbose_json");
        file(os, boundary, "file", f);
        os.write(("--" + boundary + "--\r\n").getBytes("UTF-8"));
        os.flush();
        os.close();

        int code = c.getResponseCode();
        String body = read(code < 400 ? c.getInputStream() : c.getErrorStream());
        c.disconnect();
        if (code == 401) throw new IOException("مفتاح Groq مش مقبول، راجع المفتاح في الإعدادات");
        if (code == 429) throw new IOException("خدمة الترجمة مشغولة دلوقتي (حد الاستخدام)، جرب بعد شوية");
        if (code >= 400) throw new IOException("خدمة تحويل الكلام لنص رجعت خطأ (" + code + ")");

        JSONObject j = new JSONObject(body);
        JSONArray segs = j.optJSONArray("segments");
        if (segs != null && segs.length() > 0) {
            for (int i = 0; i < segs.length(); i++) {
                JSONObject s = segs.getJSONObject(i);
                String txt = s.optString("text", "").trim();
                if (txt.isEmpty()) continue;
                double start = s.optDouble("start", 0) * 1000.0 + baseUs / 1000.0;
                double end = s.optDouble("end", 0) * 1000.0 + baseUs / 1000.0;
                times.add(new double[]{start, end});
                lines.add(txt);
            }
        } else {
            String txt = j.optString("text", "").trim();
            if (!txt.isEmpty()) {
                double start = baseUs / 1000.0;
                times.add(new double[]{start, start + 4000});
                lines.add(txt);
            }
        }
    }

    // ------------------------------------------------------------------ translation

    private static List<String> translateBatch(List<String> lines, String key, Job job) throws Exception {
        JSONArray arr = new JSONArray();
        for (String s : lines) arr.put(s);

        String lastError = "الترجمة ماكمّلتش";
        for (String model : MT_MODELS) {
            if (job != null && job.cancelled) return lines;
            JSONObject payload = new JSONObject();
            payload.put("model", model);
            payload.put("temperature", 0.1);
            JSONArray msgs = new JSONArray();
            msgs.put(new JSONObject().put("role", "system").put("content",
                    "You translate video subtitle lines into natural Modern Standard Arabic that an Egyptian viewer reads easily. "
                            + "Translate every line, keep the same number of lines and the same order, and never merge or drop lines. "
                            + "Reply with JSON only, exactly like {\"lines\":[\"...\",\"...\"]}."));
            msgs.put(new JSONObject().put("role", "user").put("content", arr.toString()));
            payload.put("messages", msgs);
            payload.put("response_format", new JSONObject().put("type", "json_object"));

            HttpURLConnection c = (HttpURLConnection) new URL(API + "/chat/completions").openConnection();
            c.setDoOutput(true);
            c.setRequestMethod("POST");
            c.setConnectTimeout(30000);
            c.setReadTimeout(120000);
            c.setRequestProperty("Authorization", "Bearer " + key);
            c.setRequestProperty("Content-Type", "application/json");
            OutputStream os = c.getOutputStream();
            os.write(payload.toString().getBytes("UTF-8"));
            os.flush();
            os.close();
            int code = c.getResponseCode();
            String body = read(code < 400 ? c.getInputStream() : c.getErrorStream());
            c.disconnect();

            if (code == 401) throw new IOException("مفتاح Groq مش مقبول، راجع المفتاح في الإعدادات");
            if (code == 404 || code == 400) { lastError = "موديل الترجمة مش متاح على المفتاح ده"; continue; }
            if (code == 429) throw new IOException("خدمة الترجمة مشغولة دلوقتي (حد الاستخدام)، جرب بعد شوية");
            if (code >= 400) { lastError = "خدمة الترجمة رجعت خطأ (" + code + ")"; continue; }

            List<String> out = parseLines(body, lines.size());
            if (out != null) return out;
            lastError = "رد الترجمة مش مفهوم";
        }
        throw new IOException(lastError);
    }

    /** Pulls the translated lines out of the model's JSON reply; null when it is unusable. */
    static List<String> parseLines(String body, int expected) {
        try {
            JSONObject j = new JSONObject(body);
            JSONArray ch = j.optJSONArray("choices");
            if (ch == null || ch.length() == 0) return null;
            String content = ch.getJSONObject(0).getJSONObject("message").optString("content", "");
            content = content.trim();
            List<String> out = new ArrayList<>();
            try {
                JSONObject o = new JSONObject(content);
                JSONArray lines = o.optJSONArray("lines");
                if (lines != null) for (int i = 0; i < lines.length(); i++) out.add(lines.optString(i, ""));
            } catch (Exception notJson) {
                for (String s : content.split("\n")) {
                    String t = s.trim();
                    if (t.isEmpty()) continue;
                    t = t.replaceFirst("^\\s*\\d+[.)\\-]\\s*", "");
                    out.add(t);
                }
            }
            if (out.size() != expected) return null;
            return out;
        } catch (Exception e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ SRT

    static void writeSrt(File out, List<double[]> times, List<String> lines) throws IOException {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < times.size() && i < lines.size(); i++) {
            double[] t = times.get(i);
            sb.append(i + 1).append('\n');
            sb.append(stamp(t[0])).append(" --> ").append(stamp(t[1])).append('\n');
            sb.append(lines.get(i).trim()).append("\n\n");
        }
        FileOutputStream fos = new FileOutputStream(out);
        fos.write(sb.toString().getBytes("UTF-8"));
        fos.close();
    }

    static String stamp(double ms) {
        long total = Math.max(0, Math.round(ms));
        long h = total / 3600000, m = (total % 3600000) / 60000, s = (total % 60000) / 1000, r = total % 1000;
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", h, m, s, r);
    }

    // ------------------------------------------------------------------ http helpers

    private static void field(OutputStream os, String boundary, String name, String value) throws IOException {
        os.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + name + "\"\r\n\r\n" + value + "\r\n").getBytes("UTF-8"));
    }

    private static void file(OutputStream os, String boundary, String name, File f) throws IOException {
        os.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + name + "\"; filename=\"" + f.getName()
                + "\"\r\nContent-Type: audio/mp4\r\n\r\n").getBytes("UTF-8"));
        java.io.FileInputStream in = new java.io.FileInputStream(f);
        byte[] buf = new byte[65536];
        int n;
        while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
        in.close();
        os.write("\r\n".getBytes("UTF-8"));
    }

    private static String read(InputStream is) throws IOException {
        if (is == null) return "";
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
        is.close();
        return bos.toString("UTF-8");
    }

    static void deleteAll(File f) {
        if (f == null || !f.exists()) return;
        if (f.isDirectory()) {
            File[] kids = f.listFiles();
            if (kids != null) for (File k : kids) deleteAll(k);
        }
        f.delete();
    }
}
