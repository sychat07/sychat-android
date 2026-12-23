package fr.sychat.app;

import android.app.*;
import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Environment;
import androidx.core.content.FileProvider;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.hardware.biometrics.BiometricPrompt;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.InputStream;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.Scanner;
import java.util.concurrent.*;
import java.util.function.Consumer;

public class MainActivity extends Activity {
    private static final String BASE = "https://ffcmhpeyuvlkoiubkeje.supabase.co";
    private static final String KEY = "sb_publishable_GBAlDGIQDgxbElI58664lg_UlI1EerC";
    private static final int ORANGE = 0xFFFF5A36, DARK = 0xFF151515, WHITE = 0xFFF2EEEA;
    private final ExecutorService net = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private String token, me, peer, peerName, shown;
    private int screen;
    private Runnable poll;
    private boolean locked;
    private long updateDownloadId = -1L;
    private final BroadcastReceiver updateReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (DownloadManager.ACTION_DOWNLOAD_COMPLETE.equals(intent.getAction())) {
                long id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L);
                if (id == updateDownloadId) installDownloadedUpdate(id);
            }
        }
    };

    interface Job<T> { T run() throws Exception; }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("session", MODE_PRIVATE);
        IntentFilter filter = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(updateReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(updateReceiver, filter);
        checkForAppUpdate();
        me = prefs.getString("me", null);
        locked = prefs.contains("pin");
        if (me == null) showLogin(); else showContacts();
    }

    private LinearLayout authPage(String title, String subtitle) {
        peer = null;
        LinearLayout p = page();
        p.setGravity(Gravity.CENTER);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.logo);
        p.addView(logo, new LinearLayout.LayoutParams(-1, dp(120)));
        label(p, title, 30, WHITE);
        label(p, subtitle, 15, 0xFF999999);
        return p;
    }

    private void showLogin() {
        LinearLayout p = authPage("Connexion", "Content de te revoir sur Sychat");
        EditText mail = field(p, "Adresse e-mail", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        EditText pass = field(p, "Mot de passe", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        button(p, "Se connecter", ORANGE).setOnClickListener(v -> run(() -> {
            JSONObject b = new JSONObject().put("email", mail.getText().toString().trim()).put("password", pass.getText().toString());
            save(new JSONObject(http("POST", "/auth/v1/token?grant_type=password", b)));
            return null;
        }, x -> showContacts()));
        button(p, "Pas de compte ? Créer un compte", 0xFF000000).setOnClickListener(v -> showSignup());
    }

    private void showSignup() {
        LinearLayout p = authPage("Créer un compte", "Choisis ton pseudo");
        int id = screen;
        EditText name = field(p, "Pseudo (3 à 20 caractères)", InputType.TYPE_CLASS_TEXT);
        EditText mail = field(p, "Adresse e-mail", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        EditText pass = field(p, "Mot de passe (6 caractères minimum)", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        EditText again = field(p, "Confirme le mot de passe", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        button(p, "Créer mon compte", ORANGE).setOnClickListener(v -> {
            String n = name.getText().toString().trim(), pw = pass.getText().toString();
            if (n.length() < 3 || n.length() > 20) { toast("Pseudo : 3 à 20 caractères"); return; }
            if (pw.length() < 6) { toast("Mot de passe : 6 caractères minimum"); return; }
            if (!pw.equals(again.getText().toString())) { toast("Les mots de passe sont différents"); return; }
            run(() -> http("POST", "/auth/v1/signup", new JSONObject().put("email", mail.getText().toString().trim())
                    .put("password", pw).put("data", new JSONObject().put("pseudo", n))),
                x -> {
                    toast("Confirme ton compte avec l’e-mail reçu, puis connecte-toi");
                    if (id == screen) showLogin();
                });
        });
        button(p, "J’ai déjà un compte", 0xFF000000).setOnClickListener(v -> showLogin());
    }

    private void showContacts() {
        if (locked) return;
        peer = null;
        LinearLayout p = page();
        int id = screen;
        LinearLayout head = row(p);
        TextView title = new TextView(this);
        title.setText("Sychat.");
        title.setTextSize(32);
        title.setTextColor(ORANGE);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        TextView settings = avatar("⚙");
        head.addView(settings);
        EditText code = field(p, "Ajouter un ami avec son ID", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        button(p, "+ Ajouter", ORANGE).setOnClickListener(v -> run(() -> {
            JSONArray found = new JSONArray(api("POST", "/rest/v1/rpc/find_by_code",
                    new JSONObject().put("p_code", code.getText().toString().trim())));
            if (found.length() == 0) throw new Exception("Aucun compte avec cet ID");
            String friend = found.getJSONObject(0).getString("id");
            if (friend.equals(me)) throw new Exception("C’est ton propre ID");
            api("POST", "/rest/v1/contacts", new JSONObject().put("contact_id", friend));
            return null;
        }, x -> showContacts()));
        LinearLayout shortcuts = row(p);
        Button groups = button(shortcuts, "Groupes", DARK);
        Button notices = button(shortcuts, "Notifications", DARK);
        groups.setLayoutParams(new LinearLayout.LayoutParams(0, dp(46), 1));
        notices.setLayoutParams(new LinearLayout.LayoutParams(0, dp(46), 1));
        groups.setOnClickListener(v -> showGroups());
        notices.setOnClickListener(v -> showNotifications());
        LinearLayout list = column();
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        p.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout boxes = column();
        p.addView(boxes, p.indexOfChild(scroll));
        poll = () -> run(() -> new JSONArray(api("POST", "/rest/v1/rpc/message_requests", new JSONObject())), r -> {
            if (id != screen) return;
            boxes.removeAllViews();
            for (int i = 0; i < r.length(); i++) request(boxes, r.optJSONObject(i));
            ui.removeCallbacks(poll);
            ui.postDelayed(poll, 5000);
        });
        poll.run();
        run(() -> new JSONArray(api("GET", "/rest/v1/profiles?select=id,pseudo,code&order=pseudo", null)), all -> {
            if (id != screen) return;
            for (int i = 0; i < all.length(); i++) {
                JSONObject o = all.optJSONObject(i);
                String name = o.optString("pseudo");
                if (o.optString("id").equals(me)) {
                    settings.setOnClickListener(v -> showProfile(name, o.optString("code")));
                    continue;
                }
                LinearLayout item = row(list);
                item.setBackground(round(DARK));
                item.setPadding(dp(14), dp(12), dp(14), dp(12));
                item.addView(avatar(name));
                TextView t = new TextView(this);
                t.setText("   " + name);
                t.setTextSize(18);
                t.setTextColor(WHITE);
                item.addView(t);
                item.setOnClickListener(v -> showChat(o.optString("id"), name));
            }
            if (list.getChildCount() == 0) label(list, "\nAucun contact.\nAjoute un ami avec son ID.", 15, 0xFF999999);
        });
    }

    private void request(LinearLayout boxes, JSONObject o) {
        String friend = o.optString("id"), name = o.optString("pseudo");
        LinearLayout box = column();
        box.setBackground(round(DARK));
        box.setPadding(dp(16), dp(12), dp(16), dp(12));
        label(box, "Demande de message de " + name, 17, ORANGE);
        label(box, o.optString("content"), 15, WHITE).setMaxLines(3);
        LinearLayout choices = row(box);
        for (boolean accept : new boolean[] {true, false}) {
            Button b = button(choices, accept ? "Accepter" : "Refuser", accept ? ORANGE : 0xFF333333);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(46), 1);
            lp.setMargins(dp(4), 0, dp(4), 0);
            b.setLayoutParams(lp);
            b.setOnClickListener(v -> run(() -> accept
                    ? api("POST", "/rest/v1/contacts", new JSONObject().put("contact_id", friend))
                    : api("POST", "/rest/v1/refused", new JSONObject().put("blocked_id", friend)),
                x -> { if (accept) showChat(friend, name); else showContacts(); }));
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(10);
        boxes.addView(box, lp);
    }

    private void showProfile(String name, String code) {
        LinearLayout p = page();
        button(p, "←  Retour", DARK).setOnClickListener(v -> showContacts());
        label(p, "\nTon ID : " + code, 20, WHITE);
        button(p, "Copier mon ID", DARK).setOnClickListener(v -> {
            getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("ID Sychat", code));
            toast("ID copié");
        });
        EditText pseudo = field(p, "Pseudo", InputType.TYPE_CLASS_TEXT);
        pseudo.setText(name);
        button(p, "Changer le pseudo", ORANGE).setOnClickListener(v -> {
            String n = pseudo.getText().toString().trim();
            if (n.length() < 3 || n.length() > 20) { toast("Pseudo : 3 à 20 caractères"); return; }
            run(() -> api("PATCH", "/rest/v1/profiles?id=eq." + me, new JSONObject().put("pseudo", n)), x -> toast("Pseudo changé"));
        });
        EditText bio = field(p, "Bio (facultatif)", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        EditText avatarUrl = field(p, "Lien de photo de profil", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        EditText bannerUrl = field(p, "Lien de bannière", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        button(p, "Enregistrer le profil", ORANGE).setOnClickListener(v -> run(() -> api("PATCH", "/rest/v1/profiles?id=eq." + me,
                new JSONObject().put("bio", bio.getText().toString().trim()).put("avatar_url", nullableUrl(avatarUrl.getText().toString())).put("banner_url", nullableUrl(bannerUrl.getText().toString()))), x -> toast("Profil enregistré")));
        EditText pin = field(p, "Code PIN (4 à 8 chiffres)", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        button(p, "Activer le verrou", ORANGE).setOnClickListener(v -> {
            String n = pin.getText().toString();
            if (n.length() < 4 || n.length() > 8) { toast("4 à 8 chiffres"); return; }
            prefs.edit().putString("pin", hash(n)).apply();
            pin.setText("");
            toast("Verrou activé");
        });
        button(p, "Désactiver le verrou", DARK).setOnClickListener(v -> { prefs.edit().remove("pin").apply(); toast("Verrou désactivé"); });
        button(p, "Se déconnecter", DARK).setOnClickListener(v -> logout());
    }

    private void showLock() {
        String friend = peer, friendName = peerName;
        peer = null;
        LinearLayout p = page();
        p.setGravity(Gravity.CENTER);
        label(p, "Sychat est verrouillé", 24, WHITE);
        EditText pin = field(p, "Code PIN", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        Runnable open = () -> {
            locked = false;
            if (friend == null) showContacts(); else showChat(friend, friendName);
        };
        button(p, "Déverrouiller", ORANGE).setOnClickListener(v -> {
            if (hash(pin.getText().toString()).equals(prefs.getString("pin", ""))) open.run(); else toast("Code incorrect");
        });
        if (Build.VERSION.SDK_INT >= 28) button(p, "Empreinte", DARK).setOnClickListener(v ->
            new BiometricPrompt.Builder(this).setTitle("Sychat")
                .setNegativeButton("Utiliser le PIN", getMainExecutor(), (d, w) -> {}).build()
                .authenticate(new CancellationSignal(), getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
                    @Override
                    public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult r) { open.run(); }
                }));
        button(p, "PIN oublié : se déconnecter", DARK).setOnClickListener(v -> logout());
    }

    private void logout() {
        prefs.edit().clear().apply();
        token = me = peer = null;
        locked = false;
        showLogin();
    }

    private String hash(String pin) {
        try {
            byte[] d = java.security.MessageDigest.getInstance("SHA-256").digest((me + pin).getBytes(StandardCharsets.UTF_8));
            return android.util.Base64.encodeToString(d, android.util.Base64.NO_WRAP);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private TextView avatar(String name) {
        TextView t = new TextView(this);
        t.setText(name.substring(0, 1).toUpperCase());
        t.setTextSize(20);
        t.setTextColor(0xFF000000);
        t.setGravity(Gravity.CENTER);
        t.setBackground(round(ORANGE));
        t.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(44)));
        return t;
    }

    private LinearLayout row(LinearLayout p) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(10);
        p.addView(r, lp);
        return r;
    }

    private void showChat(String friend, String friendName) {
        if (locked) return;
        peer = friend;
        peerName = friendName;
        shown = "";
        LinearLayout p = page();
        LinearLayout head = row(p);
        TextView back = new TextView(this);
        back.setText("←   ");
        back.setTextSize(28);
        back.setTextColor(WHITE);
        back.setOnClickListener(v -> showContacts());
        head.addView(back);
        head.addView(avatar(friendName));
        TextView who = new TextView(this);
        who.setText("   " + friendName);
        who.setTextSize(20);
        who.setTextColor(WHITE);
        head.addView(who);
        TextView more = new TextView(this);
        more.setText("⋮"); more.setTextSize(28); more.setTextColor(ORANGE);
        head.addView(more);
        more.setOnClickListener(v -> {
            String[] actions = {"Masquer la conversation", "Bloquer cet utilisateur", "Signaler cet utilisateur"};
            new AlertDialog.Builder(this).setTitle(friendName).setItems(actions, (d, which) -> {
                if (which == 0) hideConversation(friend);
                else if (which == 1) blockUser(friend, friendName);
                else reportUser(friend, friendName);
            }).show();
        });
        LinearLayout list = column();
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        p.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout bar = row(p);
        EditText input = field(p, "Message", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        p.removeView(input);
        bar.addView(input, new LinearLayout.LayoutParams(0, -2, 1));
        int id = screen;
        poll = () -> run(() -> new JSONArray(api("GET", "/rest/v1/messages?select=sender_id,content&order=id.desc&limit=100"
                + "&or=(and(sender_id.eq." + me + ",recipient_id.eq." + friend + "),and(sender_id.eq." + friend + ",recipient_id.eq." + me + "))", null)), m -> {
            if (id != screen) return;
            String now = m.toString();
            if (!now.equals(shown)) {
                shown = now;
                list.removeAllViews();
                for (int i = m.length() - 1; i >= 0; i--) bubble(list, m.optJSONObject(i));
                scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
            }
            ui.removeCallbacks(poll);
            ui.postDelayed(poll, 3000);
        });
        TextView send = avatar("➤");
        ((LinearLayout.LayoutParams) send.getLayoutParams()).leftMargin = dp(8);
        bar.addView(send);
        send.setOnClickListener(v -> {
            String text = input.getText().toString().trim();
            if (text.isEmpty()) return;
            run(() -> api("POST", "/rest/v1/messages", new JSONObject().put("recipient_id", friend).put("content", text)),
                x -> { input.setText(""); if (id == screen) { ui.removeCallbacks(poll); poll.run(); } });
        });
        poll.run();
    }

    private String nullableUrl(String raw) {
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty()) return "";
        if (!value.startsWith("https://")) throw new IllegalArgumentException("Utilise un lien HTTPS");
        return value;
    }

    private void showGroups() {
        LinearLayout p = page();
        button(p, "← Retour", DARK).setOnClickListener(v -> showContacts());
        label(p, "Tes groupes", 26, ORANGE);
        button(p, "+ Créer un groupe", ORANGE).setOnClickListener(v -> {
            EditText name = new EditText(this); name.setHint("Nom du groupe"); name.setTextColor(WHITE); name.setHintTextColor(0xFF888888);
            new AlertDialog.Builder(this).setTitle("Nouveau groupe").setView(name)
                .setNegativeButton("Annuler", null).setPositiveButton("Créer", (d, w) -> {
                    String n = name.getText().toString().trim();
                    if (n.length() < 2 || n.length() > 48) { toast("Le nom doit contenir 2 à 48 caractères"); return; }
                    run(() -> {
                        JSONArray made = new JSONArray(api("POST", "/rest/v1/sychat_groups?select=id", new JSONObject().put("name", n).put("created_by", me)));
                        if (made.length() == 0) throw new Exception("Création impossible");
                        String gid = made.getJSONObject(0).getString("id");
                        api("POST", "/rest/v1/sychat_group_members", new JSONObject().put("group_id", gid).put("user_id", me).put("role", "owner"));
                        return null;
                    }, x -> showGroups());
                }).show();
        });
        LinearLayout list = column(); ScrollView scroll = new ScrollView(this); scroll.addView(list);
        p.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        run(() -> new JSONArray(api("GET", "/rest/v1/sychat_groups?select=id,name,created_at,sychat_group_members!inner(user_id)&sychat_group_members.user_id=eq." + me + "&order=created_at.desc", null)), rows -> {
            if (rows.length() == 0) label(list, "Aucun groupe pour le moment.", 15, 0xFF999999);
            for (int i = 0; i < rows.length(); i++) {
                JSONObject g = rows.optJSONObject(i);
                button(list, g.optString("name"), DARK).setOnClickListener(v -> showGroupChat(g.optString("id"), g.optString("name")));
            }
        });
    }

    private void showGroupChat(String groupId, String groupName) {
        LinearLayout p = page();
        button(p, "← Groupes", DARK).setOnClickListener(v -> showGroups());
        label(p, groupName, 23, ORANGE);
        LinearLayout list = column(); ScrollView scroll = new ScrollView(this); scroll.addView(list);
        p.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        EditText input = field(p, "Message au groupe", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        button(p, "Envoyer", ORANGE).setOnClickListener(v -> {
            String msg = input.getText().toString().trim(); if (msg.isEmpty()) return;
            run(() -> api("POST", "/rest/v1/sychat_group_messages", new JSONObject().put("group_id", groupId).put("sender_id", me).put("content", msg)), x -> { input.setText(""); loadGroupMessages(groupId, list, scroll); });
        });
        loadGroupMessages(groupId, list, scroll);
    }

    private void loadGroupMessages(String groupId, LinearLayout list, ScrollView scroll) {
        run(() -> new JSONArray(api("GET", "/rest/v1/sychat_group_messages?select=sender_id,content,created_at&group_id=eq." + groupId + "&order=created_at.asc&limit=100", null)), rows -> {
            list.removeAllViews();
            for (int i = 0; i < rows.length(); i++) {
                JSONObject m = rows.optJSONObject(i); boolean own = me.equals(m.optString("sender_id"));
                TextView t = new TextView(this); t.setText(m.optString("content")); t.setTextColor(own ? 0xFF000000 : WHITE); t.setTextSize(16); t.setPadding(dp(13), dp(9), dp(13), dp(9)); t.setBackground(round(own ? ORANGE : DARK));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2); lp.gravity = own ? Gravity.END : Gravity.START; lp.topMargin = dp(6); list.addView(t, lp);
            }
            scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
        });
    }

    private void showNotifications() {
        LinearLayout p = page(); button(p, "← Retour", DARK).setOnClickListener(v -> showContacts());
        label(p, "Notifications", 26, ORANGE);
        LinearLayout list = column(); ScrollView scroll = new ScrollView(this); scroll.addView(list); p.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        run(() -> new JSONArray(api("GET", "/rest/v1/sychat_notifications?select=id,title,body,created_at,read_at&order=created_at.desc&limit=100", null)), rows -> {
            if (rows.length() == 0) label(list, "Aucune notification.", 15, 0xFF999999);
            for (int i = 0; i < rows.length(); i++) {
                JSONObject n = rows.optJSONObject(i); LinearLayout card = column(); card.setBackground(round(DARK)); card.setPadding(dp(14), dp(10), dp(14), dp(10));
                label(card, n.optString("title"), 17, ORANGE).setGravity(Gravity.START);
                label(card, n.optString("body"), 14, WHITE).setGravity(Gravity.START);
                list.addView(card);
                if (n.isNull("read_at")) apiMarkNotification(n.optString("id"));
            }
        });
    }

    private void apiMarkNotification(String id) {
        run(() -> api("PATCH", "/rest/v1/sychat_notifications?id=eq." + id, new JSONObject().put("read_at", java.time.Instant.now().toString())), x -> {});
    }

    private void hideConversation(String other) {
        run(() -> api("POST", "/rest/v1/conversation_hidden", new JSONObject().put("user_id", me).put("other_user_id", other)), x -> { toast("Conversation masquée sur ton compte"); showContacts(); });
    }

    private void blockUser(String other, String name) {
        new AlertDialog.Builder(this).setTitle("Bloquer " + name + " ?").setMessage("Cette personne sera ajoutée à ta liste de blocage.")
            .setNegativeButton("Annuler", null).setPositiveButton("Bloquer", (d, w) -> run(() -> api("POST", "/rest/v1/user_blocks", new JSONObject().put("blocker_id", me).put("blocked_id", other)), x -> { toast("Utilisateur bloqué"); showContacts(); })).show();
    }

    private void reportUser(String other, String name) {
        final String[] reasons = {"Spam", "Harcèlement", "Contenu inapproprié", "Autre"};
        new AlertDialog.Builder(this).setTitle("Signaler " + name).setItems(reasons, (d, which) -> run(() -> api("POST", "/rest/v1/sychat_reports", new JSONObject().put("reporter_id", me).put("reported_user_id", other).put("reason", reasons[which])), x -> toast("Signalement envoyé"))).show();
    }

    private void bubble(LinearLayout list, JSONObject m) {
        boolean own = m.optString("sender_id").equals(me);
        TextView t = new TextView(this);
        t.setText(m.optString("content"));
        t.setTextSize(16);
        t.setTextColor(own ? 0xFF000000 : WHITE);
        t.setBackground(round(own ? ORANGE : DARK));
        t.setPadding(dp(14), dp(9), dp(14), dp(9));
        t.setMaxWidth(dp(270));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.gravity = own ? Gravity.END : Gravity.START;
        lp.topMargin = dp(6);
        list.addView(t, lp);
    }

    // Vérifie la dernière version publiée dans GitHub Releases.
    private void checkForAppUpdate() {
        net.execute(() -> {
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL("https://api.github.com/repos/sychat07/sychat-android/releases/latest").openConnection();
                c.setConnectTimeout(10000); c.setReadTimeout(10000);
                c.setRequestProperty("Accept", "application/vnd.github+json");
                c.setRequestProperty("User-Agent", "Sychat-Android");
                if (c.getResponseCode() != 200) return;
                String raw;
                try (Scanner sc = new Scanner(c.getInputStream(), "UTF-8")) { sc.useDelimiter("\\A"); raw = sc.hasNext() ? sc.next() : ""; }
                JSONObject release = new JSONObject(raw);
                String tag = release.optString("tag_name", "");
                int remoteCode = release.optInt("sychat_version_code", -1);
                if (remoteCode < 0) {
                    java.util.regex.Matcher m = java.util.regex.Pattern.compile("-(\\d+)$").matcher(tag);
                    if (m.find()) remoteCode = Integer.parseInt(m.group(1));
                }
                PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
                int localCode = Build.VERSION.SDK_INT >= 28 ? (int) info.getLongVersionCode() : info.versionCode;
                if (remoteCode <= localCode) return;
                JSONArray assets = release.optJSONArray("assets");
                String apkUrl = null;
                if (assets != null) for (int i=0; i<assets.length(); i++) {
                    JSONObject a = assets.optJSONObject(i);
                    if (a != null && "sychat.apk".equals(a.optString("name"))) { apkUrl = a.optString("browser_download_url"); break; }
                }
                if (apkUrl == null || apkUrl.isEmpty()) return;
                final String url = apkUrl;
                ui.post(() -> new AlertDialog.Builder(this)
                    .setTitle("Mise à jour Sychat disponible")
                    .setMessage("Une nouvelle version est disponible. Télécharger la mise à jour ?")
                    .setNegativeButton("Plus tard", null)
                    .setPositiveButton("Télécharger", (d, w) -> downloadUpdate(url))
                    .show());
            } catch (Exception ignored) {
            } finally { if (c != null) c.disconnect(); }
        });
    }

    private void downloadUpdate(String url) {
        try {
            DownloadManager dm = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
            DownloadManager.Request req = new DownloadManager.Request(Uri.parse(url));
            req.setTitle("Mise à jour Sychat");
            req.setDescription("Téléchargement de la nouvelle version");
            req.setMimeType("application/vnd.android.package-archive");
            req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            req.setDestinationInExternalFilesDir(this, Environment.DIRECTORY_DOWNLOADS, "sychat-update.apk");
            updateDownloadId = dm.enqueue(req);
            toast("Téléchargement de la mise à jour lancé");
        } catch (Exception e) { toast("Impossible de télécharger la mise à jour"); }
    }

    private void installDownloadedUpdate(long id) {
        try {
            DownloadManager dm = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
            DownloadManager.Query q = new DownloadManager.Query().setFilterById(id);
            android.database.Cursor cursor = dm.query(q);
            if (cursor == null) return;
            Uri downloaded = null;
            try {
                if (cursor.moveToFirst() && cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) == DownloadManager.STATUS_SUCCESSFUL) {
                    String local = cursor.getString(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_URI));
                    if (local != null) {
                        Uri localUri = Uri.parse(local);
                        java.io.File apk = new java.io.File(localUri.getPath());
                        downloaded = FileProvider.getUriForFile(this, "fr.sychat.app.fileprovider", apk);
                    }
                }
            } finally { cursor.close(); }
            if (downloaded == null) { toast("Échec du téléchargement de la mise à jour"); return; }
            if (Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
                Intent settings = new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + getPackageName()));
                startActivity(settings);
                toast("Autorise Sychat à installer les mises à jour, puis relance la vérification.");
                return;
            }
            Intent install = new Intent(Intent.ACTION_VIEW);
            install.setDataAndType(downloaded, "application/vnd.android.package-archive");
            install.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(install);
        } catch (Exception e) { toast("Installation impossible. Vérifie la signature de l'APK."); }
    }

    @Override
    protected void onStart() { super.onStart(); if (locked && me != null) showLock(); }

    @Override
    protected void onStop() { super.onStop(); locked = me != null && prefs.contains("pin"); }

    @Override
    protected void onPause() { super.onPause(); ui.removeCallbacksAndMessages(null); }

    @Override protected void onDestroy() { try { unregisterReceiver(updateReceiver); } catch (Exception ignored) {} super.onDestroy(); }

    @Override
    protected void onResume() { super.onResume(); if (poll != null) poll.run(); }

    @Override
    public void onBackPressed() { if (me == null) { super.onBackPressed(); return; } if (peer != null) showContacts(); else super.onBackPressed(); }

    private <T> void run(Job<T> job, Consumer<T> done) {
        net.execute(() -> {
            try {
                T result = job.run();
                ui.post(() -> done.accept(result));
            } catch (Exception e) {
                ui.post(() -> {
                    toast(friendly(e));
                    if (poll != null) { ui.removeCallbacks(poll); ui.postDelayed(poll, 8000); }
                });
            }
        });
    }

    private String friendly(Exception e) {
        String m = String.valueOf(e.getMessage());
        if (e instanceof java.io.IOException) return "Pas de connexion Internet";
        if (m.contains("invalid_credentials")) return "E-mail ou mot de passe incorrect";
        if (m.contains("email_not_confirmed")) return "Confirme d’abord ton e-mail";
        if (m.contains("23505")) return "Contact déjà ajouté";
        if (m.contains("over_email_send_rate_limit")) return "Trop d’e-mails envoyés, réessaie plus tard";
        return m;
    }

    private void save(JSONObject s) throws Exception {
        token = s.getString("access_token");
        me = s.getJSONObject("user").getString("id");
        prefs.edit().putString("me", me).putString("refresh", s.getString("refresh_token")).apply();
    }

    private void refresh() throws Exception {
        JSONObject b = new JSONObject().put("refresh_token", prefs.getString("refresh", ""));
        save(new JSONObject(http("POST", "/auth/v1/token?grant_type=refresh_token", b)));
    }

    private String api(String method, String path, JSONObject body) throws Exception {
        if (token == null) refresh();
        try {
            return http(method, path, body);
        } catch (Exception e) {
            if (!String.valueOf(e.getMessage()).startsWith("401")) throw e;
            token = null;
            refresh();
            return http(method, path, body);
        }
    }

    private String http(String method, String path, JSONObject body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(BASE + path).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(15000);
        c.setReadTimeout(15000);
        // PostgREST returns an empty body for inserts by default. Group creation
        // immediately reads the generated id, so explicitly request the row.
        if ("POST".equalsIgnoreCase(method) && path.startsWith("/rest/v1/sychat_groups?select=id")) {
            c.setRequestProperty("Prefer", "return=representation");
        }
        c.setRequestProperty("apikey", KEY);
        if (token != null && !path.startsWith("/auth/")) c.setRequestProperty("Authorization", "Bearer " + token);
        if (body != null) {
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            c.getOutputStream().write(body.toString().getBytes(StandardCharsets.UTF_8));
        }
        int code = c.getResponseCode();
        InputStream in = code < 300 ? c.getInputStream() : c.getErrorStream();
        String answer = "";
        if (in != null) {
            try (Scanner s = new Scanner(in, "UTF-8")) {
                s.useDelimiter("\\A");
                if (s.hasNext()) answer = s.next();
            }
        }
        if (code >= 300) throw new Exception(code + " " + answer);
        return answer;
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout page() {
        screen++;
        poll = null;
        ui.removeCallbacksAndMessages(null);
        LinearLayout p = column();
        p.setPadding(dp(20), dp(20), dp(20), dp(20));
        p.setBackgroundColor(0xFF000000);
        setContentView(p);
        return p;
    }

    private GradientDrawable round(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(22));
        return d;
    }

    private TextView label(LinearLayout p, String text, int size, int color) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        p.addView(t, new LinearLayout.LayoutParams(-1, -2));
        return t;
    }

    private EditText field(LinearLayout p, String hint, int type) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setHintTextColor(0xFF777777);
        e.setTextColor(WHITE);
        e.setTextSize(16);
        e.setInputType(type);
        e.setBackground(round(DARK));
        e.setPadding(dp(18), dp(14), dp(18), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(10);
        p.addView(e, lp);
        return e;
    }

    private Button button(LinearLayout p, String text, int color) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(color == ORANGE ? 0xFF000000 : WHITE);
        b.setBackground(round(color));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(50));
        lp.topMargin = dp(10);
        p.addView(b, lp);
        return b;
    }
}
