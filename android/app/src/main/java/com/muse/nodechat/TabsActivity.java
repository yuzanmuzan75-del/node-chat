package com.muse.nodechat;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentCallbacks2;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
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
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.webkit.Profile;
import androidx.webkit.ProfileStore;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import java.util.ArrayList;
import java.util.List;

/**
 * Layar sekat: sampai lima panel login dalam SATU halaman.
 *
 * Panel bertumpuk dan halamannya bisa digulir, jadi kelimanya benar-benar
 * ada bersamaan, bukan tab yang saling menyembunyikan. Ketuk Fokus untuk
 * memperbesar satu panel saat login atau mengetik, lalu Sekat untuk kembali.
 *
 * Tiap kabel punya profil AndroidX WebKit sendiri, dipasang sebelum halaman
 * apa pun dimuat. Login pertama manual di halaman asli webnya; sesudah itu
 * sesinya tersimpan. Aplikasi tidak mengisi login, tidak menyuntikkan skrip
 * ke halaman login, dan tidak mengirim prompt sendiri.
 *
 * Perlindungan RAM untuk Galaxy A50: panel dimuat berurutan satu-satu,
 * panel yang tidak dipakai bisa ditidurkan manual, dan bila Android memberi
 * sinyal memori sesak, panel selain yang sedang difokuskan ditidurkan
 * otomatis. Menidurkan hanya menghancurkan WebView; profil sesinya tetap.
 */
public class TabsActivity extends Activity {
    private static final int REQ_FILE = 42;

    private static class Panel {
        Store.Link link;
        LinearLayout box;
        FrameLayout stage;
        ProgressBar progress;
        TextView state;
        Button focusBtn, sleepBtn;
        WebView web;
        String lastUrl;
        boolean loaded;
    }

    private Store store;
    private final List<Panel> panels = new ArrayList<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private ScrollView scroll;
    private LinearLayout column;
    private FrameLayout focusStage;
    private TextView topTitle;
    private int focused = -1;
    private int queue = 0;
    private ValueCallback<Uri[]> fileCallback;

