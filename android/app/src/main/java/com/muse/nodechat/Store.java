package com.muse.nodechat;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Data Node Chat, semua lokal di HP.
 *
 * Akun di sini cuma LABEL (mis. alamat email) supaya tab tidak tertukar.
 * Tidak ada password, tidak ada OTP, tidak ada isian login otomatis.
 * Gemini memakai akun Google, web lain loginnya sendiri-sendiri; karena itu
 * tiap sambungan akun-ke-web punya profil WebView sendiri dan membuka
 * halaman login asli web tujuannya.
 */
public class Store {
    public static class Account {
        public String id, label;
        Account(String id, String label) { this.id = id; this.label = label; }
    }

    public static class Web {
        public String id, name, url;
        Web(String id, String name, String url) { this.id = id; this.name = name; this.url = url; }
    }

    public static class Link {
        public String id, accountId, webId;
        Link(String id, String a, String w) { this.id = id; accountId = a; webId = w; }
        /** Nama profil WebView sambungan ini. */
        public String profile() { return "link_" + id; }
    }

    /**
     * Web yang dikenal: ketik namanya, alamat resminya terisi sendiri.
     * Kolom: kata kunci | nama rapi | URL resmi | catatan login jujur.
     * Nama di luar daftar ini TIDAK ditebak domainnya; aplikasi minta
     * alamatnya sekali saja lalu menyimpannya.
     */
    public static final String[][] KNOWN = {
        {"gemini", "Gemini", "https://gemini.google.com",
         "Gemini memakai akun Google. Ini yang paling ketat soal WebView: Google kadang menolak login dengan pesan browser tidak aman, atau meminta verifikasi ulang. Kalau ditolak, itu keputusan Google, bukan kabelnya yang salah."},
        {"chatgpt", "ChatGPT", "https://chatgpt.com",
         "ChatGPT loginnya sendiri (akun OpenAI, atau tombol lanjut dengan Google di halaman aslinya). Biasanya lebih longgar daripada Gemini, tapi tetap bisa minta verifikasi atau CAPTCHA."},
        {"claude", "Claude", "https://claude.ai",
         "Claude loginnya sendiri, biasanya lewat tautan atau kode yang dikirim ke email. Bisa minta verifikasi ulang berkala."},
        {"deepseek", "DeepSeek", "https://chat.deepseek.com",
         "DeepSeek loginnya sendiri. Kadang ada pemeriksaan anti-bot sebelum masuk."},
        {"grok", "Grok", "https://grok.com",
         "Grok loginnya sendiri (akun X atau email). Pemeriksaan anti-botnya bisa muncul di WebView."},
        {"perplexity", "Perplexity", "https://www.perplexity.ai",
         "Perplexity loginnya sendiri, biasanya kode lewat email. Sebagian fiturnya jalan tanpa login."},
        {"copilot", "Copilot", "https://copilot.microsoft.com",
         "Copilot memakai akun Microsoft. Microsoft juga kadang cerewet soal WebView dan verifikasi."},
    };

    /** Cari web yang dikenal dari ketikan pengguna. Null bila tidak dikenal. */
    public static String[] lookup(String typed) {
        String t = typed.trim().toLowerCase(Locale.ROOT).replaceAll("[\\s._-]+", "");
        if (t.isEmpty()) return null;
        for (String[] k : KNOWN) {
            String key = k[0].replaceAll("[\\s._-]+", "");
            if (t.equals(key)) return k;
        }
        // "chat gpt", "google gemini", "microsoft copilot" tetap ketemu.
        for (String[] k : KNOWN) {
            String key = k[0].replaceAll("[\\s._-]+", "");
            if (t.endsWith(key) || t.startsWith(key)) return k;
        }
        return null;
    }

    /** Catatan login untuk web yang sudah tersimpan, dicocokkan dari URL-nya. */
    public static String noteFor(Web w) {
        for (String[] k : KNOWN) if (w.url.equals(k[2])) return k[3];
        return "Web ini kamu tambahkan sendiri, jadi loginnya mengikuti aturan web itu. "
            + "Web mana pun bisa menolak WebView atau meminta verifikasi ulang; itu di luar kendali aplikasi ini.";
    }

