package fr.sychat.app;

import android.app.*;
import android.app.job.*;
import android.content.*;
import org.json.*;
import java.io.OutputStream;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.Scanner;

// Notifie les messages privés, les messages de groupe et les nouvelles versions.
// Application fermée : environ toutes les 15 minutes (limite d'Android).
public class Notifier extends JobService {
    /** Appel à Supabase : GET si body est null, sinon POST. */
    interface Api { String call(String path, JSONObject body) throws Exception; }

    @Override
    public boolean onStartJob(JobParameters job) {
        new Thread(() -> {
            try { checkUpdate(); } catch (Exception ignored) { /* réessai au prochain passage */ }
            try { background(this); } catch (Exception ignored) { /* réessai au prochain passage */ }
            jobFinished(job, false);
        }).start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters job) { return false; }

    static synchronized void background(Context context) throws Exception {
        SharedPreferences prefs = context.getSharedPreferences("session", Context.MODE_PRIVATE);
        String me = prefs.getString("me", null);
        if (me == null || MainActivity.visible || !enabled(context)) return;
        JSONObject s = new JSONObject(http(MainActivity.BASE + "/auth/v1/token?grant_type=refresh_token",
                new JSONObject().put("refresh_token", prefs.getString("refresh", "")), null));
        if (!me.equals(prefs.getString("me", null))) return;
        prefs.edit().putString("refresh", s.getString("refresh_token")).apply();
        String token = s.getString("access_token");
        check(context, (path, body) -> http(MainActivity.BASE + path, body, token), null);
    }

    /** openId : conversation à l'écran, qui ne doit pas notifier. */
    static synchronized void check(Context context, Api api, String openId) throws Exception {
        if (!enabled(context)) return;
        SharedPreferences prefs = context.getSharedPreferences("session", MODE_PRIVATE);
        String me = prefs.getString("me", null);
        if (me == null) return;
        checkDirect(context, api, prefs, me, openId);
        checkGroups(context, api, prefs, me, openId);
    }

    private static void checkDirect(Context context, Api api, SharedPreferences prefs, String me, String openId) throws Exception {
        long last = prefs.getLong("notified", prefs.getLong("last", 0));
        JSONArray m = new JSONArray(api.call("/rest/v1/messages?select=id,sender_id,content&order=id.desc&limit=20&recipient_id=eq."
                + me + "&id=gt." + last, null));
        if (m.length() == 0) return;
        prefs.edit().putLong("notified", m.getJSONObject(0).getLong("id")).apply();
        // Première vérification : on ne notifie pas tout l'historique.
        if (last == 0) return;
        java.util.HashSet<String> done = new java.util.HashSet<>();
        for (int i = 0; i < m.length(); i++) {
            String sender = m.getJSONObject(i).getString("sender_id");
            if (sender.equals(openId) || !done.add(sender)) continue;
            JSONArray who = new JSONArray(api.call("/rest/v1/profiles?select=pseudo&id=eq." + sender, null));
            String name = who.length() > 0 ? who.getJSONObject(0).optString("pseudo") : "Sychat";
            show(context, sender.hashCode(), "messages", "Messages", name,
                    private_(prefs, m.getJSONObject(i).optString("content")));
        }
    }

    private static void checkGroups(Context context, Api api, SharedPreferences prefs, String me, String openId) throws Exception {
        JSONArray groups = new JSONArray(api.call("/rest/v1/rpc/list_groups", new JSONObject()));
        for (int i = 0; i < groups.length(); i++) {
            JSONObject g = groups.getJSONObject(i);
            if (!g.optBoolean("joined")) continue;
            String group = g.getString("id");
            JSONArray m = new JSONArray(api.call("/rest/v1/rpc/group_history", new JSONObject().put("p_id", group)));
            String saved = prefs.getString("group_" + group, null);
            OffsetDateTime last = saved == null ? null : OffsetDateTime.parse(saved);
            OffsetDateTime newest = last;
            JSONObject latest = null;
            for (int j = 0; j < m.length(); j++) {
                JSONObject o = m.getJSONObject(j);
                OffsetDateTime at = OffsetDateTime.parse(o.getString("created_at"));
                if (newest == null || at.isAfter(newest)) newest = at;
                if (last != null && at.isAfter(last) && !me.equals(o.optString("sender_id"))
                        && (latest == null || at.isAfter(OffsetDateTime.parse(latest.getString("created_at"))))) latest = o;
            }
            // Groupe encore vide : on retient la date actuelle pour notifier le premier message.
            prefs.edit().putString("group_" + group, (newest == null ? OffsetDateTime.now() : newest).toString()).apply();
            if (latest == null || group.equals(openId)) continue;
            show(context, group.hashCode(), "groups", "Groupes", g.optString("name", "Groupe"),
                    private_(prefs, latest.optString("pseudo") + " : " + V20.preview(latest.optString("content"))));
        }
    }

    private void checkUpdate() throws Exception {
        if (!enabled(this)) return;
        String tag = new JSONObject(http("https://api.github.com/repos/sychat07/sychat-android/releases/latest", null, null))
                .getString("tag_name");
        SharedPreferences ui = getSharedPreferences("ui", MODE_PRIVATE);
        long installed = getPackageManager().getPackageInfo(getPackageName(), 0).versionCode;
        if (!tag.startsWith("b") || Long.parseLong(tag.substring(1)) <= installed || tag.equals(ui.getString("updateSeen", ""))) return;
        ui.edit().putString("updateSeen", tag).apply();
        show(this, 2, "updates", "Mises à jour", "Mise à jour disponible", "Ouvre Sychat pour l'installer.");
    }

    private static boolean enabled(Context context) {
        return context.getSharedPreferences("ui", MODE_PRIVATE).getBoolean("notif", true);
    }

    /** Si l'application est verrouillée, le contenu reste caché. */
    private static String private_(SharedPreferences prefs, String content) {
        return prefs.contains("pin") || prefs.getBoolean("bio", false) ? "Nouveau message" : V20.preview(content);
    }

    private static void show(Context context, int id, String channel, String channelName, String title, String text) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(channel, channelName, NotificationManager.IMPORTANCE_HIGH));
        PendingIntent open = PendingIntent.getActivity(context, 0, new Intent(context, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        manager.notify(id, new Notification.Builder(context, channel).setSmallIcon(R.drawable.logo)
                .setContentTitle(title).setContentText(text).setContentIntent(open).setAutoCancel(true).build());
    }

    private static String http(String url, JSONObject body, String token) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(15000);
        if (url.startsWith(MainActivity.BASE)) c.setRequestProperty("apikey", MainActivity.KEY);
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