    public static boolean profileSupported() {
        try { return WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE); }
        catch (Throwable t) { return false; }
    }

    public static void deleteProfile(String name) {
        if (!profileSupported()) return;
        try { ProfileStore.getInstance().deleteProfile(name); } catch (Throwable ignored) {}
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        store = new Store(this);
        List<Store.Link> links = new ArrayList<>();
        ArrayList<String> ids = getIntent().getStringArrayListExtra("links");
        if (ids != null) for (String id : ids) {
            Store.Link l = store.link(id);
            if (l != null && links.size() < MainActivity.MAX_TABS) links.add(l);
        }
        if (links.isEmpty()) { finish(); return; }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(MainActivity.BG);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(6), dp(6), dp(10), dp(4));
        Button back = iconButton("‹", "Kembali ke kanvas");
        back.setOnClickListener(v -> { if (focused >= 0) unfocus(); else finish(); });
        bar.addView(back);
        topTitle = new TextView(this);
        topTitle.setTextColor(MainActivity.TEXT);
        topTitle.setTextSize(16);
        topTitle.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        topTitle.setSingleLine(true);
        topTitle.setEllipsize(TextUtils.TruncateAt.END);
        bar.addView(topTitle, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(bar);

        FrameLayout body = new FrameLayout(this);
        scroll = new ScrollView(this);
        column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(10), dp(4), dp(10), dp(16));
        scroll.addView(column, new ScrollView.LayoutParams(-1, -2));
        body.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        focusStage = new FrameLayout(this);
        focusStage.setVisibility(View.GONE);
        body.addView(focusStage, new FrameLayout.LayoutParams(-1, -1));
        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);

        for (Store.Link l : links) panels.add(makePanel(l));
        for (Panel p : panels) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = dp(12);
            column.addView(p.box, lp);
        }
        updateTitle();
        loadNext();   // berurutan, bukan lima WebView menyerbu RAM bersamaan
    }

    private void updateTitle() {
        if (focused >= 0) {
            Panel p = panels.get(focused);
            topTitle.setText(store.web(p.link.webId).name + "  ·  "
                + store.account(p.link.accountId).label);
        } else {
            int alive = 0;
            for (Panel p : panels) if (p.web != null) alive++;
            topTitle.setText(panels.size() + " panel sekat  ·  " + alive + " hidup");
        }
    }

    // ---------- panel ----------
    private Panel makePanel(Store.Link link) {
        Panel p = new Panel();
        p.link = link;
        Store.Web site = store.web(link.webId);
        Store.Account acc = store.account(link.accountId);

        p.box = new LinearLayout(this);
        p.box.setOrientation(LinearLayout.VERTICAL);
        p.box.setBackground(MainActivity.round(MainActivity.CARD, 16));
        p.box.setPadding(dp(6), dp(6), dp(6), dp(6));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(8), dp(2), 0, dp(4));

        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        TextView name = new TextView(this);
        name.setText(site.name);
        name.setTextColor(MainActivity.TEXT);
        name.setTextSize(15);
        name.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        names.addView(name);
        TextView who = new TextView(this);
        who.setText(acc.label);
        who.setTextColor(MainActivity.MUTED);
        who.setTextSize(12);
        who.setSingleLine(true);
        who.setEllipsize(TextUtils.TruncateAt.END);
        names.addView(who);
        names.setOnClickListener(v -> toggleFocus(p));
        head.addView(names, new LinearLayout.LayoutParams(0, -2, 1));

        p.state = new TextView(this);
        p.state.setTextColor(MainActivity.TEAL);
        p.state.setTextSize(11);
        p.state.setText("antre");
        head.addView(p.state);

        Button copy = iconButton("⧉", "Salin email");
        copy.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("akun", acc.label));
            toast("Tersalin: " + acc.label);
        });
        head.addView(copy);
        Button refresh = iconButton("↻", "Muat ulang panel");
        refresh.setOnClickListener(v -> { if (p.web != null) p.web.reload(); else wake(p); });
        head.addView(refresh);
        p.sleepBtn = iconButton("☾", "Tidurkan atau bangunkan panel");
        p.sleepBtn.setOnClickListener(v -> { if (p.web != null) sleep(p, true); else wake(p); });
        head.addView(p.sleepBtn);
        Button cache = iconButton("🧹", "Bersihkan cache, sesi login tetap");
        cache.setTextSize(14);
        cache.setOnClickListener(v -> {
            long before = AppUtil.cacheBytes(this);
            AppUtil.clearCache(this);
            toast("Cache dibersihkan (tadi " + AppUtil.human(before)
                + "). Sesi login tetap, dan cache ini memang untuk semua panel.");
        });
        head.addView(cache);
        p.focusBtn = iconButton("⛶", "Fokus panel ini");
        p.focusBtn.setOnClickListener(v -> toggleFocus(p));
        head.addView(p.focusBtn);
        p.box.addView(head);

        p.progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        p.progress.setMax(100);
        p.progress.setVisibility(View.GONE);
        p.box.addView(p.progress, new LinearLayout.LayoutParams(-1, dp(3)));

        p.stage = new FrameLayout(this);
        p.stage.setBackground(MainActivity.round(Color.WHITE, 12));
        p.box.addView(p.stage, new LinearLayout.LayoutParams(-1, dp(400)));
        placeholder(p, "Menunggu giliran muat…");
        return p;
    }

    private void placeholder(Panel p, String text) {
        p.stage.removeAllViews();
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(MainActivity.MUTED);
        t.setTextSize(13);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(20), dp(20), dp(20), dp(20));
        p.stage.setBackground(MainActivity.round(MainActivity.BG, 12));
        p.stage.addView(t, new FrameLayout.LayoutParams(-1, -1));
    }

    private void loadNext() {
        while (queue < panels.size() && panels.get(queue).loaded) queue++;
        if (queue >= panels.size()) { updateTitle(); return; }
        Panel p = panels.get(queue++);
        wake(p);
        // Panel berikutnya menunggu panel ini selesai, dengan batas waktu
        // supaya satu web yang lambat tidak menyandera sisanya.
        handler.postDelayed(this::loadNext, 7000);
    }

    private void wake(Panel p) {
        if (p.web != null) return;
        p.loaded = true;
        p.state.setText("memuat");
        p.sleepBtn.setText("☾");
        p.stage.removeAllViews();
        p.stage.setBackground(MainActivity.round(Color.WHITE, 12));

        WebView web = new WebView(this);
        p.web = web;
        if (profileSupported()) {
            try {
                Profile profile = ProfileStore.getInstance().getOrCreateProfile(p.link.profile());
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
            @Override public void onPageFinished(WebView v, String u) {
                if (u != null && u.startsWith("https://") && !u.contains("accounts.google.com"))
                    p.lastUrl = u;
                p.state.setText("hidup");
                handler.removeCallbacksAndMessages(null);
                loadNext();
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onProgressChanged(WebView v, int n) {
                p.progress.setProgress(n);
                p.progress.setVisibility(n >= 100 ? View.GONE : View.VISIBLE);
            }
            @Override public boolean onCreateWindow(WebView v, boolean dialog,
                    boolean userGesture, Message resultMsg) {
                WebView temp = new WebView(TabsActivity.this);
                temp.setWebViewClient(new WebViewClient() {
                    @Override public boolean shouldOverrideUrlLoading(WebView tv, WebResourceRequest req) {
                        if (p.web != null) p.web.loadUrl(req.getUrl().toString());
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
                try { startActivityForResult(params.createIntent(), REQ_FILE); return true; }
                catch (Exception e) { fileCallback = null; return false; }
            }
        });
        web.setDownloadListener((u, a, cd, mime, len) -> {
            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u))); }
            catch (Exception ignored) {}
        });
        // Sentuhan di dalam panel menggulir webnya; halaman sekat digulir
        // dari header dan sela antar panel.
        web.setOnTouchListener((v, e) -> {
            v.getParent().requestDisallowInterceptTouchEvent(focused < 0);
            return false;
        });

        p.stage.addView(web, new FrameLayout.LayoutParams(-1, -1));
        web.loadUrl(p.lastUrl != null ? p.lastUrl : store.web(p.link.webId).url);
        updateTitle();
    }

    private void sleep(Panel p, boolean announce) {
        if (p.web == null) return;
        String u = p.web.getUrl();
        if (u != null && u.startsWith("https://") && !u.contains("accounts.google.com")) p.lastUrl = u;
        p.web.stopLoading();
        ViewGroup parent = (ViewGroup) p.web.getParent();
        if (parent != null) parent.removeView(p.web);
        p.web.removeAllViews();
        p.web.destroy();
        p.web = null;
        p.progress.setVisibility(View.GONE);
        p.state.setText("tidur");
        p.sleepBtn.setText("▶");
        placeholder(p, "Panel ditidurkan supaya RAM lega.\nSesinya tetap tersimpan.\n\nKetuk ▶ di header untuk membangunkan.");
        if (announce) toast(store.web(p.link.webId).name + " ditidurkan, sesinya aman.");
        updateTitle();
    }

    // ---------- fokus ----------
    private void toggleFocus(Panel p) {
        int i = panels.indexOf(p);
        if (focused == i) unfocus();
        else {
            if (focused >= 0) unfocus();
            focused = i;
            column.removeView(p.box);
            p.stage.setLayoutParams(new LinearLayout.LayoutParams(-1, 0, 1));
            focusStage.addView(p.box, new FrameLayout.LayoutParams(-1, -1));
            focusStage.setVisibility(View.VISIBLE);
            scroll.setVisibility(View.GONE);
            p.focusBtn.setText("▦");
            if (p.web == null) wake(p);
            updateTitle();
        }
    }

    private void unfocus() {
        if (focused < 0) return;
        Panel p = panels.get(focused);
        focused = -1;
        focusStage.removeView(p.box);
        focusStage.setVisibility(View.GONE);
        scroll.setVisibility(View.VISIBLE);
        p.stage.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(400)));
        p.focusBtn.setText("⛶");
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(12);
        column.addView(p.box, panels.indexOf(p), lp);
        updateTitle();
    }

    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level < ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) return;
        int slept = 0;
        for (int i = 0; i < panels.size(); i++) {
            if (i == focused || (focused < 0 && i == 0)) continue;
            if (panels.get(i).web != null) { sleep(panels.get(i), false); slept++; }
        }
        if (slept > 0) toast("RAM sesak, " + slept + " panel ditidurkan. Sesinya tetap aman.");
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_FILE && fileCallback != null) {
            fileCallback.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res, data));
            fileCallback = null;
        }
    }

    @Override public void onBackPressed() {
        if (focused >= 0) {
            Panel p = panels.get(focused);
            if (p.web != null && p.web.canGoBack()) p.web.goBack();
            else unfocus();
        } else super.onBackPressed();
    }

    @Override protected void onPause() {
        super.onPause();
        for (Panel p : panels) if (p.web != null) p.web.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        for (Panel p : panels) if (p.web != null) p.web.onResume();
    }

    @Override protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        for (Panel p : panels) if (p.web != null) { p.web.stopLoading(); p.web.destroy(); p.web = null; }
        super.onDestroy();
    }

    private Button iconButton(String glyph, String description) {
        Button b = new Button(this);
        b.setText(glyph);
        b.setContentDescription(description);
        b.setTextSize(17);
        b.setTextColor(MainActivity.TEXT);
        b.setBackgroundColor(Color.TRANSPARENT);
        b.setMinWidth(dp(42));
        b.setMinimumWidth(dp(42));
        b.setPadding(0, 0, 0, 0);
        return b;
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