    /**
     * Rapikan alamat ketikan pengguna. Hanya HTTPS yang diterima, dan
     * host-nya harus kelihatan seperti domain sungguhan.
     * Mengembalikan null bila tidak sah.
     */
    public static String cleanUrl(String typed) {
        String s = typed.trim();
        if (s.isEmpty()) return null;
        String low = s.toLowerCase(Locale.ROOT);
        if (low.startsWith("http://")) return null;              // HTTPS saja
        if (!low.startsWith("https://")) s = "https://" + s;
        try {
            java.net.URI u = new java.net.URI(s);
            String host = u.getHost();
            if (host == null || !host.contains(".") || host.startsWith(".") || host.endsWith("."))
                return null;
            if (u.getUserInfo() != null) return null;            // jangan titip kredensial di URL
            String path = u.getRawPath() == null ? "" : u.getRawPath();
            if (path.equals("/")) path = "";
            String out = "https://" + host.toLowerCase(Locale.ROOT)
                + (u.getPort() > 0 ? ":" + u.getPort() : "") + path;
            if (u.getRawQuery() != null) out += "?" + u.getRawQuery();
            return out;
        } catch (Exception e) {
            return null;
        }
    }

    private final SharedPreferences prefs;
    public final List<Account> accounts = new ArrayList<>();
    public final List<Web> webs = new ArrayList<>();
    public final List<Link> links = new ArrayList<>();

    public Store(Context c) {
        prefs = c.getSharedPreferences("nodechat", Context.MODE_PRIVATE);
        load();
    }

    private void load() {
        accounts.clear(); webs.clear(); links.clear();
        try {
            JSONArray a = new JSONArray(prefs.getString("accounts", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                accounts.add(new Account(o.getString("id"), o.getString("label")));
            }
            JSONArray w = new JSONArray(prefs.getString("webs", "[]"));
            for (int i = 0; i < w.length(); i++) {
                JSONObject o = w.getJSONObject(i);
                webs.add(new Web(o.getString("id"), o.getString("name"), o.getString("url")));
            }
            JSONArray l = new JSONArray(prefs.getString("links", "[]"));
            for (int i = 0; i < l.length(); i++) {
                JSONObject o = l.getJSONObject(i);
                links.add(new Link(o.getString("id"), o.getString("a"), o.getString("w")));
            }
        } catch (Exception ignored) {
            accounts.clear(); webs.clear(); links.clear();
        }
        // Sambungan yang akun atau webnya sudah hilang tidak dipertahankan.
        links.removeIf(l -> account(l.accountId) == null || web(l.webId) == null);

        if (!prefs.getBoolean("seeded", false)) {
            // Preset awal cuma dua: Gemini dan ChatGPT.
            if (webs.isEmpty()) {
                webs.add(new Web(newId(), "Gemini", "https://gemini.google.com"));
                webs.add(new Web(newId(), "ChatGPT", "https://chatgpt.com"));
            }
            prefs.edit().putBoolean("seeded", true).apply();
            save();
        }
    }

    public void save() {
        try {
            JSONArray a = new JSONArray(), w = new JSONArray(), l = new JSONArray();
            for (Account x : accounts) a.put(new JSONObject().put("id", x.id).put("label", x.label));
            for (Web x : webs) w.put(new JSONObject().put("id", x.id).put("name", x.name).put("url", x.url));
            for (Link x : links) l.put(new JSONObject().put("id", x.id).put("a", x.accountId).put("w", x.webId));
            prefs.edit().putString("accounts", a.toString())
                .putString("webs", w.toString())
                .putString("links", l.toString()).apply();
        } catch (Exception ignored) {}
    }

    public static String newId() {
        return Long.toString(System.currentTimeMillis(), 36)
            + Integer.toString((int) (Math.random() * 46656), 36);
    }

    public Account account(String id) {
        for (Account a : accounts) if (a.id.equals(id)) return a;
        return null;
    }

    public Web web(String id) {
        for (Web w : webs) if (w.id.equals(id)) return w;
        return null;
    }

    public Link link(String id) {
        for (Link l : links) if (l.id.equals(id)) return l;
        return null;
    }

    public Link linkBetween(String accountId, String webId) {
        for (Link l : links)
            if (l.accountId.equals(accountId) && l.webId.equals(webId)) return l;
        return null;
    }

    public List<Link> linksOf(String accountId) {
        List<Link> out = new ArrayList<>();
        for (Link l : links) if (l.accountId.equals(accountId)) out.add(l);
        return out;
    }

    public List<Link> linksTo(String webId) {
        List<Link> out = new ArrayList<>();
        for (Link l : links) if (l.webId.equals(webId)) out.add(l);
        return out;
    }

    /** Cadangan label, web, dan kabel saja. Tidak ada cookie atau sesi di dalamnya. */
    public String exportJson() {
        try {
            JSONObject o = new JSONObject();
            o.put("aplikasi", "Node Chat");
            o.put("accounts", new JSONArray(prefs.getString("accounts", "[]")));
            o.put("webs", new JSONArray(prefs.getString("webs", "[]")));
            o.put("links", new JSONArray(prefs.getString("links", "[]")));
            return o.toString(2);
        } catch (Exception e) { return "{}"; }
    }

    public Web webByUrl(String url) {
        for (Web w : webs) if (w.url.equals(url)) return w;
        return null;
    }
}
