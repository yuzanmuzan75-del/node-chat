package com.muse.nodechat;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import java.util.ArrayList;
import java.util.List;

/**
 * Kanvas node kabel.
 *
 * Kolom kiri node akun, kolom kanan node web, kabel melengkung di tengah.
 * Cara pakainya sengaja ketuk-ketuk, bukan seret: ketuk node akun sampai
 * menyala, lalu ketuk node web untuk menyambung. Ketuk lagi pasangan yang
 * sama untuk memutus kabelnya. Tekan lama node untuk menu ubah/hapus.
 * Seret kabel di layar HP itu gampang meleset dan bentrok dengan gulir,
 * jadi tidak dipakai.
 */
public class NodeView extends View {
    public interface Listener {
        void onToggleLink(Store.Account a, Store.Web w);
        void onAccountMenu(Store.Account a);
        void onWebMenu(Store.Web w);
        void onSelectionChanged();
    }

    private final Store store;
    private final Listener listener;
    private String selectedAccountId = null;

    private final Paint card = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cable = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint title = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint small = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint head = new TextPaint(Paint.ANTI_ALIAS_FLAG);

    // Kotak node hasil gambar terakhir, dipakai untuk ketukan.
    private final List<RectF> accountRects = new ArrayList<>();
    private final List<RectF> webRects = new ArrayList<>();

    public NodeView(Context c, Store store, Listener listener) {
        super(c);
        this.store = store;
        this.listener = listener;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(dp(1.5f));
        cable.setStyle(Paint.Style.STROKE);
        cable.setStrokeWidth(dp(2.5f));
        cable.setStrokeCap(Paint.Cap.ROUND);
        title.setColor(MainActivity.TEXT);
        title.setTextSize(dp(14));
        title.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        small.setColor(MainActivity.MUTED);
        small.setTextSize(dp(11));
        head.setColor(MainActivity.MUTED);
        head.setTextSize(dp(11));
        head.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        head.setLetterSpacing(0.12f);
        setClickable(true);
        setLongClickable(true);
    }

    public String selectedAccountId() { return selectedAccountId; }

    public void clearSelection() { selectedAccountId = null; invalidate(); }

    public void refresh() {
        if (selectedAccountId != null && store.account(selectedAccountId) == null)
            selectedAccountId = null;
        requestLayout();
        invalidate();
    }

    // ---------- ukuran ----------
    private float nodeH() { return dp(62); }
    private float gap() { return dp(14); }
    private float top() { return dp(30); }

    @Override protected void onMeasure(int wSpec, int hSpec) {
        int rows = Math.max(1, Math.max(store.accounts.size(), store.webs.size()));
        int h = (int) (top() + rows * nodeH() + (rows - 1) * gap() + dp(18));
        setMeasuredDimension(MeasureSpec.getSize(wSpec), h);
    }

    private RectF accountRect(int i, float w) {
        float x = dp(16), cw = w * 0.38f;
        float y = top() + i * (nodeH() + gap());
        return new RectF(x, y, x + cw, y + nodeH());
    }

    private RectF webRect(int i, float w) {
        float cw = w * 0.38f, x = w - dp(16) - cw;
        float y = top() + i * (nodeH() + gap());
        return new RectF(x, y, x + cw, y + nodeH());
    }

