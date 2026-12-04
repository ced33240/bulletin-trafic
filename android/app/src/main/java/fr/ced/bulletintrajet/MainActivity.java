package fr.ced.bulletintrajet;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int INK = 0xFF16212B;
    private static final int SOFT = 0xFF5B6873;
    private static final int PANEL = 0xFFF4F7F9;
    private static final int LINE = 0xFFE3E8EC;
    private static final int SKY = 0xFF2C6FA8;

    private final ExecutorService io = Executors.newFixedThreadPool(2);
    private final Handler ui = new Handler(Looper.getMainLooper());

    private JSONArray all = new JSONArray();
    private String mode = "auto";
    private String selectedId = null;
    private String shownId = null;
    private File shownImage = null;

    private ScrollView scroll;
    private LinearLayout content;
    private LinearLayout history;
    private TextView note;
    private final Button[] modeButtons = new Button[3];
    private static final String[] MODES = {"auto", "matin", "soir"};

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        buildLayout();
        all = Bulletins.cachedIndex(this);
        render();
        CheckJob.schedule(this);
        Bulletins.ensureChannel(this);
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    @Override
    protected void onDestroy() {
        io.shutdownNow();
        super.onDestroy();
    }

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics()));
    }

    private GradientDrawable box(int fill, int stroke, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        if (stroke != 0) g.setStroke(dp(1), stroke);
        g.setCornerRadius(dp(radius));
        return g;
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private LinearLayout.LayoutParams wide(int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(top);
        return lp;
    }

    private Button button(String label, boolean primary) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        b.setTextColor(primary ? Color.WHITE : INK);
        b.setBackground(box(primary ? SKY : PANEL, primary ? 0 : LINE, 10));
        b.setMinHeight(dp(44));
        b.setStateListAnimator(null);
        return b;
    }

    private void buildLayout() {
        scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.WHITE);
        scroll.setFitsSystemWindows(true);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(16), dp(16), dp(16), dp(32));
        scroll.addView(page);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text("Météo & trafic", 26, INK, true);
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Button refresh = button("Actualiser", false);
        refresh.setOnClickListener(v -> refresh());
        head.addView(refresh);
        page.addView(head);

        LinearLayout seg = new LinearLayout(this);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        String[] labels = {"Dernier", "Matin", "Soir"};
        for (int i = 0; i < 3; i++) {
            final String m = MODES[i];
            Button b = button(labels[i], false);
            b.setOnClickListener(v -> {
                mode = m;
                selectedId = null;
                render();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(44), 1);
            if (i > 0) lp.leftMargin = dp(8);
            seg.addView(b, lp);
            modeButtons[i] = b;
        }
        page.addView(seg, wide(12));

        File crash = new File(getFilesDir(), App.CRASH_FILE);
        if (crash.exists()) {
            try (java.io.FileInputStream in = new java.io.FileInputStream(crash)) {
                String trace = new String(Bulletins.readAll(in), java.nio.charset.StandardCharsets.UTF_8);
                TextView err = text("L'application a planté la dernière fois. Faites une capture d'écran de ce cadre pour Claude :\n\n"
                        + (trace.length() > 1500 ? trace.substring(0, 1500) : trace), 12, 0xFF8A1C1C, false);
                err.setTextIsSelectable(true);
                err.setBackground(box(0xFFFDECEC, 0xFFD23B2B, 10));
                err.setPadding(dp(12), dp(12), dp(12), dp(12));
                page.addView(err, wide(12));
            } catch (Exception ignored) {
            }
            crash.delete();
        }

        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        page.addView(content, wide(12));

        TextView h = text("Bulletins précédents", 20, INK, true);
        page.addView(h, wide(28));
        history = new LinearLayout(this);
        history.setOrientation(LinearLayout.VERTICAL);
        page.addView(history, wide(8));

        note = text("Nouveau bulletin chaque jour de semaine vers 7h00 et 16h50.", 13, SOFT, false);
        page.addView(note, wide(14));

        setContentView(scroll);
    }

    private void refresh() {
        note.setText("Mise à jour…");
        io.execute(() -> {
            try {
                JSONArray a = Bulletins.fetchIndex(this);
                ui.post(() -> {
                    all = a;
                    if (a.length() > 0) Bulletins.setLastSeen(this, a.optJSONObject(0).optString("id"));
                    note.setText("Nouveau bulletin chaque jour de semaine vers 7h00 et 16h50.");
                    render();
                });
            } catch (Exception e) {
                ui.post(() -> note.setText(all.length() > 0
                        ? "Pas de connexion : derniers bulletins enregistrés affichés."
                        : "Pas de connexion. Réessayez avec « Actualiser »."));
            }
        });
    }

    private JSONObject pick() {
        JSONObject first = null;
        for (int i = 0; i < all.length(); i++) {
            JSONObject b = all.optJSONObject(i);
            if (b == null) continue;
            if (selectedId != null) {
                if (selectedId.equals(b.optString("id"))) return b;
                continue;
            }
            if ("auto".equals(mode) || mode.equals(b.optString("moment"))) return b;
        }
        if (selectedId != null) {
            selectedId = null;
            return pick();
        }
        return first;
    }

    private void render() {
        for (int i = 0; i < 3; i++) {
            boolean on = selectedId == null && MODES[i].equals(mode);
            modeButtons[i].setBackground(box(on ? INK : PANEL, on ? 0 : LINE, 22));
            modeButtons[i].setTextColor(on ? Color.WHITE : SOFT);
        }
        content.removeAllViews();
        JSONObject b = pick();
        if (b == null) {
            String msg = all.length() == 0
                    ? "Aucun bulletin pour l'instant.\nLe prochain arrivera ici automatiquement."
                    : ("matin".equals(mode) ? "Pas encore de bulletin du matin." : "Pas encore de bulletin du soir.");
            TextView t = text(msg, 17, SOFT, false);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(40), 0, dp(40));
            content.addView(t, wide(0));
            shownId = null;
        } else {
            showBulletin(b);
        }
        renderHistory(b == null ? null : b.optString("id"));
    }

    private void showBulletin(JSONObject b) {
        final String id = b.optString("id");
        boolean soir = "soir".equals(b.optString("moment"));

        final ImageView img = new ImageView(this);
        img.setAdjustViewBounds(true);
        img.setScaleType(ImageView.ScaleType.FIT_CENTER);
        img.setBackground(box(PANEL, LINE, 14));
        img.setClipToOutline(true);
        img.setMinimumHeight(dp(220));
        content.addView(img, wide(0));
        if (!id.equals(shownId)) shownImage = null;
        shownId = id;
        final String rel = b.optString("image");
        if (!rel.isEmpty()) {
            io.execute(() -> {
                try {
                    File f = Bulletins.image(this, rel);
                    Bitmap bm = BitmapFactory.decodeFile(f.getPath());
                    ui.post(() -> {
                        if (id.equals(shownId) && bm != null) {
                            img.setImageBitmap(bm);
                            img.setMinimumHeight(0);
                            shownImage = f;
                        }
                    });
                } catch (Exception ignored) {
                }
            });
        }

        content.addView(text(b.optString("date_label") + " · " + (soir ? "Retour, soir" : "Aller, matin"),
                14, SOFT, false), wide(14));
        content.addView(text(b.optString("sens").replace(">", "→"), 20, INK, true), wide(2));

        String trafic = b.optString("trafic");
        LinearLayout status = new LinearLayout(this);
        status.setOrientation(LinearLayout.VERTICAL);
        status.setBackground(box(Bulletins.traficColor(trafic), 0, 14));
        status.setPadding(dp(16), dp(12), dp(16), dp(12));
        status.addView(text(Bulletins.traficLabel(trafic), 20, Color.WHITE, true));
        status.addView(text(b.optString("trafic_texte"), 15, Color.WHITE, false));
        content.addView(status, wide(12));

        LinearLayout tiles = new LinearLayout(this);
        tiles.setOrientation(LinearLayout.HORIZONTAL);
        String trajet = b.optString("trajet");
        String big = "—", small = "Non disponible";
        if (!trajet.isEmpty()) {
            int p = trajet.indexOf(" (");
            big = p > 0 ? trajet.substring(0, p) : trajet;
            small = p > 0 ? trajet.substring(p + 1) : "";
        }
        tiles.addView(tile("Temps de trajet", big, small), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
        lp2.leftMargin = dp(10);
        tiles.addView(tile("Température", b.optString("tmin") + "° / " + b.optString("tmax") + "°",
                b.optString("meteo_texte")), lp2);
        content.addView(tiles, wide(10));

        String conseil = b.optString("conseil");
        if (!conseil.isEmpty()) {
            TextView c = text(conseil, 17, INK, false);
            c.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.ITALIC));
            c.setPadding(dp(12), dp(6), 0, dp(6));
            GradientDrawable bar = new GradientDrawable();
            bar.setColor(PANEL);
            c.setBackground(bar);
            content.addView(c, wide(12));
        }

        final String texte = b.optString("texte");
        if (!texte.isEmpty()) {
            LinearLayout panel = new LinearLayout(this);
            panel.setOrientation(LinearLayout.VERTICAL);
            panel.setBackground(box(PANEL, LINE, 12));
            panel.setPadding(dp(14), dp(14), dp(14), dp(14));
            TextView t = text(texte, 15, INK, false);
            t.setTextIsSelectable(true);
            panel.addView(t);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            Button copy = button("Copier le texte", false);
            copy.setOnClickListener(v -> {
                ClipboardManager cm = getSystemService(ClipboardManager.class);
                cm.setPrimaryClip(ClipData.newPlainText("Bulletin", texte));
                Toast.makeText(this, "Texte copié", Toast.LENGTH_SHORT).show();
            });
            Button share = button("Partager", true);
            share.setOnClickListener(v -> share(texte));
            row.addView(copy, new LinearLayout.LayoutParams(0, dp(44), 1));
            LinearLayout.LayoutParams lp3 = new LinearLayout.LayoutParams(0, dp(44), 1);
            lp3.leftMargin = dp(10);
            row.addView(share, lp3);
            panel.addView(row, wide(12));
            content.addView(panel, wide(12));
        }

        JSONArray sources = b.optJSONArray("sources");
        if (sources != null) {
            for (int i = 0; i < sources.length(); i++) {
                JSONObject s = sources.optJSONObject(i);
                if (s == null) continue;
                final String url = s.optString("url");
                if (!url.startsWith("https://")) continue;
                TextView link = text("↗ " + s.optString("titre", url), 14, SKY, false);
                link.setPadding(0, dp(6), 0, dp(6));
                link.setOnClickListener(v -> {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                    } catch (Exception ignored) {
                    }
                });
                content.addView(link, wide(i == 0 ? 10 : 0));
            }
        }
    }

    private View tile(String label, String big, String small) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setBackground(box(PANEL, LINE, 12));
        t.setPadding(dp(12), dp(10), dp(12), dp(10));
        t.addView(text(label, 13, SOFT, false));
        TextView v = text(big, 22, INK, true);
        v.setSingleLine(true);
        t.addView(v);
        if (!small.isEmpty()) t.addView(text(small, 14, INK, false));
        return t;
    }

    private void share(String texte) {
        Intent i = new Intent(Intent.ACTION_SEND);
        i.putExtra(Intent.EXTRA_TEXT, texte);
        if (shownImage != null && shownImage.exists()) {
            i.setType("image/jpeg");
            Uri uri = ImageProvider.uriFor(shownImage);
            i.putExtra(Intent.EXTRA_STREAM, uri);
            i.setClipData(ClipData.newRawUri("Bulletin", uri));
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } else {
            i.setType("text/plain");
        }
        startActivity(Intent.createChooser(i, "Partager le bulletin"));
    }

    private void renderHistory(String currentId) {
        history.removeAllViews();
        int n = Math.min(all.length(), 30);
        if (n == 0) {
            history.addView(text("L'historique apparaîtra ici.", 14, SOFT, false));
            return;
        }
        for (int i = 0; i < n; i++) {
            JSONObject h = all.optJSONObject(i);
            if (h == null) continue;
            final String id = h.optString("id");
            boolean cur = id.equals(currentId);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(box(cur ? PANEL : Color.WHITE, cur ? INK : LINE, 10));
            row.setPadding(dp(12), dp(10), dp(12), dp(10));

            View dot = new View(this);
            GradientDrawable d = new GradientDrawable();
            d.setShape(GradientDrawable.OVAL);
            d.setColor(Bulletins.traficColor(h.optString("trafic")));
            dot.setBackground(d);
            row.addView(dot, new LinearLayout.LayoutParams(dp(12), dp(12)));

            LinearLayout mid = new LinearLayout(this);
            mid.setOrientation(LinearLayout.VERTICAL);
            mid.setPadding(dp(10), 0, dp(8), 0);
            mid.addView(text(h.optString("date_label"), 15, INK, false));
            TextView sub = text(("soir".equals(h.optString("moment")) ? "Retour · " : "Aller · ")
                    + h.optString("trafic_texte"), 13, SOFT, false);
            sub.setSingleLine(true);
            sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
            mid.addView(sub);
            row.addView(mid, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            row.addView(text(h.optString("tmin") + "°/" + h.optString("tmax") + "°", 14, SOFT, false));

            row.setOnClickListener(v -> {
                selectedId = id;
                render();
                scroll.smoothScrollTo(0, 0);
            });
            history.addView(row, wide(i == 0 ? 0 : 8));
        }
    }
}
