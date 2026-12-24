package fr.sychat.app;

import android.app.*;
import android.app.job.*;
import android.content.*;
import org.json.*;
import java.io.OutputStream;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.Scanner;

// Vérifie environ toutes les 15 minutes s'il y a des nouveaux messages.
public class Notifier extends JobService {
    @Override
    public boolean onStartJob(JobParameters job) {
        new Thread(() -> {
            try { check(); } catch (Exception ignored) { /* réessai au prochain passage */ }
            jobFinished(job, false);
        }).start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters job) { return false; }

    private void check() throws Exception {
        SharedPreferences prefs = getSharedPreferences("session", MODE_PRIVATE);
        String me = prefs.getString("me", null);
        if (me == null || MainActivity.visible || !getSharedPreferences("ui", MODE_PRIVATE).getBoolean("notif", true)) return;
        JSONObject s = new JSONObject(http("/auth/v1/token?grant_type=refresh_token",
                new JSONObject().put("refresh_token", prefs.getString("refresh", "")), null));
        if (!me.equals(prefs.getString("me", null))) return;
        prefs.edit().putString("refresh", s.getString("refresh_token")).apply();
        long last = prefs.getLong("last", 0);
        JSONArray m = new JSONArray(http("/rest/v1/messages?select=id&order=id.desc&limit=1&recipient_id=eq." + me
                + "&id=gt." + last, null, s.getString("access_token")));
        if (m.length() == 0) return;
        prefs.edit().putLong("last", m.getJSONObject(0).getLong("id")).apply();
        NotificationManager manager = getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel("messages", "Messages", NotificationManager.IMPORTANCE_HIGH));
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        manager.notify(1, new Notification.Builder(this, "messages").setSmallIcon(R.drawable.logo)
                .setContentTitle("Sychat").setContentText("Tu as un nouveau message").setContentIntent(open).setAutoCancel(true).build());
    }

    private String http(String path, JSONObject body, String token) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(MainActivity.BASE + path).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(15000);
        c.setRequestProperty("apikey", MainActivity.KEY);
        if (token != null) c.setRequestProperty("Authorization", "Bearer " + token);
        if (body != null) {
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            try (OutputStream out = c.getOutputStream()) { out.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
        }
        try (Scanner in = new Scanner(c.getInputStream(), "UTF-8")) {
            return in.useDelimiter("\\A").next();
        }
    }
}