    // ---------- gambar ----------
    @Override protected void onDraw(Canvas cv) {
        float w = getWidth();
        accountRects.clear();
        webRects.clear();
        for (int i = 0; i < store.accounts.size(); i++) accountRects.add(accountRect(i, w));
        for (int i = 0; i < store.webs.size(); i++) webRects.add(webRect(i, w));

        head.setTextAlign(Paint.Align.LEFT);
        cv.drawText("AKUN", dp(18), dp(19), head);
        head.setTextAlign(Paint.Align.RIGHT);
        cv.drawText("WEB", w - dp(18), dp(19), head);
        head.setTextAlign(Paint.Align.LEFT);

        // Kabel dulu, supaya kartunya menimpa ujung kabel.
        for (Store.Link l : store.links) {
            int ai = indexOfAccount(l.accountId), wi = indexOfWeb(l.webId);
            if (ai < 0 || wi < 0) continue;
            RectF a = accountRects.get(ai), b = webRects.get(wi);
            float x1 = a.right, y1 = a.centerY(), x2 = b.left, y2 = b.centerY();
            float mid = (x1 + x2) / 2f;
            Path p = new Path();
            p.moveTo(x1, y1);
            p.cubicTo(mid, y1, mid, y2, x2, y2);
            boolean lit = l.accountId.equals(selectedAccountId);
            cable.setColor(lit ? MainActivity.GOLD : MainActivity.TEAL);
            cable.setAlpha(selectedAccountId == null || lit ? 255 : 70);
            cable.setStrokeWidth(dp(lit ? 3.5f : 2.5f));
            cv.drawPath(p, cable);
        }
        cable.setAlpha(255);

        if (store.accounts.isEmpty())
            emptyBox(cv, accountRect(0, w), "Belum ada akun", "ketuk + Akun di bawah");
        if (store.webs.isEmpty())
            emptyBox(cv, webRect(0, w), "Belum ada web", "ketuk + Web di bawah");

        for (int i = 0; i < store.accounts.size(); i++) {
            Store.Account a = store.accounts.get(i);
            int n = store.linksOf(a.id).size();
            boolean sel = a.id.equals(selectedAccountId);
            node(cv, accountRects.get(i), a.label,
                sel ? "sekarang ketuk webnya" : (n == 0 ? "belum tersambung" : n + " sambungan"),
                sel ? MainActivity.GOLD : MainActivity.TEAL, sel, true, n > 0);
        }
        for (int i = 0; i < store.webs.size(); i++) {
            Store.Web wb = store.webs.get(i);
            int n = store.linksTo(wb.id).size();
            boolean linkedToSel = selectedAccountId != null
                && store.linkBetween(selectedAccountId, wb.id) != null;
            node(cv, webRects.get(i), wb.name,
                linkedToSel ? "ketuk untuk memutus" : hostOf(wb.url),
                linkedToSel ? MainActivity.GOLD : MainActivity.TEAL, linkedToSel, false, n > 0);
        }
    }

    private void node(Canvas cv, RectF r, String name, String sub,
                      int accent, boolean lit, boolean left, boolean connected) {
        card.setColor(lit ? MainActivity.CARD2 : MainActivity.CARD);
        cv.drawRoundRect(r, dp(16), dp(16), card);
        stroke.setColor(lit ? accent : MainActivity.LINE);
        stroke.setStrokeWidth(dp(lit ? 2f : 1.2f));
        cv.drawRoundRect(r, dp(16), dp(16), stroke);

        // Soket di sisi yang menghadap tengah.
        float sx = left ? r.right : r.left;
        dot.setColor(MainActivity.BG);
        cv.drawCircle(sx, r.centerY(), dp(7), dot);
        dot.setColor(connected || lit ? accent : MainActivity.LINE);
        cv.drawCircle(sx, r.centerY(), dp(4.5f), dot);

        float pad = dp(13);
        float textW = r.width() - pad * 2 - dp(4);
        title.setTextAlign(Paint.Align.LEFT);
        small.setTextAlign(Paint.Align.LEFT);
        cv.drawText(ellipsize(name, title, textW), r.left + pad, r.centerY() - dp(2), title);
        small.setColor(lit ? accent : MainActivity.MUTED);
        cv.drawText(ellipsize(sub, small, textW), r.left + pad, r.centerY() + dp(16), small);
        small.setColor(MainActivity.MUTED);
    }

    private void emptyBox(Canvas cv, RectF r, String name, String sub) {
        stroke.setColor(MainActivity.LINE);
        stroke.setStrokeWidth(dp(1.2f));
        cv.drawRoundRect(r, dp(16), dp(16), stroke);
        float pad = dp(13);
        title.setColor(MainActivity.MUTED);
        cv.drawText(ellipsize(name, title, r.width() - pad * 2), r.left + pad, r.centerY() - dp(2), title);
        title.setColor(MainActivity.TEXT);
        cv.drawText(ellipsize(sub, small, r.width() - pad * 2), r.left + pad, r.centerY() + dp(16), small);
    }

