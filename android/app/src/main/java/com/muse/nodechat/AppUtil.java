package com.muse.nodechat;

import android.content.Context;
import android.webkit.WebView;

import java.io.File;
import java.util.Locale;

/**
 * Cache aplikasi.
 *
 * WebView.clearCache(true) menghapus cache HTTP di memori dan disk. Ia
 * TIDAK menyentuh cookie, DOM storage, atau IndexedDB, jadi sesi login
 * tetap hidup. Batas jujurnya: menurut dokumentasi Android cache itu
 * per-aplikasi, bukan per profil, jadi tombol di panel mana pun
 * membersihkan cache semua panel sekaligus.
 */
public class AppUtil {
    public static long cacheBytes(Context c) {
        long n = size(c.getCacheDir());
        File ext = c.getExternalCacheDir();
        if (ext != null) n += size(ext);
        return n;
    }

    private static long size(File f) {
        if (f == null || !f.exists()) return 0;
        if (f.isFile()) return f.length();
        long n = 0;
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) n += size(k);
        return n;
    }

    public static String human(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(Locale.ROOT, "%.0f KB", bytes / 1024f);
        if (bytes < 1024L * 1024 * 1024)
            return String.format(Locale.ROOT, "%.1f MB", bytes / (1024f * 1024f));
        return String.format(Locale.ROOT, "%.2f GB", bytes / (1024f * 1024f * 1024f));
    }

    /** Bersihkan cache saja. Cookie dan sesi login tidak disentuh. */
    public static void clearCache(Context c) {
        try {
            WebView temp = new WebView(c);
            temp.clearCache(true);
            temp.destroy();
        } catch (Throwable ignored) {}
    }
}
