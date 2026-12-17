package com.muse.nodechat;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Message;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.webkit.Profile;
import androidx.webkit.ProfileStore;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Tab chat, maksimal tiga di versi uji coba ini.
 *
 * Tiap kabel punya profil AndroidX WebKit sendiri, dipasang sebelum halaman
 * apa pun dimuat, jadi cookie dan storage-nya benar-benar terpisah. Login
 * pertama dilakukan manual di halaman asli webnya; sesudah itu sesinya
 * tersimpan di profil tersebut. Aplikasi tidak mengisi login, tidak
 * menyuntikkan skrip ke halaman login, dan tidak mengirim prompt sendiri.
 *
 * Supaya Galaxy A50 tidak dipaksa menahan tiga WebView sekaligus, cuma tab
 * aktif yang WebView-nya hidup. Pindah tab menghancurkan WebView lama dan
 * membuat yang baru, jadi halamannya boleh memuat ulang; profil sesinya
 * tetap, dan alamat terakhir tiap tab diingat selama layar ini terbuka.
 */
public class TabsActivity extends Activity {
    private static final int REQ_FILE = 42;

    private Store store;
    private final List<Store.Link> tabs = new ArrayList<>();
    private final Map<String, String> lastUrl = new HashMap<>();
    private int active = 0;

    private LinearLayout tabBar;
    private TextView subtitle;
    private ProgressBar progress;
    private FrameLayout stage;
    private WebView web;
    private ValueCallback<Uri[]> fileCallback;

