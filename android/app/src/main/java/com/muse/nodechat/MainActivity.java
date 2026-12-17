package com.muse.nodechat;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * Node Chat v1.0 — sampai lima panel sekat.
 *
 * Node akun di kiri, node web di kanan, kabel di antaranya. Tiap kabel
 * adalah satu profil WebView sendiri, jadi login manual pertama di halaman
 * asli webnya tersimpan dan bukaan berikutnya langsung masuk. Itulah yang
 * dimaksud "auto login" di sini: sesi tersimpan, bukan aplikasi mengisi
 * password atau OTP. Password dan OTP memang tidak pernah diminta,
 * disimpan, atau diisikan oleh aplikasi ini.
 */
public class MainActivity extends Activity implements NodeView.Listener {
    static final int BG = Color.parseColor("#0B1220");
    static final int CARD = Color.parseColor("#16233C");
    static final int CARD2 = Color.parseColor("#1F3157");
    static final int LINE = Color.parseColor("#2A3B5E");
    static final int TEAL = Color.parseColor("#14B8A6");
    static final int TEXT = Color.parseColor("#F1F5F9");
    static final int MUTED = Color.parseColor("#94A3B8");
    static final int GOLD = Color.parseColor("#FBBF24");

    /** Sekalian full: sampai lima panel dalam satu halaman bersekat. */
    static final int MAX_TABS = 5;

    private Store store;
    private NodeView nodes;
    private TextView hint;
    private Button openAll;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        store = new Store(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);

        TextView title = tv("Node Chat", 26, TEXT, true);
        title.setPadding(dp(18), dp(18), dp(18), 0);
        root.addView(title);
        TextView sub = tv("Sambungkan akun ke web chat-nya, lalu buka sampai lima login dalam satu halaman bersekat.",
            13, MUTED, false);
        sub.setPadding(dp(18), dp(2), dp(18), dp(8));
        root.addView(sub);

        if (!TabsActivity.profileSupported()) {
            TextView warn = tv("WebView di HP ini belum mendukung profil terpisah, jadi sesi "
                + "antar sambungan akan tercampur. Perbarui Android System WebView atau Chrome "
                + "di Play Store dulu, lalu buka lagi aplikasi ini.", 12, GOLD, false);
            warn.setPadding(dp(18), 0, dp(18), dp(8));
            root.addView(warn);
        }

        ScrollView scroll = new ScrollView(this);
        nodes = new NodeView(this, store, this);
        scroll.addView(nodes, new ScrollView.LayoutParams(-1, -2));
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        hint = tv("", 12, MUTED, false);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(dp(18), dp(6), dp(18), dp(8));
        root.addView(hint);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(dp(16), 0, dp(16), dp(8));
        Button addAccount = pill("+ Akun", false);
        addAccount.setOnClickListener(v -> accountDialog(null));
        Button addWeb = pill("+ Web", false);
        addWeb.setOnClickListener(v -> webDialog(null));
        Button help = pill("Pengaturan", false);
        help.setOnClickListener(v -> settingsDialog());
        row.addView(addAccount, weight());
        row.addView(gapView());
        row.addView(addWeb, weight());
        row.addView(gapView());
        row.addView(help, weight());
        root.addView(row);

        openAll = pill("BUKA LOGIN", true);
        openAll.setTextSize(16);
        openAll.setOnClickListener(v -> openAll());
        LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(-1, dp(54));
        op.setMargins(dp(16), 0, dp(16), dp(18));
        root.addView(openAll, op);

