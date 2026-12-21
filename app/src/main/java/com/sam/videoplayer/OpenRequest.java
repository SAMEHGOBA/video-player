package com.sam.videoplayer;

import android.content.Intent;
import android.net.Uri;

import java.util.ArrayList;
import java.util.List;

/**
 * v1.21: what an "open this video" intent asks the player to play.
 *
 * The same parser is used on a cold start and when the request arrives at a player that is
 * already running (onNewIntent). That second path is why a second video did not replace the
 * first one: the intent was delivered, but nothing read it, so the old video kept playing.
 */
public final class OpenRequest {

    /** Videos to play, in order. */
    public final List<Uri> items = new ArrayList<>();
    /** Which of them to start on. */
    public int index = 0;
    /** True when the intent carried a single data URI (opened from outside the app). */
    public boolean external = false;

    public boolean isEmpty() { return items.isEmpty(); }

    /** Identity of the request, so an identical repeat of what is already playing is ignored. */
    public String key() {
        StringBuilder b = new StringBuilder();
        for (Uri u : items) b.append(u).append('\n');
        return b.append('#').append(index).toString();
    }

    /** Reads an intent: either a "uris" array with an optional "index", or a single data URI. */
    public static OpenRequest from(Intent in) {
        OpenRequest r = new OpenRequest();
        if (in == null) return r;
        String[] arr = in.getStringArrayExtra("uris");
        if (arr != null) {
            for (String s : arr) {
                if (s != null && s.length() > 0) r.items.add(Uri.parse(s));
            }
            if (r.items.isEmpty()) return r;
            int idx = in.getIntExtra("index", 0);
            r.index = Math.max(0, Math.min(idx, r.items.size() - 1));
            return r;
        }
        Uri data = in.getData();
        if (data != null) {
            r.items.add(data);
            r.external = true;
        }
        return r;
    }
}
