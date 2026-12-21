package com.sam.videoplayer;

import android.net.Uri;

public class Vid {
    public Uri uri;
    public String name;
    public String path;
    public long size;
    public long duration;
    public long id;
    public String folder;
    public long added; // v1.22: MediaStore DATE_ADDED (seconds), used by the drawer's date filter
}