        setContentView(root);
        render();
    }

    @Override protected void onResume() {
        super.onResume();
        if (nodes != null) render();
    }

    private void render() {
        nodes.refresh();
        int n = store.links.size();
        openAll.setEnabled(n > 0);
        openAll.setAlpha(n > 0 ? 1f : 0.4f);
        openAll.setText(n == 0 ? "BUKA LOGIN"
            : "BUKA " + Math.min(n, MAX_TABS) + " LOGIN  ·  satu halaman bersekat");
        String sel = nodes.selectedAccountId();
        if (sel != null && store.account(sel) != null) {
            hint.setText("Akun " + store.account(sel).label
                + " dipilih. Ketuk web untuk menyambung, ketuk lagi untuk memutus.");
            hint.setTextColor(GOLD);
        } else if (store.accounts.isEmpty()) {
            hint.setText("Mulai dari + Akun. Isinya cuma label atau email, tanpa password.");
            hint.setTextColor(MUTED);
        } else if (n == 0) {
            hint.setText("Ketuk node akun, lalu ketuk node webnya. Kabelnya tergambar sendiri.");
            hint.setTextColor(MUTED);
        } else {
            hint.setText(n + " sambungan. Tekan lama node untuk mengubah atau menghapus.");
            hint.setTextColor(MUTED);
        }
    }

    // ---------- dari kanvas ----------
    @Override public void onSelectionChanged() { render(); }

    @Override public void onToggleLink(Store.Account a, Store.Web w) {
        Store.Link existing = store.linkBetween(a.id, w.id);
        if (existing == null) {
            store.links.add(new Store.Link(Store.newId(), a.id, w.id));
            store.save();
            toast(a.label + " tersambung ke " + w.name);
            render();
        } else {
            new AlertDialog.Builder(this)
                .setTitle("Putus kabel?")
                .setMessage(a.label + " — " + w.name + "\n\nSesi login sambungan ini ikut "
                    + "dihapus dari HP. Nanti kalau disambung lagi, kamu login manual sekali lagi.")
                .setNegativeButton("Batal", null)
                .setPositiveButton("Putus", (d, i) -> {
                    TabsActivity.deleteProfile(existing.profile());
                    store.links.remove(existing);
                    store.save();
                    render();
                }).show();
        }
    }

    @Override public void onAccountMenu(Store.Account a) {
        int n = store.linksOf(a.id).size();
        new AlertDialog.Builder(this)
            .setTitle(a.label)
            .setMessage(n == 0 ? "Belum tersambung ke web mana pun."
                : n + " sambungan. Label ini cuma penanda tab; loginnya tetap di halaman asli tiap web.")
            .setItems(new String[]{"Salin label/email", "Ubah label", "Hapus akun"}, (d, i) -> {
                if (i == 0) copy(a.label);
                else if (i == 1) accountDialog(a);
                else confirmDeleteAccount(a);
            })
            .setNegativeButton("Tutup", null).show();
    }

    @Override public void onWebMenu(Store.Web w) {
        new AlertDialog.Builder(this)
            .setTitle(w.name)
            .setMessage(w.url + "\n\n" + Store.noteFor(w))
            .setItems(new String[]{"Ubah nama/alamat", "Hapus web"}, (d, i) -> {
                if (i == 0) webDialog(w);
                else confirmDeleteWeb(w);
            })
            .setNegativeButton("Tutup", null).show();
    }

    // ---------- akun ----------
    private void accountDialog(Store.Account existing) {
        EditText input = field("mis. nama@gmail.com atau Akun 1");
        if (existing != null) input.setText(existing.label);
        LinearLayout box = dialogBox(
            "Cuma label penanda tab, tersimpan lokal di HP. Gemini memakai akun Google, "
            + "web lain loginnya sendiri-sendiri, jadi labelnya bebas dan tidak dianggap Google semua. "
            + "Password dan OTP tidak diminta di sini.", input);
        new AlertDialog.Builder(this)
            .setTitle(existing == null ? "Tambah akun" : "Ubah label akun")
            .setView(box)
            .setNegativeButton("Batal", null)
            .setPositiveButton("Simpan", (d, i) -> {
                String label = input.getText().toString().trim();
                if (label.isEmpty()) { toast("Labelnya belum diisi."); return; }
                for (Store.Account a : store.accounts)
                    if (a != existing && a.label.equalsIgnoreCase(label)) {
                        toast("Label itu sudah dipakai. Bedakan sedikit supaya tab tidak tertukar.");
                        return;
                    }
                if (existing == null) store.accounts.add(new Store.Account(Store.newId(), label));
                else existing.label = label;
                store.save();
                render();
            }).show();
    }

    private void confirmDeleteAccount(Store.Account a) {
        List<Store.Link> mine = store.linksOf(a.id);
        new AlertDialog.Builder(this)
            .setTitle("Hapus " + a.label + "?")
            .setMessage(mine.isEmpty() ? "Node akun ini dihapus dari HP."
                : mine.size() + " kabelnya ikut putus dan sesi login sambungan itu dihapus dari HP. "
                  + "Akun aslinya di web tidak tersentuh.")
            .setNegativeButton("Batal", null)
            .setPositiveButton("Hapus", (d, i) -> {
                for (Store.Link l : mine) TabsActivity.deleteProfile(l.profile());
                store.links.removeAll(mine);
                store.accounts.remove(a);
                store.save();
                render();
            }).show();
    }

    // ---------- web ----------
    private void webDialog(Store.Web existing) {
        EditText name = field("mis. claude, deepseek, grok");
        EditText url = field("alamat HTTPS, cuma kalau namanya belum dikenal");
        url.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        if (existing != null) { name.setText(existing.name); url.setText(existing.url); }
        LinearLayout box = dialogBox(
            "Ketik namanya saja. Gemini, ChatGPT, Claude, DeepSeek, Grok, Perplexity, dan "
            + "Copilot sudah dikenal, alamat resminya terisi sendiri. Nama lain tidak ditebak "
            + "domainnya, jadi isikan alamat HTTPS-nya sekali ini saja.", name, url);
        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle(existing == null ? "Tambah web" : "Ubah web")
            .setView(box)
            .setNegativeButton("Batal", null)
            .setPositiveButton("Simpan", null)
            .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            .setOnClickListener(v -> {
                String typedName = name.getText().toString().trim();
                String typedUrl = url.getText().toString().trim();
                if (typedName.isEmpty()) { toast("Nama webnya belum diisi."); return; }

                String[] known = Store.lookup(typedName);
                String finalName = typedName, finalUrl;
                if (!typedUrl.isEmpty()) {
                    finalUrl = Store.cleanUrl(typedUrl);
                    if (finalUrl == null) {
                        toast("Alamatnya belum sah. Pakai alamat HTTPS lengkap, mis. https://chat.contoh.com");
                        return;
                    }
                } else if (known != null) {
                    finalName = known[1];
                    finalUrl = known[2];
                } else {
                    // Nama asing: jangan mengarang domain, minta alamatnya sekarang.
                    url.requestFocus();
                    toast("\"" + typedName + "\" belum dikenal. Isikan alamat HTTPS-nya sekali ini saja.");
                    return;
                }

                Store.Web same = store.webByUrl(finalUrl);
                if (same != null && same != existing) {
                    toast(finalName + " sudah ada di kanvas.");
                    dialog.dismiss();
                    return;
                }
                if (existing == null) {
                    store.webs.add(new Store.Web(Store.newId(), finalName, finalUrl));
                    toast(finalName + " ditambahkan · " + finalUrl);
                } else {
                    existing.name = finalName;
                    existing.url = finalUrl;
                }
                store.save();
                render();
                dialog.dismiss();
            }));
        dialog.show();
    }

    private void confirmDeleteWeb(Store.Web w) {
        List<Store.Link> mine = store.linksTo(w.id);
        new AlertDialog.Builder(this)
            .setTitle("Hapus " + w.name + "?")
            .setMessage(mine.isEmpty() ? "Node web ini dihapus dari HP."
                : mine.size() + " kabel ke web ini ikut putus dan sesi login sambungan itu dihapus dari HP.")
            .setNegativeButton("Batal", null)
            .setPositiveButton("Hapus", (d, i) -> {
                for (Store.Link l : mine) TabsActivity.deleteProfile(l.profile());
                store.links.removeAll(mine);
                store.webs.remove(w);
                store.save();
                render();
            }).show();
    }

    // ---------- buka tab ----------
    private void openAll() {
        List<Store.Link> all = new ArrayList<>(store.links);
        if (all.isEmpty()) return;
        if (all.size() <= MAX_TABS) { openTabs(all); return; }

        // Lebih dari tiga kabel: pengguna yang memilih, bukan aplikasi menebak.
        String[] labels = new String[all.size()];
        boolean[] checked = new boolean[all.size()];
        for (int i = 0; i < all.size(); i++) {
            labels[i] = store.web(all.get(i).webId).name + "  ·  " + store.account(all.get(i).accountId).label;
            checked[i] = i < MAX_TABS;
        }
        new AlertDialog.Builder(this)
            .setTitle("Pilih " + MAX_TABS + " panel")
            .setMessage("Satu halaman menampung maksimal " + MAX_TABS + " panel.")
            .setMultiChoiceItems(labels, checked, (d, which, isChecked) -> {
                int count = 0;
                for (boolean c : checked) if (c) count++;
                if (count > MAX_TABS) {
                    checked[which] = false;
                    ((AlertDialog) d).getListView().setItemChecked(which, false);
                    toast("Maksimal " + MAX_TABS + " panel dalam satu halaman.");
                }
            })
            .setNegativeButton("Batal", null)
            .setPositiveButton("Buka", (d, i) -> {
                List<Store.Link> picked = new ArrayList<>();
                for (int k = 0; k < all.size(); k++) if (checked[k]) picked.add(all.get(k));
                if (picked.isEmpty()) toast("Belum ada yang dipilih.");
                else openTabs(picked);
            }).show();
    }

    private void openTabs(List<Store.Link> links) {
        ArrayList<String> ids = new ArrayList<>();
        for (Store.Link l : links) ids.add(l.id);
        Intent i = new Intent(this, TabsActivity.class);
        i.putStringArrayListExtra("links", ids);
        startActivity(i);
    }

    private void settingsDialog() {
        long cache = AppUtil.cacheBytes(this);
        new AlertDialog.Builder(this)
            .setTitle("Pengaturan")
            .setMessage("Cache sekarang: " + AppUtil.human(cache)
                + "\n\nBersihkan cache tidak menghapus cookie, jadi semua login tetap hidup. "
                + "Cache WebView itu satu untuk seluruh aplikasi, bukan per panel, jadi tombol "
                + "🧹 di panel mana pun membersihkan semuanya sekaligus."
                + "\n\nKartu SD menghemat penyimpanan, bukan RAM. Profil dan sesi WebView tetap "
                + "di penyimpanan internal karena Android memang tidak mengizinkannya dipindah; "
                + "aplikasinya sendiri sudah diizinkan dipindah ke SD lewat Pengaturan HP bila "
                + "HP-mu mendukung, dan cadangan label bisa kamu simpan ke SD dari sini. "
                + "Penghemat RAM-nya tetap memuat panel berurutan dan menidurkan panel.")
            .setItems(new String[]{
                "🧹 Bersihkan cache (" + AppUtil.human(cache) + ") — login tetap",
                "Ekspor cadangan label ke SD / penyimpanan",
                "Cara pakai",
                "Hapus semua sesi login…"}, (d, i) -> {
                if (i == 0) {
                    long before = AppUtil.cacheBytes(this);
                    AppUtil.clearCache(this);
                    toast("Cache dibersihkan, tadi " + AppUtil.human(before) + ". Semua login tetap hidup.");
                } else if (i == 1) exportBackup();
                else if (i == 2) helpDialog();
                else confirmWipeSessions();
            })
            .setNegativeButton("Tutup", null).show();
    }

    private void confirmWipeSessions() {
        new AlertDialog.Builder(this)
            .setTitle("Hapus semua sesi login?")
            .setMessage("Ini BUKAN bersihkan cache. Semua profil WebView dihapus, jadi kamu harus "
                + "login manual lagi di setiap panel. Label akun, web, dan kabelnya tetap ada.")
            .setNegativeButton("Batal", null)
            .setPositiveButton("Hapus sesi", (d, i) -> {
                for (Store.Link l : store.links) TabsActivity.deleteProfile(l.profile());
                toast("Semua sesi dihapus. Panel akan meminta login lagi.");
            }).show();
    }

    private void exportBackup() {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/json");
        i.putExtra(Intent.EXTRA_TITLE, "node-chat-cadangan.json");
        try { startActivityForResult(i, 77); }
        catch (Exception e) { toast("Pemilih penyimpanan tidak tersedia di HP ini."); }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != 77 || res != RESULT_OK || data == null || data.getData() == null) return;
        try (java.io.OutputStream out = getContentResolver().openOutputStream(data.getData())) {
            out.write(store.exportJson().getBytes("UTF-8"));
            toast("Cadangan tersimpan. Isinya label dan kabel saja, tanpa sesi login.");
        } catch (Exception e) {
            toast("Cadangan gagal ditulis.");
        }
    }

    private void helpDialog() {
        new AlertDialog.Builder(this)
            .setTitle("Cara pakai Node Chat")
            .setMessage("1. + Akun, isikan label atau email. Tanpa password.\n\n"
                + "2. Ketuk node akun sampai menyala kuning, lalu ketuk Gemini atau ChatGPT. "
                + "Kabelnya tergambar. Ketuk pasangan yang sama lagi untuk memutus.\n\n"
                + "3. Ketuk tombol BUKA LOGIN di bawah. Tiap kabel jadi satu panel dengan profil "
                + "sendiri, sampai " + MAX_TABS + " panel terlihat dalam satu halaman bersekat yang bisa digulir.\n\n"
                + "4. Login manual sekali di halaman asli webnya. Sesudah itu sesinya tersimpan, "
                + "jadi bukaan berikutnya langsung masuk selama webnya tidak meminta verifikasi ulang.\n\n"
                + "Gemini memakai akun Google dan itu yang paling ketat soal WebView. ChatGPT dan "
                + "web lain loginnya sendiri-sendiri, biasanya lebih longgar, tapi tidak ada yang "
                + "bisa dijanjikan pasti lolos. Tekan lama node web untuk membaca catatan layanannya.\n\n"
                + "Ketuk Fokus di header panel untuk memperbesarnya saat login atau mengetik, lalu "
                + "Sekat untuk kembali. Panel dimuat berurutan supaya RAM 4 GB tidak kaget, dan panel "
                + "yang tidak dipakai bisa kamu tidurkan; sesinya tetap aman.")
            .setPositiveButton("Mengerti", null).show();
    }

    // ---------- potongan tampilan ----------
    private LinearLayout dialogBox(String note, EditText... fields) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(6), dp(20), 0);
        TextView t = tv(note, 12, MUTED, false);
        t.setPadding(0, 0, 0, dp(10));
        box.addView(t);
        for (EditText f : fields) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
            p.bottomMargin = dp(10);
            box.addView(f, p);
        }
        return box;
    }

    private EditText field(String hintText) {
        EditText e = new EditText(this);
        e.setHint(hintText);
        e.setHintTextColor(MUTED);
        e.setTextColor(TEXT);
        e.setSingleLine(true);
        e.setBackground(round(CARD, 12));
        e.setPadding(dp(14), dp(12), dp(14), dp(12));
        return e;
    }

    private Button pill(String text, boolean primary) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(14);
        b.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        b.setTextColor(primary ? Color.parseColor("#04201C") : TEXT);
        b.setBackground(round(primary ? TEAL : CARD, 14));
        b.setMinHeight(dp(48));
        return b;
    }

    private LinearLayout.LayoutParams weight() {
        return new LinearLayout.LayoutParams(0, dp(48), 1);
    }

    private View gapView() {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(10), 1));
        return v;
    }

    static GradientDrawable round(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radiusDp * 3f);
        return g;
    }

    private TextView tv(String s, int size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setLineSpacing(dp(2), 1f);
        if (bold) t.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        return t;
    }

    private void copy(String s) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("akun", s));
        toast("Tersalin: " + s);
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
