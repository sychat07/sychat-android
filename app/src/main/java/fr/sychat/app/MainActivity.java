package fr.sychat.app;

import android.app.*;
import android.app.job.*;
import android.content.ComponentName;
import android.content.ClipData;
import android.net.Uri;
import android.content.IntentFilter;
import android.content.Intent;
import android.content.Context;
import android.content.BroadcastReceiver;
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
    static final String BASE = "https://ffcmhpeyuvlkoiubkeje.supabase.co";
    static final String KEY = "sb_publishable_GBAlDGIQDgxbElI58664lg_UlI1EerC";
    private static final int ORANGE = 0xFF8B5CF6, DARK = 0xFF17171F, WHITE = 0xFFF2EEEA;
    private final ExecutorService net = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private static final int BG = 0xFF07070B;
    static boolean visible;
    private Runnable swipeLeft, swipeRight;
    private GestureDetector gestures;
    private int slide;
    private String token, me, peer, peerName, shown;
    private int screen;
    private Runnable poll;
    private boolean locked;

    interface Job<T> { T run() throws Exception; }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("session", MODE_PRIVATE);
        me = prefs.getString("me", null);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        checkUpdate();
        gestures = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                if (a == null) return false;
                float dx = b.getX() - a.getX();
                if (Math.abs(dx) < dp(90) || Math.abs(dx) < 2 * Math.abs(b.getY() - a.getY())) return false;
                Runnable go = dx < 0 ? swipeLeft : swipeRight;
                if (go == null) return false;
                slide = dx < 0 ? 1 : -1;
                go.run();
                return true;
            }
        });
        JobScheduler jobs = getSystemService(JobScheduler.class);
        if (jobs.getPendingJob(1) == null) jobs.schedule(new JobInfo.Builder(1, new ComponentName(this, Notifier.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(15 * 60 * 1000).build());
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
        button(p, "J’ai déjà un compte", BG).setOnClickListener(v -> showLogin());
    }

    private void showContacts() {
        if (locked) return;
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[] {"android.permission.POST_NOTIFICATIONS"}, 1);
        peer = null;
        LinearLayout p = page();
        int id = screen;
        LinearLayout head = row(p);
        TextView title = new TextView(this);
        title.setText("Sychat");
        title.setTextSize(24);
        title.setTextColor(WHITE);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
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
        LinearLayout nav = row(p);
        nav.setBackground(round(DARK));
        TextView[] tabs = new TextView[3];
        String[] names = {"➕\nAjouter", "💬\nDiscussions", "👤\nProfil"};
        for (int i = 0; i < 3; i++) {
            tabs[i] = label(nav, names[i], 13, i == 1 ? 0xFFB79CFF : 0xFF8A8A99);
            tabs[i].setPadding(0, dp(8), 0, dp(8));
            tabs[i].setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        }
        tabs[0].setOnClickListener(v -> addFriend());
        swipeRight = this::addFriend;
        run(() -> new JSONArray(api("GET", "/rest/v1/profiles?select=id,pseudo,code&order=pseudo", null)), all -> {
            if (id != screen) return;
            for (int i = 0; i < all.length(); i++) {
                JSONObject o = all.optJSONObject(i);
                String name = o.optString("pseudo");
                if (o.optString("id").equals(me)) {
                    swipeLeft = () -> showProfile(name, o.optString("code"));
                    tabs[2].setOnClickListener(v -> { slide = 1; swipeLeft.run(); });
                    continue;
                }
                String friend = o.optString("id");
                LinearLayout item = row(list);
                item.setBackground(round(DARK));
                item.setPadding(dp(14), dp(14), dp(14), dp(14));
                item.addView(avatar(name));
                LinearLayout texts = column();
                texts.setPadding(dp(14), 0, 0, 0);
                label(texts, name, 17, WHITE).setGravity(Gravity.START);
                label(texts, "Ouvrir la discussion", 14, 0xFF7F8C99).setGravity(Gravity.START);
                item.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
                item.setOnClickListener(v -> { slide = 1; showChat(friend, name); });
            }
            if (list.getChildCount() == 0) label(list, "\nAucun contact.\nAjoute un ami avec son ID.", 15, 0xFF999999);
        });
    }

    private void addFriend() {
        EditText code = new EditText(this);
        code.setHint("ID Sychat de ton ami");
        new AlertDialog.Builder(this).setTitle("Nouvelle discussion").setView(code)
            .setNegativeButton("Annuler", null)
            .setPositiveButton("Ajouter", (d, w) -> run(() -> {
                JSONArray found = new JSONArray(api("POST", "/rest/v1/rpc/find_by_code",
                        new JSONObject().put("p_code", code.getText().toString().trim())));
                if (found.length() == 0) throw new Exception("Aucun compte avec cet ID");
                String friend = found.getJSONObject(0).getString("id");
                if (friend.equals(me)) throw new Exception("C’est ton propre ID");
                api("POST", "/rest/v1/contacts", new JSONObject().put("contact_id", friend));
                return null;
            }, x -> showContacts())).show();
    }

    private void chatMenu(View anchor, String friend) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add(0, 1, 0, "Supprimer la conversation");
        menu.getMenu().add(0, 2, 0, "Bloquer");
        menu.getMenu().add(0, 3, 0, "Signaler");
        menu.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == 1) confirm("Effacer les messages sur ce téléphone ?", () -> {
                prefs.edit().putString("cleared_" + friend, java.time.Instant.now().toString()).apply();
                showContacts();
            });
            if (item.getItemId() == 2) confirm("Bloquer cette personne ?", () -> run(() -> {
                try {
                    api("POST", "/rest/v1/refused", new JSONObject().put("blocked_id", friend));
                } catch (Exception e) {
                    if (!String.valueOf(e.getMessage()).contains("23505")) throw e;
                }
                return api("DELETE", "/rest/v1/contacts?contact_id=eq." + friend, null);
            }, x -> showContacts()));
            if (item.getItemId() == 3) {
                EditText why = new EditText(this);
                why.setHint("Raison du signalement");
                new AlertDialog.Builder(this).setTitle("Signaler").setView(why).setNegativeButton("Annuler", null)
                    .setPositiveButton("Envoyer", (d, w) -> run(() -> api("POST", "/rest/v1/reports",
                            new JSONObject().put("reported_id", friend).put("reason", why.getText().toString().trim())),
                        x -> toast("Signalement envoyé"))).show();
            }
            return true;
        });
        menu.show();
    }

    private void confirm(String question, Runnable yes) {
        new AlertDialog.Builder(this).setMessage(question).setNegativeButton("Annuler", null)
            .setPositiveButton("Oui", (d, w) -> yes.run()).show();
    }

    private long version() throws Exception {
        return getPackageManager().getPackageInfo(getPackageName(), 0).versionCode;
    }

    private void checkUpdate() {
        new Thread(() -> {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL("https://api.github.com/repos/sychat07/sychat-android/releases/latest").openConnection();
                c.setConnectTimeout(10000);
                c.setReadTimeout(10000);
                try (Scanner in = new Scanner(c.getInputStream(), "UTF-8")) {
                    String tag = new JSONObject(in.useDelimiter("\\A").next()).getString("tag_name");
                    if (tag.startsWith("b") && Long.parseLong(tag.substring(1)) > version())
                        ui.post(() -> { if (!isFinishing()) confirm("Une mise à jour est disponible. Installer ?", this::download); });
                }
            } catch (Exception ignored) {
                // Pas de réseau : on réessaiera au prochain lancement.
            }
        }).start();
    }

    private void download() {
        DownloadManager dm = getSystemService(DownloadManager.class);
        DownloadManager.Request r = new DownloadManager.Request(Uri.parse("https://github.com/sychat07/sychat-android/releases/latest/download/sychat.apk"));
        r.setTitle("Mise à jour Sychat").setMimeType("application/vnd.android.package-archive");
        r.setDestinationInExternalFilesDir(this, null, "sychat-" + System.currentTimeMillis() + ".apk");
        long wanted = dm.enqueue(r);
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1) != wanted) return;
                unregisterReceiver(this);
                Uri apk = dm.getUriForDownloadedFile(wanted);
                if (apk == null) { toast("Téléchargement échoué"); return; }
                startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(apk, "application/vnd.android.package-archive")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
            }
        };
        IntentFilter filter = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
        else registerReceiver(receiver, filter);
        toast("Téléchargement...");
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
        swipeRight = this::showContacts;
        TextView big = avatar(name);
        big.setTextSize(40);
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(dp(96), dp(96));
        size.gravity = Gravity.CENTER_HORIZONTAL;
        button(p, "←  Retour", DARK).setOnClickListener(v -> showContacts());
        p.addView(big, size);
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
        t.setTextColor(WHITE);
        t.setGravity(Gravity.CENTER);
        int[] colors = {ORANGE, 0xFFEC4899, 0xFF14B8A6, 0xFFF59E0B};
        t.setBackground(round(colors[Math.floorMod(name.hashCode(), colors.length)]));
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
        head.addView(who, new LinearLayout.LayoutParams(0, -2, 1));
        TextView more = new TextView(this);
        more.setText("⋮");
        more.setTextSize(28);
        more.setTextColor(WHITE);
        more.setPadding(dp(16), 0, dp(8), 0);
        more.setOnClickListener(v -> chatMenu(v, friend));
        head.addView(more);
        LinearLayout list = column();
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        p.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout bar = row(p);
        EditText input = field(p, "Message", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        p.removeView(input);
        bar.addView(input, new LinearLayout.LayoutParams(0, -2, 1));
        swipeRight = this::showContacts;
        int id = screen;
        poll = () -> run(() -> new JSONArray(api("GET", "/rest/v1/messages?select=id,sender_id,content,created_at&order=id.desc&limit=100"
                + "&created_at=gt." + prefs.getString("cleared_" + friend, "1970-01-01T00:00:00Z")
                + "&or=(and(sender_id.eq." + me + ",recipient_id.eq." + friend + "),and(sender_id.eq." + friend + ",recipient_id.eq." + me + "))", null)), m -> {
            if (id != screen) return;
            String now = m.toString();
            if (!now.equals(shown)) {
                shown = now;
                if (m.length() > 0) prefs.edit().putLong("last", Math.max(prefs.getLong("last", 0), m.optJSONObject(0).optLong("id"))).apply();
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

    private void bubble(LinearLayout list, JSONObject m) {
        boolean own = m.optString("sender_id").equals(me);
        TextView t = new TextView(this);
        String time = java.time.OffsetDateTime.parse(m.optString("created_at"))
                .atZoneSameInstant(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"));
        t.setText(m.optString("content") + "   " + time);
        t.setTextSize(16);
        t.setTextColor(WHITE);
        t.setBackground(round(own ? ORANGE : DARK));
        t.setPadding(dp(14), dp(9), dp(14), dp(9));
        t.setMaxWidth(dp(270));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.gravity = own ? Gravity.END : Gravity.START;
        lp.topMargin = dp(6);
        list.addView(t, lp);
    }

    @Override
    protected void onStart() { super.onStart(); if (locked && me != null) showLock(); }

    @Override
    protected void onStop() { super.onStop(); locked = me != null && prefs.contains("pin"); }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        return gestures.onTouchEvent(e) || super.dispatchTouchEvent(e);
    }

    @Override
    protected void onPause() { super.onPause(); visible = false; ui.removeCallbacksAndMessages(null); }

    @Override
    protected void onResume() { super.onResume(); visible = true; if (poll != null) poll.run(); }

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
        p.setBackgroundColor(BG);
        setContentView(p);
        swipeLeft = swipeRight = null;
        if (slide != 0) {
            p.setTranslationX(slide * getResources().getDisplayMetrics().widthPixels);
            p.animate().translationX(0).setDuration(220).start();
            slide = 0;
        }
        return p;
    }

    private GradientDrawable round(int color) {
        GradientDrawable d = new GradientDrawable();
        if (color == ORANGE) {
            d.setOrientation(GradientDrawable.Orientation.TL_BR);
            d.setColors(new int[] {0xFF8B5CF6, 0xFF3B82F6});
        } else d.setColor(color);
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
        b.setTextColor(WHITE);
        b.setBackground(round(color));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(50));
        lp.topMargin = dp(10);
        p.addView(b, lp);
        return b;
    }
}