    public static boolean profileSupported() {
        try { return WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE); }
        catch (Throwable t) { return false; }
    }

    public static void deleteProfile(String profileName) {
        if (!profileSupported()) return;
        try { ProfileStore.getInstance().deleteProfile(profileName); }
        catch (Throwable ignored) {}
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        store = new Store(this);
        ArrayList<String> ids = getIntent().getStringArrayListExtra("links");
        if (ids != null)
            for (String id : ids) {
                Store.Link l = store.link(id);
                if (l != null && tabs.size() < MainActivity.MAX_TABS) tabs.add(l);
            }
        if (tabs.isEmpty()) { finish(); return; }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(MainActivity.BG);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(6), dp(6), dp(6), 0);
        Button back = iconButton("‹", "Kembali ke kanvas");
        back.setOnClickListener(v -> finish());
        bar.addView(back);
        tabBar = new LinearLayout(this);
        tabBar.setOrientation(LinearLayout.HORIZONTAL);
        bar.addView(tabBar, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(bar);

        LinearLayout tools = new LinearLayout(this);
        tools.setOrientation(LinearLayout.HORIZONTAL);
        tools.setGravity(Gravity.CENTER_VERTICAL);
        tools.setPadding(dp(14), dp(2), dp(6), dp(4));
        subtitle = new TextView(this);
        subtitle.setTextColor(MainActivity.MUTED);
        subtitle.setTextSize(12);
        subtitle.setSingleLine(true);
        subtitle.setEllipsize(TextUtils.TruncateAt.END);
        tools.addView(subtitle, new LinearLayout.LayoutParams(0, -2, 1));
        Button copy = iconButton("⧉", "Salin email akun ini");
        copy.setOnClickListener(v -> copyLabel());
        tools.addView(copy);
        Button refresh = iconButton("↻", "Muat ulang");
        refresh.setOnClickListener(v -> { if (web != null) web.reload(); });
        tools.addView(refresh);
        Button close = iconButton("✕", "Tutup tab ini");
        close.setOnClickListener(v -> closeActive());
        tools.addView(close);
        root.addView(tools);

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        root.addView(progress, new LinearLayout.LayoutParams(-1, dp(3)));

        stage = new FrameLayout(this);
        root.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        show(0);
    }

    // ---------- tab ----------
    private void renderTabs() {
        tabBar.removeAllViews();
        for (int i = 0; i < tabs.size(); i++) {
            final int index = i;
            Store.Link l = tabs.get(i);
            Button b = new Button(this);
            b.setText(store.web(l.webId).name);
            b.setAllCaps(false);
            b.setSingleLine(true);
            b.setEllipsize(TextUtils.TruncateAt.END);
            b.setTextSize(13);
            b.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            b.setTextColor(i == active ? Color.parseColor("#04201C") : MainActivity.MUTED);
            b.setBackground(MainActivity.round(i == active ? MainActivity.TEAL : MainActivity.CARD, 12));
            b.setPadding(dp(8), 0, dp(8), 0);
            b.setOnClickListener(v -> { if (index != active) show(index); });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(42), 1);
            p.setMargins(dp(3), 0, dp(3), 0);
            tabBar.addView(b, p);
        }
        Store.Link l = tabs.get(active);
        subtitle.setText(store.web(l.webId).name + "  ·  " + store.account(l.accountId).label);
    }

    /** Tidurkan tab lama, lalu bangun WebView tab tujuan dengan profilnya sendiri. */
    private void show(int index) {
        rememberUrl();
        destroyWeb();
        active = Math.max(0, Math.min(index, tabs.size() - 1));
        renderTabs();

        Store.Link link = tabs.get(active);
        Store.Web site = store.web(link.webId);
        web = new WebView(this);

        if (profileSupported()) {
            try {
                Profile profile = ProfileStore.getInstance().getOrCreateProfile(link.profile());
                WebViewCompat.setProfile(web, profile.getName());
                CookieManager cm = profile.getCookieManager();
                cm.setAcceptCookie(true);
                cm.setAcceptThirdPartyCookies(web, true);
            } catch (Throwable ignored) {}
        } else {
            CookieManager cm = CookieManager.getInstance();
            cm.setAcceptCookie(true);
            cm.setAcceptThirdPartyCookies(web, true);
        }

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setSupportMultipleWindows(true);
        s.setJavaScriptCanOpenWindowsAutomatically(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        // Penanda "; wv" dilepas supaya situs tidak langsung menolak WebView.
        // Itu mengurangi penolakan, bukan menjamin lolos.
        String ua = s.getUserAgentString();
        if (ua != null) s.setUserAgentString(ua.replace("; wv", ""));

        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
                String u = req.getUrl().toString();
                if (u.startsWith("https://") || u.startsWith("http://")) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u))); }
                catch (Exception ignored) {}
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onProgressChanged(WebView v, int p) {
                progress.setProgress(p);
                progress.setVisibility(p >= 100 ? View.GONE : View.VISIBLE);
            }
            @Override public boolean onCreateWindow(WebView v, boolean dialog,
                    boolean userGesture, Message resultMsg) {
                // Popup dibuka di tab yang sama, jadi profilnya tidak berpindah.
                WebView temp = new WebView(TabsActivity.this);
                temp.setWebViewClient(new WebViewClient() {
                    @Override public boolean shouldOverrideUrlLoading(WebView tv, WebResourceRequest req) {
                        if (web != null) web.loadUrl(req.getUrl().toString());
                        return true;
                    }
                });
                ((WebView.WebViewTransport) resultMsg.obj).setWebView(temp);
                resultMsg.sendToTarget();
                return true;
            }
            @Override public boolean onShowFileChooser(WebView v,
                    ValueCallback<Uri[]> callback, FileChooserParams params) {
                fileCallback = callback;
                try {
                    startActivityForResult(params.createIntent(), REQ_FILE);
                    return true;
                } catch (Exception e) {
                    fileCallback = null;
                    return false;
                }
            }
        });
        web.setDownloadListener((u, ua2, cd, mime, len) -> {
            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u))); }
            catch (Exception ignored) {}
        });

        stage.addView(web, new FrameLayout.LayoutParams(-1, -1));
        String resume = lastUrl.get(link.id);
        web.loadUrl(resume != null ? resume : site.url);
    }

    private void rememberUrl() {
        if (web == null || tabs.isEmpty() || active >= tabs.size()) return;
        String u = web.getUrl();
        // Alamat login sesaat tidak diingat; tab lebih baik kembali ke beranda webnya.
        if (u != null && u.startsWith("https://") && !u.contains("accounts.google.com"))
            lastUrl.put(tabs.get(active).id, u);
    }

    private void destroyWeb() {
        if (web == null) return;
        web.stopLoading();
        ViewGroup parent = (ViewGroup) web.getParent();
        if (parent != null) parent.removeView(web);
        web.removeAllViews();
        web.destroy();
        web = null;
        progress.setVisibility(View.GONE);
    }

    private void closeActive() {
        if (tabs.size() <= 1) { finish(); return; }
        lastUrl.remove(tabs.get(active).id);
        tabs.remove(active);
        destroyWeb();
        active = Math.min(active, tabs.size() - 1);
        show(active);
    }

    private void copyLabel() {
        String label = store.account(tabs.get(active).accountId).label;
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("akun", label));
        Toast.makeText(this, "Tersalin: " + label, Toast.LENGTH_SHORT).show();
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_FILE && fileCallback != null) {
            fileCallback.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res, data));
            fileCallback = null;
        }
    }

    @Override public void onBackPressed() {
        if (web != null && web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    @Override protected void onPause() {
        super.onPause();
        if (web != null) web.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        if (web != null) web.onResume();
    }

    @Override protected void onDestroy() {
        destroyWeb();
        super.onDestroy();
    }

    private Button iconButton(String glyph, String description) {
        Button b = new Button(this);
        b.setText(glyph);
        b.setContentDescription(description);
        b.setTextSize(18);
        b.setTextColor(MainActivity.TEXT);
        b.setBackgroundColor(Color.TRANSPARENT);
        b.setMinWidth(dp(44));
        b.setMinimumWidth(dp(44));
        b.setPadding(0, 0, 0, 0);
        return b;
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
