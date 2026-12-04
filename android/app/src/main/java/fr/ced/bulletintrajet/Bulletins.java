package fr.ced.bulletintrajet;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** Lecture des bulletins publiés sur la branche « donnees » du dépôt GitHub. */
final class Bulletins {
    static final String BASE =
            "https://raw.githubusercontent.com/ced33240/bulletin-trafic/donnees/bulletins/";
    static final String CHANNEL = "bulletins";
    private static final String PREFS = "bulletin";

    private Bulletins() {}

    static byte[] download(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setUseCaches(false);
        try {
            if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
            try (InputStream in = c.getInputStream()) {
                return readAll(in);
            }
        } finally {
            c.disconnect();
        }
    }

    static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        return out.toByteArray();
    }

    /** Télécharge la liste des bulletins et la garde en cache pour l'ouverture hors connexion. */
    static JSONArray fetchIndex(Context ctx) throws Exception {
        long minute = System.currentTimeMillis() / 60000L;
        byte[] data = download(BASE + "index.json?t=" + minute);
        JSONArray a = new JSONArray(new String(data, StandardCharsets.UTF_8));
        try (OutputStream o = new FileOutputStream(new File(ctx.getFilesDir(), "index.json"))) {
            o.write(data);
        }
        return a;
    }

    static JSONArray cachedIndex(Context ctx) {
        File f = new File(ctx.getFilesDir(), "index.json");
        if (!f.exists()) return new JSONArray();
        try (InputStream in = new FileInputStream(f)) {
            return new JSONArray(new String(readAll(in), StandardCharsets.UTF_8));
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    static String safeName(String rel) {
        return rel.replaceAll("[^A-Za-z0-9._-]", "_");
    }

    static File imageDir(Context ctx) {
        File d = new File(ctx.getCacheDir(), "img");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    /** Image d'un bulletin, téléchargée une seule fois. */
    static File image(Context ctx, String rel) throws IOException {
        File f = new File(imageDir(ctx), safeName(rel));
        if (f.exists() && f.length() > 0) return f;
        byte[] data = download(BASE + rel);
        File tmp = new File(f.getPath() + ".part");
        try (OutputStream o = new FileOutputStream(tmp)) {
            o.write(data);
        }
        if (!tmp.renameTo(f)) throw new IOException("rename");
        return f;
    }

    static String lastSeen(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("last_seen", null);
    }

    static void setLastSeen(Context ctx, String id) {
        SharedPreferences.Editor e = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit();
        e.putString("last_seen", id);
        e.apply();
    }

    static String traficLabel(String t) {
        if ("fluide".equals(t)) return "Trafic fluide";
        if ("perturbe".equals(t)) return "Trafic perturbé";
        if ("difficile".equals(t)) return "Trafic difficile";
        return "Trafic";
    }

    static int traficColor(String t) {
        if ("fluide".equals(t)) return 0xFF1F9D55;
        if ("perturbe".equals(t)) return 0xFFE8892B;
        if ("difficile".equals(t)) return 0xFFD23B2B;
        return 0xFF5B6873;
    }

    static void ensureChannel(Context ctx) {
        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        if (nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL, "Nouveaux bulletins", NotificationManager.IMPORTANCE_DEFAULT);
            ch.setDescription("Prévient quand le bulletin du matin ou du soir est prêt");
            nm.createNotificationChannel(ch);
        }
    }

    static void notifyNew(Context ctx, JSONObject b) {
        ensureChannel(ctx);
        boolean soir = "soir".equals(b.optString("moment"));
        String title = (soir ? "Retour : " : "Aller : ") + traficLabel(b.optString("trafic"));
        String line = b.optString("trafic_texte");
        String trajet = b.optString("trajet");
        if (!trajet.isEmpty()) line = trajet + " · " + line;
        Intent open = new Intent(ctx, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(ctx, 0, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n = new Notification.Builder(ctx, CHANNEL)
                .setSmallIcon(R.drawable.ic_notif)
                .setColor(traficColor(b.optString("trafic")))
                .setContentTitle(title)
                .setContentText(line)
                .setStyle(new Notification.BigTextStyle().bigText(b.optString("texte", line)))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build();
        try {
            ctx.getSystemService(NotificationManager.class).notify(1, n);
        } catch (SecurityException ignored) {
            // Notifications refusées par l'utilisateur.
        }
    }
}