    private String ellipsize(String s, TextPaint p, float w) {
        if (s == null) return "";
        return TextUtils.ellipsize(s, p, Math.max(dp(20), w), TextUtils.TruncateAt.END).toString();
    }

    private String hostOf(String url) {
        String s = url.replace("https://", "");
        int i = s.indexOf('/');
        return i > 0 ? s.substring(0, i) : s;
    }

    private int indexOfAccount(String id) {
        for (int i = 0; i < store.accounts.size(); i++)
            if (store.accounts.get(i).id.equals(id)) return i;
        return -1;
    }

    private int indexOfWeb(String id) {
        for (int i = 0; i < store.webs.size(); i++)
            if (store.webs.get(i).id.equals(id)) return i;
        return -1;
    }

    // ---------- ketukan ----------
    private float downX, downY;
    private long downAt;
    private boolean longFired;

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX(); downY = e.getY();
                downAt = e.getEventTime();
                longFired = false;
                if (hit(e.getX(), e.getY()) != null) {
                    // Tahan gulir hanya bila jari memang di atas node.
                    getParent().requestDisallowInterceptTouchEvent(true);
                    postDelayed(longPress, ViewConfiguration.getLongPressTimeout());
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                if (Math.hypot(e.getX() - downX, e.getY() - downY) > dp(12)) {
                    removeCallbacks(longPress);
                    getParent().requestDisallowInterceptTouchEvent(false);
                }
                return true;
            case MotionEvent.ACTION_UP:
                removeCallbacks(longPress);
                getParent().requestDisallowInterceptTouchEvent(false);
                if (!longFired
                        && Math.hypot(e.getX() - downX, e.getY() - downY) <= dp(12)
                        && e.getEventTime() - downAt < 700) {
                    tap(e.getX(), e.getY());
                    performClick();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(longPress);
                getParent().requestDisallowInterceptTouchEvent(false);
                return true;
        }
        return super.onTouchEvent(e);
    }

    @Override public boolean performClick() { return super.performClick(); }

    private final Runnable longPress = () -> {
        Object h = hit(downX, downY);
        if (h == null) return;
        longFired = true;
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        if (h instanceof Store.Account) listener.onAccountMenu((Store.Account) h);
        else listener.onWebMenu((Store.Web) h);
    };

    /** Node di titik ini, dengan toleransi jari sedikit lebih lebar dari kartunya. */
    private Object hit(float x, float y) {
        float t = dp(6);
        for (int i = 0; i < accountRects.size() && i < store.accounts.size(); i++) {
            RectF r = accountRects.get(i);
            if (x >= r.left - t && x <= r.right + t && y >= r.top - t && y <= r.bottom + t)
                return store.accounts.get(i);
        }
        for (int i = 0; i < webRects.size() && i < store.webs.size(); i++) {
            RectF r = webRects.get(i);
            if (x >= r.left - t && x <= r.right + t && y >= r.top - t && y <= r.bottom + t)
                return store.webs.get(i);
        }
        return null;
    }

    private void tap(float x, float y) {
        Object h = hit(x, y);
        if (h instanceof Store.Account) {
            Store.Account a = (Store.Account) h;
            selectedAccountId = a.id.equals(selectedAccountId) ? null : a.id;
            invalidate();
            listener.onSelectionChanged();
        } else if (h instanceof Store.Web) {
            Store.Web w = (Store.Web) h;
            Store.Account a = selectedAccountId == null ? null : store.account(selectedAccountId);
            if (a == null) {
                listener.onWebMenu(w);   // belum pilih akun: tampilkan info webnya
            } else {
                listener.onToggleLink(a, w);
            }
        } else if (selectedAccountId != null) {
            selectedAccountId = null;    // ketuk ruang kosong membatalkan pilihan
            invalidate();
            listener.onSelectionChanged();
        }
    }

    private float dp(float v) { return v * getResources().getDisplayMetrics().density; }
}
