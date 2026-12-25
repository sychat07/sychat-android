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
import android.media.ThumbnailUtils;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.*;
import android.content.pm.PackageManager;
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
    static int ORANGE = 0xFF00E676;
    static boolean LIGHT;
    static int t(int c) {
        if (!LIGHT) return c;
        switch (c) {
            case 0xFFEDEDED: return 0xFF161616;
            case 0xFF9A9AA2: case 0xFFB8B8C0: case 0xFFB8B8B8: case 0xFF999999: return 0xFF5F636B;
            case 0xFFE6EAF0: return 0xFFD6DBE6;
            default: return 0xFFECEEF2;
        }
    }
    private static int DARK = 0xFF141414, WHITE = 0xFFEDEDED;
    private SharedPreferences ui_;
    boolean picking;
    private boolean pickingBanner;
    private V20 v20;
    private String friendPhoto;
    private Runnable back;
    private final ExecutorService net = Executors.newFixedThreadPool(4);
    /** Dernières réponses, affichées tout de suite pendant qu'on actualise. */
    private final java.util.HashMap<String, Object> memory = new java.util.HashMap<>();
    private final android.util.LruCache<String, Bitmap> circles = new android.util.LruCache<>(60);
    private final Handler ui = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private static int BG = 0xFF000000;
    static boolean visible;
    /** Vérification immédiate quand un signal arrive application ouverte. */
    static volatile Runnable pushNow;
    private Runnable swipeLeft, swipeRight;
    private GestureDetector gestures;
    private int slide;
    volatile String token;
    String me;
    private String peer, peerName, shown;
    int screen;
    private Runnable poll;
    private boolean locked;
    private CancellationSignal fingerprint;
    /** Conversation actuellement à l'écran : pas de notification pour elle. */
    private String screenPeer;
    private final Handler watcher = new Handler(Looper.getMainLooper());
    private JSONObject badgeCache;
    private String myPhoto, myName;
    /** Identifiants en ligne ; null tant que le serveur n'a pas répondu. */
    private java.util.HashSet<String> online;
    private final java.util.HashMap<TextView, String> statusViews = new java.util.HashMap<>();
    private final Runnable presence = new Runnable() {
        @Override public void run() {
            if (me != null && !locked) net.execute(() -> {
                try {
                    api("POST", "/rest/v1/rpc/sychat_ping", new JSONObject());
                    JSONArray a = new JSONArray(api("POST", "/rest/v1/rpc/sychat_online", new JSONObject()));
                    java.util.HashSet<String> now = new java.util.HashSet<>();
                    for (int i = 0; i < a.length(); i++) now.add(a.getJSONObject(i).getString("user_id"));
                    watcher.post(() -> { online = now; for (TextView t : statusViews.keySet()) paintStatus(t); });
                } catch (Exception ignored) { }
            });
            watcher.postDelayed(this, 20000);
        }
    };
    private long badgeCacheTime;
    private final Runnable watch = new Runnable() {
        @Override public void run() {
            if (me != null && !locked) {
                String open = screenPeer;
                net.execute(() -> {
                    try { Notifier.check(MainActivity.this, (path, body) -> api(body == null ? "GET" : "POST", path, body), open); }
                    catch (Exception ignored) { }
                });
            }
            watcher.postDelayed(this, 30000);
        }
    };

    interface Job<T> { T run() throws Exception; }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        v20 = new V20(this);
        prefs = getSharedPreferences("session", MODE_PRIVATE);
        ui_ = getSharedPreferences("ui", MODE_PRIVATE);
        ORANGE = ui_.getInt("accent", 0xFF00E676);
        me = prefs.getString("me", null);
        String mode = ui_.getString("mode", ui_.getBoolean("light", false) ? "light" : "dark");
        LIGHT = mode.equals("light") || (mode.equals("system") && (getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK) != android.content.res.Configuration.UI_MODE_NIGHT_YES);
        BG = LIGHT ? 0xFFFFFFFF : 0xFF000000;
        DARK = t(0xFF141414); WHITE = t(0xFFEDEDED); CARD = t(0xFF121214); MUTED = t(0xFF9A9AA2);
        if (LIGHT) getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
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
        if (jobs.getPendingJob(1) == null || !jobs.getPendingJob(1).isPersisted()) jobs.schedule(new JobInfo.Builder(1, new ComponentName(this, Notifier.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(15 * 60 * 1000).setPersisted(true).build());
        locked = hasLock();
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
        label(p, subtitle, 15, t(0xFF999999));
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
        button(p, "Pas de compte ? Créer un compte", BG).setOnClickListener(v -> showSignup());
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

    private void header(LinearLayout p, int id) {
        publishKey();
        // Header inspiré d'une messagerie minimaliste : profil, marque, recherche.
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(0, dp(2), 0, dp(14));
        p.addView(head, new LinearLayout.LayoutParams(-1, dp(58)));
        TextView myAvatar = avatar(myName == null ? "S" : myName);
        photo(myAvatar, myPhoto);
        myAvatar.setLayoutParams(new LinearLayout.LayoutParams(dp(42), dp(42)));
        myAvatar.setOnClickListener(v -> run(() -> new JSONArray(api("GET", "/rest/v1/profiles?select=pseudo,code&id=eq." + me, null)), a -> {
            if (a.length() > 0) showProfile(a.optJSONObject(0).optString("pseudo"), a.optJSONObject(0).optString("code"));
        }));
        myAvatar.setForeground(onlineDot());
        head.addView(myAvatar);
        run(() -> new JSONArray(api("GET", "/rest/v1/profiles?select=pseudo,avatar&id=eq." + me, null)), a -> {
            JSONObject o = a.optJSONObject(0);
            if (id != screen || o == null) return;
            myName = o.optString("pseudo", "S");
            myPhoto = o.isNull("avatar") ? null : o.optString("avatar");
            if (myPhoto == null && !myName.isEmpty()) myAvatar.setText(myName.substring(0, 1).toUpperCase());
            photo(myAvatar, myPhoto);
        });
        TextView brand = new TextView(this);
        brand.setText("SYCHAT");
        brand.setTextSize(25);
        brand.setLetterSpacing(.08f);
        brand.setTypeface(android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD));
        brand.setTextColor(WHITE);
        brand.setGravity(Gravity.CENTER);
        head.addView(brand, new LinearLayout.LayoutParams(0, -1, 1));
        IconView search = new IconView(this, "search", WHITE);
        search.setOnClickListener(v -> addFriend());
        head.addView(search, new LinearLayout.LayoutParams(dp(44), dp(44)));
    }

    private void showContacts() {
        if (locked) return;
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[] {"android.permission.POST_NOTIFICATIONS"}, 1);
        peer = null;
        LinearLayout p = page();
        int id = screen;

        header(p, id);

        tabs(p, false);

        LinearLayout requestBox = column();
        p.addView(requestBox, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout list = column();
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(list);
        p.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        // Bouton flottant centré, comme sur la référence Session.
        LinearLayout bottom = new LinearLayout(this);
        bottom.setGravity(Gravity.CENTER);
        bottom.setPadding(0, dp(10), 0, dp(4));
        p.addView(bottom, new LinearLayout.LayoutParams(-1, dp(78)));
        TextView plus = new TextView(this);
        plus.setText("+");
        plus.setTextSize(38);
        plus.setTextColor(0xFF07130F);
        plus.setGravity(Gravity.CENTER);
        plus.setBackground(round(ORANGE));
        plus.setElevation(dp(5));
        bottom.addView(plus, new LinearLayout.LayoutParams(dp(58), dp(58)));
        plus.setOnClickListener(v -> showQuickActions());

        poll = () -> run(() -> new JSONArray(api("POST", "/rest/v1/rpc/message_requests", new JSONObject())), r -> {
            if (id != screen) return;
            requestBox.removeAllViews();
            for (int i = 0; i < r.length(); i++) request(requestBox, r.optJSONObject(i));
            ui.removeCallbacks(poll);
            ui.postDelayed(poll, 5000);
        });
        poll.run();

                cached("contacts", () -> {
            JSONArray contacts = new JSONArray(api("GET", "/rest/v1/contacts?select=contact_id&owner_id=eq." + me, null));
            JSONArray hidden = new JSONArray();
            try { hidden = new JSONArray(api("GET", "/rest/v1/conversation_hidden?select=other_user_id&user_id=eq." + me, null)); }
            catch (Exception ignored) { }
            java.util.HashSet<String> hiddenIds = new java.util.HashSet<>();
            for (int h = 0; h < hidden.length(); h++) hiddenIds.add(hidden.optJSONObject(h).optString("other_user_id"));
            StringBuilder ids = new StringBuilder();
            for (int i = 0; i < contacts.length(); i++) {
                String friendId = contacts.optJSONObject(i).optString("contact_id");
                if (friendId.isEmpty() || hiddenIds.contains(friendId)) continue;
                if (ids.length() > 0) ids.append(',');
                ids.append(friendId);
            }
            if (ids.length() == 0) return new JSONArray();
            return new JSONArray(api("GET", "/rest/v1/profiles?select=id,pseudo,code,avatar&id=in.(" + ids + ")&order=pseudo.asc", null));
        }, contacts -> {
            if (id != screen) return;
            list.removeAllViews();
            if (contacts.length() == 0) {
                LinearLayout empty = column();
                empty.setGravity(Gravity.CENTER);
                empty.setPadding(dp(24), dp(90), dp(24), dp(30));
                label(empty, "Aucune conversation", 20, WHITE);
                label(empty, "Ajoute tes amis pour commencer à discuter. Seuls tes contacts apparaîtront ici.", 14, 0xFF8994A3);
                TextView add = label(empty, "Ajouter un contact  +", 15, ORANGE);
                add.setPadding(0, dp(22), 0, dp(12));
                add.setOnClickListener(v -> addFriend());
                list.addView(empty, new LinearLayout.LayoutParams(-1, -2));
                return;
            }
            for (int i = 0; i < contacts.length(); i++) {
                JSONObject o = contacts.optJSONObject(i);
                if (o == null) continue;
                String name = o.optString("pseudo", "Utilisateur");
                String friend = o.optString("id");
                String pic = o.optString("avatar");
                LinearLayout item = new LinearLayout(this);
                item.setGravity(Gravity.CENTER_VERTICAL);
                item.setPadding(dp(4), dp(12), dp(4), dp(12));
                list.addView(item, new LinearLayout.LayoutParams(-1, -2));
                TextView face = avatar(name);
                photo(face, pic);
                item.addView(face);
                LinearLayout texts = column();
                texts.setPadding(dp(14), 0, 0, 0);
                nameLine(texts, friend, name, 16, false);
                TextView state = statusLine(texts, friend);
                state.setGravity(Gravity.START);
                dot(state, face);
                item.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
                IconView more = new IconView(this, "more", 0xFF9A9A9A);
                item.addView(more, new LinearLayout.LayoutParams(dp(34), dp(44)));
                more.setOnClickListener(v -> chatMenu(v, friend));
                item.setOnLongClickListener(v -> { chatMenu(v, friend); return true; });
                item.setOnClickListener(v -> { friendPhoto = pic; showChat(friend, name); });
                View line = new View(this);
                line.setBackgroundColor(t(0xFF202020));
                LinearLayout.LayoutParams lineLp = new LinearLayout.LayoutParams(-1, dp(1));
                lineLp.leftMargin = dp(58);
                list.addView(line, lineLp);
            }
        });
    }

    private void addFriend() {
        EditText code = new EditText(this);
        code.setHint("ID Sychat de ton ami");
        new Popup(this).setTitle("Nouvelle discussion").setView(code)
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
        int[] ids = {1, 4, 2, 3};
        new V20.Menu(this).setTitle("Conversation").setItems(new String[] {"Supprimer la conversation", "Supprimer le contact", "Bloquer", "Signaler"}, (menu, which) -> {
            int choice = ids[which];
            if (choice == 1) confirm("Supprimer définitivement cette conversation de ton compte ? Elle ne sera plus visible sur tes appareils. L’autre personne conservera sa copie.", () -> {
                run(() -> {
                    String now = java.time.Instant.now().toString();
                    apiUpsert("/rest/v1/conversation_hidden?on_conflict=user_id,other_user_id",
                            new JSONObject().put("user_id", me).put("other_user_id", friend).put("hidden_at", now));
                    prefs.edit().putString("cleared_" + friend, now).apply();
                    try { rpc("remove_contact", new JSONObject().put("p_id", friend)); } catch (Exception ignored) {}
                    return null;
                }, x -> { toast("Conversation supprimée de ton compte"); showContacts(); });
            });
            if (choice == 4) confirm("Supprimer ce contact de ta liste ?", () ->
                run(() -> rpc("remove_contact", new JSONObject().put("p_id", friend)), x -> showContacts()));
            if (choice == 2) confirm("Bloquer cette personne ?", () -> run(() -> {
                try {
                    api("POST", "/rest/v1/refused", new JSONObject().put("blocked_id", friend));
                } catch (Exception e) {
                    if (!String.valueOf(e.getMessage()).contains("23505")) throw e;
                }
                return api("DELETE", "/rest/v1/contacts?contact_id=eq." + friend, null);
            }, x -> showContacts()));
            if (choice == 3) {
                EditText why = new EditText(this);
                why.setHint("Raison du signalement");
                new Popup(this).setTitle("Signaler").setView(why).setNegativeButton("Annuler", null)
                    .setPositiveButton("Envoyer", (d, w) -> run(() -> api("POST", "/rest/v1/reports",
                            new JSONObject().put("reported_id", friend).put("reason", why.getText().toString().trim())),
                        x -> toast("Signalement envoyé"))).show();
            }
        }).setNegativeButton("Annuler", null).show();
    }

    void confirm(String question, Runnable yes) {
        new Popup(this).setMessage(question).setNegativeButton("Annuler", null)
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
            Button b = button(choices, accept ? "Accepter" : "Refuser", accept ? ORANGE : t(0xFF333333));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(46), 1);
            lp.setMargins(dp(4), 0, dp(4), 0);
            b.setLayoutParams(lp);
            b.setOnClickListener(v -> run(() -> accept
                    ? api("POST", "/rest/v1/contacts", new JSONObject().put("contact_id", friend))
                    : api("POST", "/rest/v1/refused", new JSONObject().put("blocked_id", friend)),
                x -> { if (accept) { friendPhoto = null; showChat(friend, name); } else showContacts(); }));
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(10);
        boxes.addView(box, lp);
    }

    private void showProfile(String name, String code) {
        LinearLayout p = column();
        LinearLayout outer = page();
        back = this::showContacts;
        int id = screen;
        ScrollView scroll = new ScrollView(this);
        scroll.addView(p);
        outer.addView(scroll, new LinearLayout.LayoutParams(-1, -1));
        LinearLayout profileHead = row(p);
        TextView profileBack = label(profileHead, "‹", 30, WHITE);
        profileBack.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(44)));
        profileBack.setOnClickListener(v -> showContacts());
        TextView profileHeadTitle = label(profileHead, "PROFIL", 12, 0xFF8994A3);
        profileHeadTitle.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        profileHeadTitle.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        ImageView banner = new ImageView(this);
        banner.setScaleType(ImageView.ScaleType.CENTER_CROP);
        GradientDrawable shape = round(DARK);
        shape.setCornerRadius(dp(32));
        banner.setBackground(shape);
        banner.setClipToOutline(true);
        p.addView(banner, new LinearLayout.LayoutParams(-1, dp(140)));
        p.setTranslationY(getResources().getDisplayMetrics().heightPixels);
        p.animate().translationY(0).setDuration(380).setInterpolator(new android.view.animation.DecelerateInterpolator(2f)).start();
        TextView big = avatar(name);
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(dp(96), dp(96));
        size.gravity = Gravity.CENTER_HORIZONTAL;
        size.topMargin = -dp(48);
        p.addView(big, size);
        nameLine(p, me, name, 24, true);
        label(p, "ID " + code, 13, ORANGE);
        TextView mine = label(p, "", 15, WHITE);
        mine.setBackground(round(DARK));
        mine.setPadding(dp(18), dp(10), dp(18), dp(10));
        mine.setVisibility(View.GONE);
        run(() -> new JSONArray(api("GET", "/rest/v1/profiles?select=status_text&id=eq." + me, null)), r -> {
            JSONObject o = r.optJSONObject(0);
            if (o == null || o.isNull("status_text") || o.optString("status_text").isEmpty()) return;
            mine.setText(o.optString("status_text"));
            mine.setVisibility(View.VISIBLE);
        });
        TextView bioView = label(p, "", 14, t(0xFFB8B8C0));
        section(p, "badges du profil");
        LinearLayout badgeRow = column();
        p.addView(badgeRow, new LinearLayout.LayoutParams(-1, -2));
        label(badgeRow, "Chargement des badges...", 13, 0xFF8994A3).setGravity(Gravity.START);
        run(() -> {
            JSONArray owned = new JSONArray(api("GET", "/rest/v1/user_badges?select=badge_key,awarded_at&user_id=eq." + me + "&order=awarded_at.asc", null));
            JSONArray defs = new JSONArray(api("GET", "/rest/v1/badge_definitions?select=badge_key,name,description,color", null));
            return new JSONArray().put(owned).put(defs);
        }, data -> {
            if (id != screen) return;
            badgeRow.removeAllViews();
            JSONArray owned = data.optJSONArray(0), defs = data.optJSONArray(1);
            if (owned == null || owned.length() == 0) {
                label(badgeRow, "Aucun badge pour le moment", 13, 0xFF8994A3).setGravity(Gravity.START);
                return;
            }
            for (int bi = 0; bi < owned.length(); bi++) {
                String key = owned.optJSONObject(bi).optString("badge_key");
                for (int di = 0; defs != null && di < defs.length(); di++) {
                    JSONObject def = defs.optJSONObject(di);
                    if (!key.equals(def.optString("badge_key"))) continue;
                    miniBadge(badgeRow, def, key);
                }
            }
        });
        IconView pen = new IconView(this, "edit", WHITE);
        pen.setBackground(round(DARK));
        LinearLayout.LayoutParams penPlace = new LinearLayout.LayoutParams(dp(44), dp(44));
        penPlace.rightMargin = dp(8);
        profileHead.addView(pen, penPlace);
        IconView profileSettings = new IconView(this, "settings", WHITE);
        profileSettings.setBackground(round(DARK));
        profileSettings.setOnClickListener(v -> showSettings());
        profileHead.addView(profileSettings, new LinearLayout.LayoutParams(dp(44), dp(44)));
        pen.setOnClickListener(z -> new V20.Menu(this).setTitle("Modifier")
            .setItems(new String[] {"Statut", "Bio", "Photo", "Bannière", "Pseudo", "Copier l’ID"}, (dd, which) -> {
                if (which == 0) editStatus();
                if (which == 1) {
            EditText input = new EditText(this);
            input.setText(bioView.getText());
            input.setHint("Parle un peu de toi (160 caractères)");
            input.setFilters(new android.text.InputFilter[] {new android.text.InputFilter.LengthFilter(160)});
            new Popup(this).setTitle("Bio").setView(input).setNegativeButton("Annuler", null)
                .setPositiveButton("Enregistrer", (d, w) -> run(() -> api("PATCH", "/rest/v1/profiles?id=eq." + me,
                        new JSONObject().put("bio", input.getText().toString().trim())),
                    x -> { toast("Bio enregistrée"); showProfile(name, code); })).show();
                }
                if (which == 2) pick(false);
                if (which == 3) pick(true);
                if (which == 4) {
            EditText input = new EditText(this);
            input.setText(name);
            new Popup(this).setTitle("Pseudo").setView(input).setNegativeButton("Annuler", null)
                .setPositiveButton("OK", (d, w) -> {
                    String n = input.getText().toString().trim();
                    if (n.length() < 3 || n.length() > 20) { toast("Pseudo : 3 à 20 caractères"); return; }
                    run(() -> api("PATCH", "/rest/v1/profiles?id=eq." + me, new JSONObject().put("pseudo", n)), x -> showProfile(n, code));
                }).show();
                }
                if (which == 5) {
                    getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("ID Sychat", code));
                    toast("ID copié");
                }
            }).show());
        run(() -> new JSONArray(api("GET", "/rest/v1/profiles?select=avatar,banner,bio&id=eq." + me, null)), a -> {
            JSONObject o = a.optJSONObject(0);
            if (id != screen || o == null) return;
            photo(big, o.optString("avatar"));
            Bitmap b = bitmap(o.optString("banner"));
            if (b != null) banner.setImageBitmap(b);
            bioView.setText(o.isNull("bio") ? "" : o.optString("bio"));
        });
        section(p, "application");
        run(() -> new JSONArray(api("GET", "/rest/v1/user_roles?select=role&user_id=eq." + me, null)), roles -> {
            for (int i = 0; i < roles.length(); i++) {
                if ("admin".equals(roles.optJSONObject(i).optString("role"))) {
                    option(p, "Administration Sychat", this::showAdminPanel);
                    break;
                }
            }
        });
        option(p, ui_.getBoolean("notif", true) ? "Notifications : oui" : "Notifications : non", () -> {
            ui_.edit().putBoolean("notif", !ui_.getBoolean("notif", true)).apply();
            showProfile(name, code);
        });
    }

    String rpc(String function, JSONObject body) throws Exception {
        return api("POST", "/rest/v1/rpc/" + function, body);
    }


    private static int CARD = 0xFF121214, MUTED = 0xFF9A9AA2;

    TextView text(LinearLayout p, String value, int size, int color) {
        TextView t = label(p, value, size, color);
        t.setGravity(Gravity.START);
        return t;
    }

    private void bold(TextView t) {
        t.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD));
    }

    private LinearLayout card(LinearLayout parent) {
        LinearLayout c = column();
        c.setBackground(round(CARD));
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(10);
        parent.addView(c, lp);
        return c;
    }

    /** En-tête fixe (retour + titre) puis contenu défilant. */
    private LinearLayout adminPage(String title, Runnable previous) {
        LinearLayout p = page();
        back = previous;
        LinearLayout head = row(p);
        IconView arrow = new IconView(this, "back", WHITE);
        arrow.setBackground(round(CARD));
        arrow.setOnClickListener(v -> previous.run());
        head.addView(arrow, new LinearLayout.LayoutParams(dp(44), dp(44)));
        TextView t = label(head, title, 22, WHITE);
        bold(t);
        t.setPadding(dp(14), 0, 0, 0);
        LinearLayout content = column();
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(content);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, 0, 1);
        lp.topMargin = dp(8);
        p.addView(scroll, lp);
        return content;
    }

    private LinearLayout entry(LinearLayout parent, View lead, String title, String subtitle, Runnable action) {
        LinearLayout c = card(parent);
        c.setOrientation(LinearLayout.HORIZONTAL);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.addView(lead, new LinearLayout.LayoutParams(dp(46), dp(46)));
        LinearLayout info = column();
        info.setPadding(dp(14), 0, dp(8), 0);
        bold(text(info, title, 16, WHITE));
        text(info, subtitle, 13, MUTED);
        c.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
        if (action != null) {
            c.addView(new IconView(this, "chevron", MUTED), new LinearLayout.LayoutParams(dp(24), dp(24)));
            c.setForeground(pressable(0));
            c.setOnClickListener(v -> action.run());
        }
        return c;
    }

    private View tileIcon(String kind) {
        IconView i = new IconView(this, kind, ORANGE);
        i.setBackground(round(t(0xFF1E1E22)));
        return i;
    }

    private TextView stat(LinearLayout parent, String title, int leftMargin) {
        LinearLayout c = column();
        c.setBackground(round(CARD));
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        lp.leftMargin = leftMargin;
        parent.addView(c, lp);
        TextView value = text(c, "...", 28, WHITE);
        bold(value);
        text(c, title, 13, MUTED);
        return value;
    }

    private TextView statusLine(LinearLayout parent, String userId) {
        TextView t = label(parent, "", 13, 0xFF8A8A8A);
        statusViews.put(t, userId);
        paintStatus(t);
        return t;
    }

    private final java.util.HashMap<TextView, View> statusFaces = new java.util.HashMap<>();

    private void dot(TextView status, View face) {
        statusFaces.put(status, face);
        paintStatus(status);
    }

    /** Petit point vert en bas à droite de la photo. */
    private android.graphics.drawable.Drawable onlineDot() {
        return new android.graphics.drawable.Drawable() {
            private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override public void draw(Canvas c) {
                android.graphics.Rect b = getBounds();
                float r = b.width() * .13f, x = b.right - r * 1.3f, y = b.bottom - r * 1.3f;
                paint.setColor(BG);
                c.drawCircle(x, y, r * 1.35f, paint);
                paint.setColor(0xFF3DDC84);
                c.drawCircle(x, y, r, paint);
            }
            @Override public void setAlpha(int alpha) { }
            @Override public void setColorFilter(android.graphics.ColorFilter filter) { }
            @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
        };
    }

    private void paintStatus(TextView t) {
        if (online == null) return;
        boolean here = online.contains(statusViews.get(t));
        t.setText(here ? "En ligne" : "Hors ligne");
        t.setTextColor(here ? 0xFF3DDC84 : 0xFF8A8A8A);
        View face = statusFaces.get(t);
        if (face != null) face.setForeground(here ? onlineDot() : null);
    }

    /** Pseudo suivi des badges de la personne. */
    private LinearLayout nameLine(LinearLayout parent, String userId, String name, int size, boolean centered) {
        LinearLayout line = new LinearLayout(this);
        line.setGravity(centered ? Gravity.CENTER : Gravity.CENTER_VERTICAL);
        parent.addView(line, new LinearLayout.LayoutParams(-1, -2));
        TextView t = new TextView(this);
        t.setText(name);
        t.setTextSize(size);
        t.setTextColor(WHITE);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setMaxWidth(dp(170));
        bold(t);
        line.addView(t, new LinearLayout.LayoutParams(-2, -2));
        if (badgeCache != null) addBadges(line, userId, size);
        if (badgeCache == null || System.currentTimeMillis() - badgeCacheTime > 60000) {
            boolean empty = badgeCache == null;
            run(this::loadBadges, cache -> {
                badgeCache = cache;
                if (empty) addBadges(line, userId, size);
            });
        }
        return line;
    }

    private JSONObject loadBadges() throws Exception {
        JSONArray defs = new JSONArray(api("GET", "/rest/v1/badge_definitions?select=badge_key,name,color", null));
        JSONArray owned = new JSONArray(api("GET", "/rest/v1/user_badges?select=user_id,badge_key&order=awarded_at.asc&limit=1000", null));
        JSONObject byKey = new JSONObject(), users = new JSONObject();
        for (int i = 0; i < defs.length(); i++) byKey.put(defs.getJSONObject(i).getString("badge_key"), defs.getJSONObject(i));
        for (int i = 0; i < owned.length(); i++) {
            JSONObject def = byKey.optJSONObject(owned.getJSONObject(i).getString("badge_key"));
            if (def == null) continue;
            String user = owned.getJSONObject(i).getString("user_id");
            if (!users.has(user)) users.put(user, new JSONArray());
            users.getJSONArray(user).put(def);
        }
        badgeCacheTime = System.currentTimeMillis();
        return users;
    }

    private void addBadges(LinearLayout line, String userId, int size) {
        JSONArray badges = badgeCache == null ? null : badgeCache.optJSONArray(userId);
        if (badges == null) return;
        for (int i = 0; i < badges.length() && i < 4; i++) {
            JSONObject b = badges.optJSONObject(i);
            String key = b.optString("badge_key"), title = b.optString("name");
            BadgeGlyph glyph = new BadgeGlyph(this, key, parseBadgeColor(b.optString("color"), key));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(size + 4), dp(size + 4));
            lp.leftMargin = dp(5);
            glyph.setOnClickListener(v -> toast(title));
            line.addView(glyph, lp);
        }
    }

    /** Profil d'une autre personne, ouvert depuis une conversation. */
    /** Avatar avec une bulle de statut personnalisée, façon Discord. */
    private FrameLayout avatarStatus(String userId, View face, int sizeDp) {
        FrameLayout wrap = new FrameLayout(this);
        wrap.addView(face, new FrameLayout.LayoutParams(-1, -1));
        TextView bubble = new TextView(this);
        bubble.setTextSize(9);
        bubble.setTextColor(0xFFFFFFFF);
        bubble.setSingleLine(true);
        bubble.setMaxWidth(dp(118));
        bubble.setEllipsize(android.text.TextUtils.TruncateAt.END);
        bubble.setPadding(dp(7), dp(3), dp(7), dp(3));
        bubble.setBackground(round(0xE629292F));
        bubble.setElevation(dp(5));
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
        bp.rightMargin = -dp(28);
        bp.bottomMargin = -dp(5);
        wrap.addView(bubble, bp);
        bubble.setVisibility(View.GONE);
        run(() -> {
            JSONArray a = new JSONArray(api("GET", "/rest/v1/profiles?select=status_text&id=eq." + userId, null));
            return a.length() > 0 && !a.optJSONObject(0).isNull("status_text")
                    ? a.optJSONObject(0).optString("status_text") : "";
        }, status -> {
            String value = String.valueOf(status).trim();
            if (!value.isEmpty()) {
                bubble.setText(value);
                bubble.setVisibility(View.VISIBLE);
                bubble.setAlpha(0f);
                bubble.setScaleX(.85f);
                bubble.setScaleY(.85f);
                bubble.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(220).start();
            }
        });
        return wrap;
    }


    /** Dialogues SyChat : cartes sombres, arrondies et cohérentes avec l'application. */
    private static final class Popup {
        private final Context context;
        private String title, message;
        private View custom;
        private String positive, negative, neutral;
        private android.content.DialogInterface.OnClickListener positiveAction, negativeAction, neutralAction, itemAction;
        private String[] items;
        Popup(Context context) { this.context = context; }
        Popup setTitle(String value) { title = value; return this; }
        Popup setMessage(String value) { message = value; return this; }
        Popup setView(View value) { custom = value; return this; }
        Popup setPositiveButton(String label, android.content.DialogInterface.OnClickListener listener) {
            positive = label; positiveAction = listener; return this;
        }
        Popup setNegativeButton(String label, android.content.DialogInterface.OnClickListener listener) {
            negative = label; negativeAction = listener; return this;
        }
        Popup setNeutralButton(String label, android.content.DialogInterface.OnClickListener listener) {
            neutral = label; neutralAction = listener; return this;
        }
        Popup setItems(String[] values, android.content.DialogInterface.OnClickListener listener) {
            items = values; itemAction = listener; return this;
        }
        Dialog show() {
            Dialog dialog = new Dialog(context);
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
            LinearLayout card = new LinearLayout(context);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(0, dp(context, 20), 0, dp(context, 12));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(LIGHT ? 0xFFF7F7FA : 0xFF1B1B1F);
            bg.setCornerRadius(dp(context, 24));
            card.setBackground(bg);
            card.setElevation(dp(context, 12));
            if (title != null && !title.isEmpty()) {
                TextView heading = new TextView(context);
                heading.setText(title); heading.setTextSize(19);
                heading.setTypeface(android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD));
                heading.setTextColor(LIGHT ? 0xFF17171A : 0xFFEDEDED);
                heading.setPadding(dp(context, 20), 0, dp(context, 20), dp(context, 8));
                card.addView(heading);
            }
            if (message != null && !message.isEmpty()) {
                TextView body = new TextView(context);
                body.setText(message); body.setTextSize(15);
                body.setTextColor(LIGHT ? 0xFF55555D : 0xFFB8B8C0);
                body.setPadding(dp(context, 20), dp(context, 4), dp(context, 20), dp(context, 14));
                card.addView(body);
            }
            if (custom != null) {
                if (custom.getParent() instanceof android.view.ViewGroup)
                    ((android.view.ViewGroup) custom.getParent()).removeView(custom);
                LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2);
                cp.setMargins(dp(context, 18), dp(context, 6), dp(context, 18), dp(context, 10));
                card.addView(custom, cp);
            }
            if (items != null) {
                for (int i = 0; i < items.length; i++) {
                    final int index = i;
                    TextView choice = new TextView(context);
                    choice.setText(items[i]); choice.setTextSize(16);
                    choice.setTextColor(LIGHT ? 0xFF202027 : 0xFFEDEDED);
                    choice.setGravity(Gravity.CENTER_VERTICAL);
                    choice.setPadding(dp(context, 20), 0, dp(context, 20), 0);
                    card.addView(choice, new LinearLayout.LayoutParams(-1, dp(context, 52)));
                    choice.setBackground(new android.graphics.drawable.RippleDrawable(
                            android.content.res.ColorStateList.valueOf(0x22FFFFFF), null, null));
                    choice.setOnClickListener(v -> {
                        dialog.dismiss();
                        if (itemAction != null) itemAction.onClick(dialog, index);
                    });
                    if (i + 1 < items.length) {
                        View divider = new View(context);
                        divider.setBackgroundColor(LIGHT ? 0xFFE5E5EA : 0xFF303036);
                        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(-1, dp(context, 1));
                        dl.setMargins(dp(context, 18), 0, dp(context, 18), 0);
                        card.addView(divider, dl);
                    }
                }
            }
            if (positive != null || negative != null || neutral != null) {
                LinearLayout actions = new LinearLayout(context);
                actions.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
                actions.setPadding(dp(context, 12), dp(context, 8), dp(context, 12), 0);
                card.addView(actions, new LinearLayout.LayoutParams(-1, dp(context, 48)));
                if (negative != null) addAction(context, actions, negative, false, dialog, negativeAction);
                if (neutral != null) addAction(context, actions, neutral, false, dialog, neutralAction);
                if (positive != null) addAction(context, actions, positive, true, dialog, positiveAction);
            }
            dialog.setContentView(card);
            Window window = dialog.getWindow();
            if (window != null) {
                window.setBackgroundDrawableResource(android.R.color.transparent);
                window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
                WindowManager.LayoutParams lp = window.getAttributes();
                lp.width = -1; lp.height = -2; lp.gravity = Gravity.CENTER; lp.dimAmount = .62f;
                window.setAttributes(lp);
            }
            dialog.show();
            if (dialog.getWindow() != null) dialog.getWindow().setLayout(-1, -2);
            card.setAlpha(0f); card.setScaleX(.96f); card.setScaleY(.96f);
            card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(180).start();
            return dialog;
        }
        private static void addAction(Context c, LinearLayout row, String label, boolean primary,
                                       Dialog dialog, android.content.DialogInterface.OnClickListener action) {
            TextView button = new TextView(c);
            button.setText(label); button.setTextSize(14);
            button.setTypeface(android.graphics.Typeface.create("sans-serif-medium", 0));
            button.setTextColor(primary ? (LIGHT ? 0xFF087F5B : ORANGE) : (LIGHT ? 0xFF666670 : 0xFFB8B8C0));
            button.setGravity(Gravity.CENTER); button.setPadding(dp(c, 12), 0, dp(c, 12), 0);
            row.addView(button, new LinearLayout.LayoutParams(-2, -1));
            button.setOnClickListener(v -> {
                dialog.dismiss();
                if (action != null) action.onClick(dialog, -1);
            });
        }
        private static int dp(Context c, int value) {
            return Math.round(value * c.getResources().getDisplayMetrics().density);
        }
    }

    private void showUser(String userId, Runnable previous) {
        if (locked) return;
        LinearLayout p = adminPage("Profil", previous);
        int id = screen;
        TextView loading = label(p, "Chargement...", 14, MUTED);
        run(() -> new JSONArray()
                .put(new JSONArray(api("GET", "/rest/v1/profiles?select=pseudo,code,avatar,banner,bio&id=eq." + userId, null)))
                .put(new JSONArray(api("GET", "/rest/v1/badge_definitions?select=badge_key,name,description,color", null)))
                .put(new JSONArray(api("GET", "/rest/v1/user_badges?select=badge_key&user_id=eq." + userId + "&order=awarded_at.asc", null))), data -> {
            if (id != screen) return;
            JSONObject user = data.optJSONArray(0).optJSONObject(0);
            if (user == null) { loading.setText("Profil introuvable"); return; }
            p.removeView(loading);
            String name = user.optString("pseudo", "Utilisateur");
            ImageView banner = new ImageView(this);
            banner.setScaleType(ImageView.ScaleType.CENTER_CROP);
            banner.setBackground(round(CARD));
            banner.setClipToOutline(true);
            Bitmap picture = bitmap(user.optString("banner"));
            if (picture != null) banner.setImageBitmap(picture);
            p.addView(banner, new LinearLayout.LayoutParams(-1, dp(120)));
            TextView big = avatar(name.isEmpty() ? "?" : name);
            photo(big, user.optString("avatar"));
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(dp(96), dp(96));
            size.gravity = Gravity.CENTER_HORIZONTAL;
            size.topMargin = -dp(48);
            p.addView(avatarStatus(userId, big, 96), size);
            nameLine(p, userId, name, 24, true);
            dot(statusLine(p, userId), big);
            label(p, "ID " + user.optString("code"), 13, ORANGE);
            String bio = user.isNull("bio") ? "" : user.optString("bio");
            TextView mood = label(p, "", 15, ORANGE);
            run(() -> new JSONArray(api("GET", "/rest/v1/profiles?select=status_text&id=eq." + userId, null)),
                r -> { if (r.length() > 0 && !r.optJSONObject(0).isNull("status_text")) mood.setText(r.optJSONObject(0).optString("status_text")); });
            section(p, "Bio");
            text(card(p), bio.isEmpty() ? "Pas encore de bio." : bio, 15, bio.isEmpty() ? MUTED : WHITE);
            section(p, "Badges");
            JSONArray defs = data.optJSONArray(1), owned = data.optJSONArray(2);
            if (owned.length() == 0) text(p, "Aucun badge.", 14, MUTED);
            for (int i = 0; i < owned.length(); i++) {
                String key = owned.optJSONObject(i).optString("badge_key");
                for (int j = 0; j < defs.length(); j++) {
                    JSONObject d = defs.optJSONObject(j);
                    if (key.equals(d.optString("badge_key")))
                        miniBadge(p, d, key);
                }
            }
        });
    }

    private void registerPush() {
        if (!App.push || me == null) return;
        com.google.firebase.messaging.FirebaseMessaging.getInstance().getToken().addOnSuccessListener(value -> net.execute(() -> {
            try { rpc("sychat_register_device", new JSONObject().put("p_token", value)); } catch (Exception ignored) { }
        }));
    }

    /** Demande au serveur de réveiller les destinataires. Un échec ne bloque pas l'envoi. */
    private void push(String kind, String target) {
        new Thread(() -> {
            try { http("POST", "/functions/v1/push", new JSONObject().put(kind, target)); } catch (Exception ignored) { }
        }).start();
    }

    private void showAdminPanel() {
        LinearLayout p = adminPage("Administration", this::showContacts);
        int id = screen;
        LinearLayout stats = row(p);
        TextView users = stat(stats, "Utilisateurs", 0);
        TextView open = stat(stats, "Signalements à traiter", dp(10));
        section(p, "Gestion");
        entry(p, tileIcon("group"), "Utilisateurs", "Profils, rôles et badges", this::showAdminUsers);
        entry(p, tileIcon("flag"), "Signalements", "Lire et traiter les alertes", () -> showAdminReports(true));
        entry(p, tileIcon("group"), "Boosts", "Modifier le prix mensuel", v20::editPrice);
        entry(p, tileIcon("flag"), "Demandes de Boost", "Paiements à vérifier et activer", this::showBoostRequests);
        // La base refuse de toute façon les données aux non-administrateurs.
        run(() -> new JSONArray(api("GET", "/rest/v1/user_roles?select=role&user_id=eq." + me, null)), roles -> {
            boolean admin = false;
            for (int i = 0; i < roles.length(); i++)
                if ("admin".equals(roles.optJSONObject(i).optString("role"))) admin = true;
            if (!admin && id == screen) { toast("Accès administrateur refusé"); showContacts(); }
        });
        cached("admin_count", () -> new JSONArray(api("GET", "/rest/v1/profiles?select=id&limit=1000", null)), a -> {
            if (id == screen) users.setText(String.valueOf(a.length()));
        });
        cached("reports", this::loadReports, a -> {
            if (id != screen) return;
            int count = 0;
            for (int i = 0; i < a.length(); i++) if (isPending(a.optJSONObject(i))) count++;
            open.setText(String.valueOf(count));
        });
    }

    private void showAdminUsers() {
        LinearLayout p = adminPage("Utilisateurs", this::showAdminPanel);
        int id = screen;
        EditText search = field(p, "Rechercher un pseudo ou un ID", InputType.TYPE_CLASS_TEXT);
        LinearLayout list = column();
        p.addView(list, new LinearLayout.LayoutParams(-1, -2));
        text(list, "Chargement...", 14, MUTED);
        JSONArray[] data = {new JSONArray()};
        Runnable draw = () -> {
            list.removeAllViews();
            String wanted = search.getText().toString().trim().toLowerCase(java.util.Locale.FRANCE);
            for (int i = 0; i < data[0].length(); i++) {
                JSONObject u = data[0].optJSONObject(i);
                if (u == null) continue;
                String name = u.optString("pseudo", "Utilisateur"), code = u.optString("code");
                if (!(name + " " + code).toLowerCase(java.util.Locale.FRANCE).contains(wanted)) continue;
                entry(list, avatar(name.isEmpty() ? "?" : name), name, "ID " + code, () -> showAdminUser(u));
            }
            if (list.getChildCount() == 0) text(list, "Aucun utilisateur trouvé.", 14, MUTED);
        };
        search.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence c, int a, int b, int d) {}
            public void onTextChanged(CharSequence c, int a, int b, int d) { draw.run(); }
            public void afterTextChanged(android.text.Editable e) {}
        });
        cached("admin_users", () -> new JSONArray(api("GET",
                "/rest/v1/profiles?select=id,pseudo,code,bio&order=pseudo.asc&limit=200", null)), users -> {
            if (id != screen) return;
            data[0] = users;
            draw.run();
        });
    }

    private void showAdminUser(JSONObject user) {
        String uid = user.optString("id"), name = user.optString("pseudo", "Utilisateur");
        if (uid.isEmpty()) return;
        LinearLayout p = adminPage("Fiche utilisateur", this::showAdminUsers);
        int id = screen;
        String bio = user.isNull("bio") ? "" : user.optString("bio");
        entry(p, avatar(name.isEmpty() ? "?" : name), name, "ID " + user.optString("code"), null);
        if (!bio.isEmpty()) text(card(p), bio, 14, WHITE);

        if (!uid.equals(me)) {
            section(p, "Rôle");
            for (boolean on : new boolean[] {true, false}) {
                String label = on ? "Promouvoir modérateur" : "Retirer le rôle modérateur";
                button(p, label, CARD).setOnClickListener(v -> confirm(label + " : " + name + " ?", () ->
                    run(() -> rpc("sychat_set_moderator", new JSONObject().put("p_user", uid).put("p_on", on)),
                        x -> toast(on ? name + " est maintenant modérateur" : "Rôle modérateur retiré"))));
            }
        }

        section(p, "Boosts");
        button(p, "Abonnement et Boosts", CARD).setOnClickListener(v -> v20.adminUser(uid));

        section(p, "Badges");
        LinearLayout list = column();
        p.addView(list, new LinearLayout.LayoutParams(-1, -2));
        text(list, "Chargement...", 14, MUTED);
        cached("badges_" + uid, () -> new JSONArray()
                .put(new JSONArray(api("GET", "/rest/v1/badge_definitions?select=badge_key,name,description,color&order=name.asc", null)))
                .put(new JSONArray(api("GET", "/rest/v1/user_badges?select=badge_key&user_id=eq." + uid, null))), data -> {
            if (id != screen) return;
            list.removeAllViews();
            JSONArray defs = data.optJSONArray(0), owned = data.optJSONArray(1);
            java.util.HashSet<String> has = new java.util.HashSet<>();
            for (int i = 0; i < owned.length(); i++) has.add(owned.optJSONObject(i).optString("badge_key"));
            if (defs.length() == 0) text(list, "Aucun badge disponible.", 14, MUTED);
            for (int i = 0; i < defs.length(); i++) {
                JSONObject d = defs.optJSONObject(i);
                String key = d.optString("badge_key"), title = d.optString("name");
                boolean got = has.contains(key);
                LinearLayout c = badgeCard(list, title, d.optString("description"), d.optString("color"), key);
                Button b = button(c, got ? "Retirer" : "Attribuer", got ? t(0xFF26262B) : ORANGE);
                b.setMinHeight(0);
                b.setMinimumHeight(0);
                b.setLayoutParams(new LinearLayout.LayoutParams(dp(100), dp(40)));
                b.setOnClickListener(v -> {
                    Runnable change = () -> run(() -> {
                            try {
                                return got
                            ? api("DELETE", "/rest/v1/user_badges?user_id=eq." + uid + "&badge_key=eq." + Uri.encode(key), null)
                            : api("POST", "/rest/v1/user_badges", new JSONObject().put("user_id", uid).put("badge_key", key).put("awarded_by", me));
                            } catch (Exception e) {
                                ui.post(() -> { b.setEnabled(true); b.setText(got ? "Retirer" : "Attribuer"); });
                                throw e;
                            }
                        },
                        x -> { badgeCache = null; memory.remove("badges_" + uid); toast(got ? "Badge retiré" : "Badge attribué"); if (id == screen) showAdminUser(user); });
                    Runnable start = () -> { b.setEnabled(false); b.setText("..."); change.run(); };
                    if (got) confirm("Retirer le badge " + title + " ?", start); else start.run();
                });
            }
        });
    }

    private boolean isPending(JSONObject r) {
        String status = r.optString("status", "pending");
        return status.equals("pending") || status.equals("null") || status.isEmpty();
    }

    /** Réunit les deux tables de signalements, du plus récent au plus ancien. */
    private JSONArray loadReports() throws Exception {
        java.util.ArrayList<JSONObject> all = new java.util.ArrayList<>();
        for (String table : new String[] {"reports", "sychat_reports"}) {
            JSONArray a;
            try {
                a = new JSONArray(api("GET", "/rest/v1/" + table + "?select=*&order=created_at.desc&limit=100", null));
            } catch (Exception e) {
                // La table sychat_reports est facultative.
                if (table.equals("sychat_reports") && String.valueOf(e.getMessage()).startsWith("404")) continue;
                throw e;
            }
            for (int i = 0; i < a.length(); i++) all.add(a.getJSONObject(i).put("source", table));
        }
        all.sort((x, y) -> y.optString("created_at").compareTo(x.optString("created_at")));
        return new JSONArray(all);
    }

    private void showAdminReports(boolean pending) {
        LinearLayout p = adminPage("Signalements", this::showAdminPanel);
        int id = screen;
        LinearLayout tabs = row(p);
        for (boolean tab : new boolean[] {true, false}) {
            Button b = button(tabs, tab ? "À traiter" : "Traités", tab == pending ? ORANGE : CARD);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(46), 1);
            lp.setMargins(dp(3), 0, dp(3), 0);
            b.setLayoutParams(lp);
            b.setOnClickListener(v -> showAdminReports(tab));
        }
        LinearLayout list = column();
        p.addView(list, new LinearLayout.LayoutParams(-1, -2));
        text(list, "Chargement...", 14, MUTED);
        cached("admin_reports", () -> {
            JSONObject names = new JSONObject();
            JSONArray users = new JSONArray(api("GET", "/rest/v1/profiles?select=id,pseudo&limit=1000", null));
            for (int i = 0; i < users.length(); i++)
                names.put(users.getJSONObject(i).getString("id"), users.getJSONObject(i).optString("pseudo"));
            return new JSONArray().put(loadReports()).put(names);
        }, data -> {
            if (id != screen) return;
            list.removeAllViews();
            JSONArray reports = data.optJSONArray(0);
            JSONObject names = data.optJSONObject(1);
            for (int i = 0; i < reports.length(); i++) {
                JSONObject r = reports.optJSONObject(i);
                if (isPending(r) != pending) continue;
                String table = r.optString("source");
                String target = r.optString(table.equals("reports") ? "reported_id" : "reported_user_id");
                String reason = r.isNull("reason") ? "" : r.optString("reason");
                String details = r.isNull("details") ? "" : r.optString("details");
                String date = r.optString("created_at");
                if (date.length() >= 10) date = date.substring(8, 10) + "/" + date.substring(5, 7) + "/" + date.substring(0, 4);
                LinearLayout c = card(list);
                bold(text(c, names.optString(target, "Compte inconnu"), 17, WHITE));
                text(c, "Signalé par " + names.optString(r.optString("reporter_id"), "compte inconnu") + " le " + date, 12, MUTED);
                TextView why = text(c, reason.isEmpty() ? "Aucun motif indiqué" : reason, 15, WHITE);
                why.setPadding(0, dp(10), 0, 0);
                if (!details.isEmpty()) text(c, details, 13, MUTED);
                if (!pending) {
                    text(c, r.optString("status").equals("closed") ? "Clôturé" : "Examiné", 12, ORANGE).setPadding(0, dp(8), 0, 0);
                    continue;
                }
                LinearLayout actions = row(c);
                for (String status : new String[] {"reviewed", "closed"}) {
                    Button b = button(actions, status.equals("reviewed") ? "Examiné" : "Clôturer", status.equals("reviewed") ? ORANGE : t(0xFF26262B));
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(42), 1);
                    lp.setMargins(dp(3), 0, dp(3), 0);
                    b.setLayoutParams(lp);
                    b.setOnClickListener(v -> {
                        c.setVisibility(View.GONE);
                        run(() -> {
                            try {
                                return api("PATCH", "/rest/v1/" + table + "?id=eq." + r.optString("id"), new JSONObject().put("status", status));
                            } catch (Exception e) {
                                ui.post(() -> c.setVisibility(View.VISIBLE));
                                throw e;
                            }
                        }, x -> { memory.remove("admin_reports"); memory.remove("reports"); toast("Signalement mis à jour"); });
                    });
                }
            }
            if (list.getChildCount() == 0) text(list, pending ? "Rien à traiter." : "Aucun signalement traité.", 14, MUTED).setPadding(0, dp(20), 0, 0);
        });
    }

    private void showBlocked() {
        run(() -> new JSONArray(rpc("blocked_list", new JSONObject())), a -> {
            if (a.length() == 0) { toast("Personne n’est bloqué"); return; }
            String[] names = new String[a.length()];
            for (int i = 0; i < names.length; i++) names[i] = a.optJSONObject(i).optString("pseudo");
            new V20.Menu(this).setTitle("Toucher pour débloquer").setItems(names, (d, w) ->
                run(() -> api("DELETE", "/rest/v1/refused?blocked_id=eq." + a.optJSONObject(w).optString("id"), null),
                    x -> toast(names[w] + " débloqué"))).show();
        });
    }

    private void tabs(LinearLayout p, boolean groups) {
        android.widget.FrameLayout holder = new android.widget.FrameLayout(this);
        holder.setBackground(round(t(0xFF121214)));
        holder.setPadding(dp(4), dp(4), dp(4), dp(4));
        p.addView(holder, new LinearLayout.LayoutParams(-1, dp(48)));
        // Bulle de verre : teinte translucide, reflet et bord clair.
        View glass = new View(this);
        GradientDrawable shine = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {ORANGE | 0xFF000000, (ORANGE & 0x00FFFFFF) | 0xB0000000});
        shine.setCornerRadius(dp(20));
        shine.setStroke(dp(1), 0x99FFFFFF);
        glass.setBackground(shine);
        holder.addView(glass, new android.widget.FrameLayout.LayoutParams(0, -1));
        LinearLayout bar = new LinearLayout(this);
        holder.addView(bar, new android.widget.FrameLayout.LayoutParams(-1, -1));
        String[] names = {"Conversations", "Groupes", "Boost"};
        int selected = groups ? 1 : 0;
        TextView[] items = new TextView[3];
        for (int i = 0; i < names.length; i++) {
            int index = i;
            TextView t = label(bar, names[i], 14, i == selected ? 0xFF06120D : t(0xFF9A9AA2));
            items[i] = t;
            bold(t);
            t.setLayoutParams(new LinearLayout.LayoutParams(0, -1, 1));
            t.setGravity(Gravity.CENTER);
            if (i != selected) t.setOnClickListener(v -> {
                for (TextView other : items) other.setClickable(false);
                items[selected].setTextColor(t(0xFF9A9AA2));
                t.setTextColor(0xFF06120D);
                // La bulle s'étire en glissant puis reprend sa forme.
                glass.animate().translationX(index * glass.getWidth()).scaleX(1.18f).scaleY(.88f).setDuration(170)
                        .withEndAction(() -> glass.animate().scaleX(1).scaleY(1).setDuration(130)
                                .setInterpolator(new android.view.animation.OvershootInterpolator(3f))
                                .withEndAction(() -> {
                                    if (index == 0) showContacts(); else if (index == 1) showGroups(); else showBoost();
                                }).start()).start();
            });
        }
        holder.post(() -> {
            android.view.ViewGroup.LayoutParams lp = glass.getLayoutParams();
            lp.width = bar.getWidth() / 3;
            glass.setLayoutParams(lp);
            glass.setTranslationX(selected * lp.width);
        });
    }

    private void showBoost() {
        if (locked) return;
        peer = null;
        LinearLayout p = adminPage("SyChat Boost", this::showContacts);
        v20.boostPage(p, screen);
    }

    private void showBoostRequests() {
        LinearLayout p = adminPage("Demandes de Boost", this::showAdminPanel);
        v20.requests(p, screen, this::showBoostRequests);
    }

    private void showGroups() {
        if (locked) return;
        swipeLeft = null;
        peer = null;
        LinearLayout p = page();
        int id = screen;
        back = this::showContacts;
        header(p, id);
        tabs(p, true);
        LinearLayout list = column();
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        p.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        TextView plus = label(p, "+", 34, 0xFF07130F);
        plus.setBackground(round(ORANGE));
        LinearLayout.LayoutParams plusLp = new LinearLayout.LayoutParams(dp(58), dp(58));
        plusLp.gravity = Gravity.CENTER_HORIZONTAL;
        plusLp.topMargin = dp(10);
        plus.setLayoutParams(plusLp);
        plus.setOnClickListener(v -> showGroupActions());
        cached("groups", () -> {
            JSONArray groups = new JSONArray(rpc("list_groups", new JSONObject()));
            try {
                JSONObject styles = new JSONObject(rpc("sychat_group_styles", new JSONObject()));
                for (int i = 0; i < groups.length(); i++) {
                    JSONObject g = groups.getJSONObject(i), st = styles.optJSONObject(g.optString("id"));
                    if (st == null) continue;
                    if (!st.isNull("name")) g.put("name", st.optString("name"));
                    if (!st.isNull("avatar")) g.put("style_avatar", st.optString("avatar"));
                }
            } catch (Exception ignored) { }
            return groups;
        }, a -> {
            if (id != screen) return;
            list.removeAllViews();
            registerPush();
            if (a.length() == 0) text(list, "Aucun groupe. Crée-en un ou rejoins-en un avec un code.", 14, MUTED).setPadding(0, dp(30), 0, 0);
            // Mes groupes d'abord, puis ceux que je peux rejoindre.
            for (boolean mine : new boolean[] {true, false}) {
                boolean titled = false;
                for (int i = 0; i < a.length(); i++) {
                    JSONObject g = a.optJSONObject(i);
                    if (g.optBoolean("joined") != mine) continue;
                    if (!titled) { section(list, mine ? "Mes groupes" : "À rejoindre"); titled = true; }
                    String name = g.optString("name", "Groupe");
                    TextView icon = avatar(name.isEmpty() ? "?" : name);
                    photo(icon, g.optString("style_avatar"));
                    entry(list, icon, name, g.optBoolean("is_public") ? "Groupe public" : "Groupe privé", () -> {
                        if (mine) showGroup(g);
                        else run(() -> rpc("join_group", new JSONObject().put("p_code", g.optString("code"))), x -> showGroups());
                    });
                }
            }
        });
    }

    private void showQuickActions() {
        Dialog dialog = new Dialog(this);
        LinearLayout sheet = column();
        sheet.setBackground(round(t(0xFF1B1B1B)));
        sheet.setPadding(dp(22), dp(18), dp(22), dp(24));
        LinearLayout titleRow = row(sheet);
        TextView title = label(titleRow, "Démarrer une conversation", 21, WHITE);
        title.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        title.setTypeface(android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD));
        title.setLayoutParams(new LinearLayout.LayoutParams(0, dp(52), 1));
        TextView close = label(titleRow, "×", 30, t(0xFFB8B8B8));
        close.setLayoutParams(new LinearLayout.LayoutParams(dp(42), dp(48)));
        close.setOnClickListener(v -> dialog.dismiss());
        quickAction(sheet, "message", "Nouveau message", "Ajouter un contact avec son ID Sychat", () -> { dialog.dismiss(); addFriend(); });
        quickAction(sheet, "group", "Créer un groupe", "Lancer une conversation de groupe", () -> { dialog.dismiss(); createGroup(); });
        quickAction(sheet, "join", "Rejoindre la communauté", "Entrer le code d’un groupe", () -> { dialog.dismiss(); joinGroupByCode(); });
        quickAction(sheet, "invite", "Inviter un ami", "Partager ton identifiant Sychat", () -> { dialog.dismiss(); showInvite(); });
        dialog.setContentView(sheet);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawableResource(android.R.color.transparent);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams a = w.getAttributes();
            a.width = WindowManager.LayoutParams.MATCH_PARENT;
            a.height = WindowManager.LayoutParams.WRAP_CONTENT;
            a.gravity = Gravity.BOTTOM;
            a.dimAmount = .62f;
            w.setAttributes(a);
        }
        dialog.show();
        if (dialog.getWindow() != null) dialog.getWindow().setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT);
    }

    private void quickAction(LinearLayout parent, String glyph, String title, String subtitle, Runnable action) {
        LinearLayout item = new LinearLayout(this);
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(0, dp(13), 0, dp(13));
        parent.addView(item, new LinearLayout.LayoutParams(-1, -2));
        IconView icon = new IconView(this, glyph, WHITE);
        icon.setBackground(round(t(0xFF292929)));
        item.addView(icon, new LinearLayout.LayoutParams(dp(48), dp(48)));
        LinearLayout info = column();
        info.setPadding(dp(16), 0, 0, 0);
        label(info, title, 16, WHITE).setGravity(Gravity.START);
        label(info, subtitle, 12, t(0xFF999999)).setGravity(Gravity.START);
        item.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
        item.setOnClickListener(v -> action.run());
        View divider = new View(this);
        divider.setBackgroundColor(t(0xFF353535));
        parent.addView(divider, new LinearLayout.LayoutParams(-1, dp(1)));
    }

    private void showInvite() {
        run(() -> new JSONArray(api("GET", "/rest/v1/profiles?select=code&id=eq." + me, null)), a -> {
            if (a.length() == 0) { toast("Identifiant introuvable"); return; }
            String code = a.optJSONObject(0).optString("code");
            new Popup(this).setTitle("Inviter un ami")
                .setMessage("Ton identifiant Sychat :\n" + code)
                .setNegativeButton("Fermer", null)
                .setPositiveButton("Copier", (d, which) -> {
                    android.content.ClipboardManager cm = (android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(ClipData.newPlainText("ID Sychat", code));
                    toast("Identifiant copié");
                }).show();
        });
    }

    private void joinGroupByCode() {
        EditText code = new EditText(this);
        code.setHint("Code du groupe");
        new Popup(this).setTitle("Rejoindre un groupe").setView(code)
            .setNegativeButton("Annuler", null)
            .setPositiveButton("Rejoindre", (dlg, which) -> run(() -> rpc("join_group", new JSONObject().put("p_code", code.getText().toString().trim())), x -> showGroups())).show();
    }

    private void showGroupActions() {
        new V20.Menu(this).setTitle("Actions des groupes")
            .setItems(new String[] {"Créer un groupe", "Rejoindre avec un code"}, (d, w) -> {
                if (w == 0) createGroup(); else joinGroupByCode();
            }).show();
    }

    private void showSettings() {
        LinearLayout outer = page();
        LinearLayout p = column();
        ScrollView scroll = new ScrollView(this);
        scroll.addView(p);
        outer.addView(scroll, new LinearLayout.LayoutParams(-1, -1));
        back = this::openMyProfile;
        LinearLayout head = row(p);
        TextView backSettings = label(head, "‹", 30, WHITE);
        backSettings.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(44)));
        backSettings.setOnClickListener(v -> openMyProfile());
        label(head, "Paramètres", 25, WHITE).setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        option(p, "Boost", this::showBoost);
        section(p, "personnalisation");
        option(p, "Couleurs", this::showThemeSettings);
        option(p, "Thème", () -> new V20.Menu(this).setTitle("Thème")
            .setItems(new String[] {"Sombre", "Clair", "Système"}, (d, w) -> {
                ui_.edit().putString("mode", new String[] {"dark", "light", "system"}[w]).apply();
                recreate();
            }).show());
        option(p, "Notifications", () -> {
            ui_.edit().putBoolean("notif", !ui_.getBoolean("notif", true)).apply();
            toast(ui_.getBoolean("notif", true) ? "Notifications activées" : "Notifications désactivées");
            showSettings();
        });
        option(p, "Icône de l’application", () -> new V20.Menu(this).preview("IconDark", "IconGreen", "IconLight").setTitle("Icône de l’application")
            .setItems(new String[] {"Sombre", "Verte", "Claire"}, (d, w) -> {
                String[] icons = {"IconDark", "IconGreen", "IconLight"};
                for (int i = 0; i < 3; i++) getPackageManager().setComponentEnabledSetting(new ComponentName(this, getPackageName() + "." + icons[i]), i == w ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED : PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
                toast("Icône mise à jour");
            }).show());
        section(p, "sécurité");
        option(p, "Mon profil", () -> run(() -> new JSONArray(api("GET", "/rest/v1/profiles?select=pseudo,code&id=eq." + me, null)), a -> { if (a.length() > 0) showProfile(a.optJSONObject(0).optString("pseudo"), a.optJSONObject(0).optString("code")); }));
        option(p, ui_.getBoolean("noshot", false) ? "Captures : bloquées" : "Captures : autorisées", () -> {
            ui_.edit().putBoolean("noshot", !ui_.getBoolean("noshot", false)).apply();
            showSettings();
        });
        option(p, "Bloqués", this::showBlocked);
        option(p, prefs.contains("pin") ? "PIN : activé" : "PIN : désactivé", () -> {
            if (prefs.contains("pin")) { prefs.edit().remove("pin").apply(); toast("Verrouillage désactivé"); showSettings(); return; }
            EditText pin = new EditText(this); pin.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
            new Popup(this).setTitle("Créer un code PIN").setView(pin).setNegativeButton("Annuler", null).setPositiveButton("Valider", (d,w) -> { String value=pin.getText().toString(); if(value.length()<4||value.length()>8){toast("Entre 4 à 8 chiffres");return;} prefs.edit().putString("pin",hash(value)).apply(); showSettings(); }).show();
        });
        if (Build.VERSION.SDK_INT >= 28) option(p, prefs.getBoolean("bio", false) ? "Empreinte : activée" : "Empreinte : désactivée", () -> {
            boolean enable = !prefs.getBoolean("bio", false);
            // L'empreinte est demandée pour activer comme pour désactiver.
            askFingerprint("Annuler", () -> {
                prefs.edit().putBoolean("bio", enable).apply();
                toast(enable ? "Verrouillage par empreinte activé" : "Verrouillage par empreinte désactivé");
                showSettings();
            });
        });
        option(p, "Déconnexion", () -> confirm("Se déconnecter ?", this::logout));
        section(p, "à propos");
        option(p, "Mise à jour", () -> { toast("Recherche en cours..."); checkUpdate(); });
        group(p);
    }

    private void editStatus() {
        EditText s = new EditText(this);
        s.setHint("Ex : je code");
        s.setFilters(new android.text.InputFilter[] {new android.text.InputFilter.LengthFilter(80)});
        new Popup(this).setTitle("Statut").setView(s).setNegativeButton("Annuler", null)
            .setPositiveButton("OK", (d, w) -> run(() -> api("PATCH", "/rest/v1/profiles?id=eq." + me,
                new JSONObject().put("status_text", s.getText().toString().trim())), x -> {
                toast("Statut enregistré");
                run(() -> new JSONArray(api("GET", "/rest/v1/profiles?select=pseudo,code&id=eq." + me, null)), r -> {
                    if (r.length() > 0) showProfile(r.optJSONObject(0).optString("pseudo"), r.optJSONObject(0).optString("code"));
                });
            })).show();
    }

    /** Réunit les lignes voisines dans une même carte, séparées par un trait. */
    private void group(LinearLayout p) {
        for (int i = 0; i < p.getChildCount(); i++) {
            View v = p.getChildAt(i);
            if (!(v instanceof Button)) continue;
            boolean first = i == 0 || !(p.getChildAt(i - 1) instanceof Button);
            boolean last = i == p.getChildCount() - 1 || !(p.getChildAt(i + 1) instanceof Button);
            float top = first ? dp(18) : 0, bottom = last ? dp(18) : 0;
            GradientDrawable card = new GradientDrawable();
            card.setColor(DARK);
            card.setCornerRadii(new float[] {top, top, top, top, bottom, bottom, bottom, bottom});
            v.setBackground(card);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) v.getLayoutParams();
            lp.topMargin = first ? dp(12) : dp(1);
            lp.bottomMargin = 0;
            v.setLayoutParams(lp);
            // Les lignes arrivent l'une après l'autre.
            v.setAlpha(0);
            v.setTranslationX(dp(60));
            v.animate().alpha(1).translationX(0).setStartDelay(i * 30L).setDuration(260).start();
        }
    }

    /** Fiche du badge en haut de l'écran. */
    private void badgePopup(JSONObject def, String key) {
        android.app.Dialog d = new android.app.Dialog(this);
        d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        int color = parseBadgeColor(def.optString("color"), key);
        LinearLayout box = column();
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(20), dp(20), dp(20), dp(20));
        GradientDrawable card = round(t(0xFF1B1B1F));
        card.setStroke(dp(1), color);
        box.setBackground(card);
        BadgeGlyph big = new BadgeGlyph(this, key, color);
        box.addView(big, new LinearLayout.LayoutParams(dp(72), dp(72)));
        bold(label(box, def.optString("name"), 19, WHITE));
        if (!def.isNull("description")) label(box, def.optString("description"), 14, MUTED);
        d.setContentView(box);
        android.view.Window w = d.getWindow();
        w.setBackgroundDrawableResource(android.R.color.transparent);
        d.show();
        w.setGravity(Gravity.TOP);
        w.setLayout(getResources().getDisplayMetrics().widthPixels - dp(32), -2);
        android.view.WindowManager.LayoutParams at = w.getAttributes();
        at.y = dp(48);
        w.setAttributes(at);
        box.setTranslationY(-dp(220));
        box.setAlpha(0);
        box.animate().translationY(0).alpha(1).setDuration(300)
                .setInterpolator(new android.view.animation.OvershootInterpolator(1.2f)).start();
        big.setScaleX(.2f);
        big.setScaleY(.2f);
        big.animate().scaleX(1).scaleY(1).rotationBy(360).setDuration(500).start();
        box.setOnClickListener(v -> d.dismiss());
    }

    private void showThemeSettings() {
        LinearLayout p = page();
        back = this::showSettings;
        LinearLayout h = row(p);
        TextView backTheme = label(h, "‹", 30, WHITE); backTheme.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(44))); backTheme.setOnClickListener(v -> showSettings());
        label(h, "Thème et couleurs", 23, WHITE).setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        label(p, "Choisis une apparence sobre et lisible.", 14, 0xFF8994A3).setGravity(Gravity.START);
        section(p, "couleur d’accentuation");
        int[] colors = {0xFF00D68F, 0xFF9B8CFF, 0xFF5AA9FF, 0xFFFF7043, 0xFFFF6B9D, t(0xFFE6EAF0)};
        String[] names = {"Jade", "Améthyste", "Océan", "Braise", "Sakura", "Clair de lune"};
        LinearLayout line = null;
        for (int k = 0; k < colors.length; k++) {
            final int c = colors[k];
            if (k % 3 == 0) line = row(p);
            LinearLayout cell = column();
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            View dot = new View(this);
            GradientDrawable ball = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[] {c, Color.rgb(Color.red(c) * 6 / 10, Color.green(c) * 6 / 10, Color.blue(c) * 6 / 10)});
            ball.setShape(GradientDrawable.OVAL);
            if (c == ORANGE) ball.setStroke(dp(3), WHITE);
            dot.setBackground(ball);
            cell.addView(dot, new LinearLayout.LayoutParams(dp(62), dp(62)));
            label(cell, names[k], 13, WHITE);
            cell.setOnClickListener(v -> { ORANGE = c; ui_.edit().putInt("accent", c).apply(); showThemeSettings(); });
            line.addView(cell, new LinearLayout.LayoutParams(0, -2, 1));
        }
    }

    /** Petits badges côte à côte, comme sur Discord : toucher pour voir le nom. */
    private void miniBadge(LinearLayout parent, JSONObject def, String key) {
        LinearLayout strip = parent.findViewWithTag("badges");
        if (strip == null) {
            strip = new LinearLayout(this);
            strip.setTag("badges");
            strip.setBackground(round(DARK));
            strip.setPadding(dp(10), dp(6), dp(10), dp(6));
            android.widget.HorizontalScrollView scroll = new android.widget.HorizontalScrollView(this);
            scroll.addView(strip);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.gravity = Gravity.CENTER_HORIZONTAL;
            lp.topMargin = dp(8);
            parent.addView(scroll, lp);
        }
        BadgeGlyph glyph = new BadgeGlyph(this, key, parseBadgeColor(def.optString("color"), key));
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(dp(28), dp(28));
        size.setMargins(dp(4), dp(2), dp(4), dp(2));
        glyph.setOnClickListener(v -> badgePopup(def, key));
        strip.addView(glyph, size);
    }

    /** Une ligne par badge. Retourne la ligne pour pouvoir y ajouter un bouton. */
    private LinearLayout badgeCard(LinearLayout parent, String name, String desc, String color, String key) {
        int c = parseBadgeColor(color, key);
        LinearLayout line = card(parent);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.addView(new BadgeGlyph(this, key, c), new LinearLayout.LayoutParams(dp(52), dp(52)));
        LinearLayout info = column();
        info.setPadding(dp(14), 0, dp(8), 0);
        bold(text(info, name, 15, WHITE));
        if (!desc.isEmpty() && !desc.equals("null")) text(info, desc, 12, MUTED);
        line.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
        return line;
    }

    /** Médailles dessinées sur une grille de 100 x 100. */
    private final class BadgeGlyph extends View {
        private final String kind;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int tint;
        BadgeGlyph(Context context, String kind, int tint) { super(context); this.kind = kind; this.tint = tint; }

        @Override protected void onDraw(Canvas c) {
            super.onDraw(c);
            float side = Math.min(getWidth(), getHeight());
            c.translate((getWidth() - side) / 2f, (getHeight() - side) / 2f);
            c.scale(side / 100f, side / 100f);
            int light = mix(tint, 0xFFFFFFFF, .35f), dark = mix(tint, 0xFF000000, .35f);

            Path base = new Path();
            if ("verified".equals(kind)) {
                // Sceau à douze pointes arrondies.
                for (int i = 0; i <= 12; i++) {
                    double a = Math.PI * 2 * i / 12, mid = a - Math.PI / 12;
                    float x = 50 + (float) Math.cos(a) * 41, y = 50 + (float) Math.sin(a) * 41;
                    if (i == 0) base.moveTo(x, y);
                    else base.quadTo(50 + (float) Math.cos(mid) * 54, 50 + (float) Math.sin(mid) * 54, x, y);
                }
                base.close();
            } else if ("admin".equals(kind)) {
                polygon(base, 50,2, 92,26, 92,74, 50,98, 8,74, 8,26);
            } else if ("moderator".equals(kind)) {
                base.moveTo(50, 3); base.lineTo(91, 17); base.lineTo(88, 55);
                base.quadTo(83, 82, 50, 98); base.quadTo(17, 82, 12, 55);
                base.lineTo(9, 17); base.close();
            } else if ("founder".equals(kind)) {
                polygon(base, 24,8, 76,8, 98,37, 50,96, 2,37);
            } else if ("early".equals(kind)) {
                // Rubans sous la médaille.
                Path ribbons = new Path();
                polygon(ribbons, 22,55, 44,68, 34,99, 27,88, 14,91);
                polygon(ribbons, 78,55, 56,68, 66,99, 73,88, 86,91);
                paint.setShader(null);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(dark);
                c.drawPath(ribbons, paint);
                base.addCircle(50, 43, 41, Path.Direction.CW);
            } else {
                base.addRoundRect(6, 6, 94, 94, 30, 30, Path.Direction.CW);
            }

            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new LinearGradient(15, 5, 85, 95, light, dark, Shader.TileMode.CLAMP));
            c.drawPath(base, paint);
            paint.setShader(null);

            paint.setColor(0xFFFFFFFF);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            Path mark = new Path();
            if ("verified".equals(kind)) {
                mark.moveTo(31, 51); mark.lineTo(44, 64); mark.lineTo(70, 37);
                stroke(c, mark, 11);
            } else if ("admin".equals(kind)) {
                polygon(mark, 27,65, 23,36, 39,49, 50,29, 61,49, 77,36, 73,65);
                c.drawPath(mark, paint);
                c.drawRoundRect(27, 69, 73, 76, 3, 3, paint);
                c.drawCircle(23, 33, 4.5f, paint); c.drawCircle(50, 25, 4.5f, paint); c.drawCircle(77, 33, 4.5f, paint);
            } else if ("moderator".equals(kind)) {
                star(mark, 50, 48, 25);
                c.drawPath(mark, paint);
            } else if ("founder".equals(kind)) {
                paint.setAlpha(210);
                polygon(mark, 33,37, 67,37, 50,82);
                c.drawPath(mark, paint);
                Path facets = new Path();
                facets.moveTo(6, 37); facets.lineTo(94, 37);
                facets.moveTo(24, 10); facets.lineTo(33, 37); facets.lineTo(50, 10); facets.lineTo(67, 37); facets.lineTo(76, 10);
                paint.setAlpha(170);
                stroke(c, facets, 3);
            } else if ("early".equals(kind)) {
                paint.setAlpha(110);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(3);
                c.drawCircle(50, 43, 32, paint);
                paint.setAlpha(255);
                mark.moveTo(39, 33); mark.lineTo(53, 23); mark.lineTo(53, 62);
                stroke(c, mark, 10);
            } else {
                // Étincelle.
                mark.moveTo(50, 20); mark.quadTo(55, 45, 80, 50); mark.quadTo(55, 55, 50, 80);
                mark.quadTo(45, 55, 20, 50); mark.quadTo(45, 45, 50, 20); mark.close();
                c.drawPath(mark, paint);
            }
        }

        private void stroke(Canvas c, Path path, float width) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(width);
            c.drawPath(path, paint);
            paint.setStyle(Paint.Style.FILL);
        }
        private void polygon(Path path, float... xy) {
            path.moveTo(xy[0], xy[1]);
            for (int i = 2; i < xy.length; i += 2) path.lineTo(xy[i], xy[i + 1]);
            path.close();
        }
        private void star(Path path, float cx, float cy, float r) {
            for (int i = 0; i < 10; i++) {
                double a = -Math.PI / 2 + Math.PI * i / 5;
                float radius = i % 2 == 0 ? r : r * .45f;
                float x = cx + (float) Math.cos(a) * radius, y = cy + (float) Math.sin(a) * radius;
                if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
            }
            path.close();
        }
        private int mix(int a, int b, float t) {
            int out = 0xFF000000;
            for (int shift = 0; shift <= 16; shift += 8)
                out |= (int) (((a >> shift) & 255) * (1 - t) + ((b >> shift) & 255) * t) << shift;
            return out;
        }
    }

    /** Icônes au trait, dessinées sur une grille de 24 x 24. */
    private final class IconView extends View {
        private final String kind;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        IconView(Context context, String kind, int color) {
            super(context);
            this.kind = kind;
            // En thème clair : icônes noires (la corbeille reste rouge).
            if (LIGHT && color != 0xFFFF5A5F) color = 0xFF111111;
            paint.setColor(color);
            paint.setStyle(Paint.Style.STROKE);
            setLayerType(LAYER_TYPE_SOFTWARE, null);
            paint.setShadowLayer(3f, 0, 0, color);
            paint.setStrokeWidth(2);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
        }
        @Override protected void onDraw(Canvas c) {
            super.onDraw(c);
            float unit = Math.min(Math.min(getWidth(), getHeight()), dp(36)) / 36f;
            c.translate(getWidth() / 2f, getHeight() / 2f);
            c.scale(unit, unit);
            c.translate(-12, -12);
            switch (kind) {
                case "back": line(c, 15,5, 8,12); line(c, 8,12, 15,19); break;
                case "chevron": line(c, 9,5, 16,12); line(c, 16,12, 9,19); break;
                case "search": c.drawCircle(10, 10, 7, paint); line(c, 15,15, 21,21); break;
                case "settings":
                    line(c, 3,6, 21,6); line(c, 3,12, 21,12); line(c, 3,18, 21,18);
                    line(c, 9,4, 9,8); line(c, 16,10, 16,14); line(c, 7,16, 7,20); break;
                case "more":
                    for (int y = 5; y <= 19; y += 7) c.drawCircle(12, y, 1, paint);
                    break;
                case "send": line(c, 3,4, 21,12); line(c, 21,12, 3,20); line(c, 3,20, 7,12); line(c, 7,12, 3,4); line(c, 7,12, 21,12); break;
                case "message": c.drawRoundRect(3, 4, 21, 17, 3, 3, paint); line(c, 8,17, 6,21); line(c, 6,21, 13,17); break;
                case "group":
                    c.drawCircle(9, 8, 4, paint); c.drawArc(2, 14, 16, 28, 180, 180, false, paint);
                    c.drawArc(13, 5, 20, 12, -90, 180, false, paint); c.drawArc(12, 15, 22, 27, 270, 90, false, paint); break;
                case "join": line(c, 12,3, 20,3); line(c, 20,3, 20,21); line(c, 20,21, 12,21); line(c, 3,12, 14,12); line(c, 10,8, 14,12); line(c, 14,12, 10,16); break;
                case "invite": line(c, 12,4, 12,20); line(c, 4,12, 20,12); break;
                case "flag": line(c, 5,22, 5,3); line(c, 5,4, 19,4); line(c, 19,4, 16,9); line(c, 16,9, 19,14); line(c, 19,14, 5,14); break;
                case "lock": c.drawRoundRect(5, 11, 19, 21, 2, 2, paint); c.drawArc(8, 3, 16, 13, 180, 180, false, paint); break;
                case "edit": line(c,5,19,6,15); line(c,6,15,16,5); line(c,16,5,19,8); line(c,19,8,9,18); line(c,9,18,5,19); break;
                case "bolt": line(c,13,3,5,14); line(c,5,14,12,14); line(c,12,14,11,21); line(c,11,21,19,10); line(c,19,10,12,10); line(c,12,10,13,3); break;
                case "palette": c.drawCircle(12,12,9,paint); c.drawCircle(8,10,1,paint); c.drawCircle(12,7,1,paint); c.drawCircle(16,10,1,paint); break;
                case "moon": c.drawArc(4,4,20,20,40,280,false,paint); c.drawArc(9,3,23,17,90,120,false,paint); break;
                case "bell": c.drawArc(7,4,17,16,180,180,false,paint); line(c,7,10,7,17); line(c,17,10,17,17); line(c,4,17,20,17); line(c,10,20,14,20); break;
                case "app": c.drawRoundRect(5,5,19,19,4,4,paint); break;
                case "user": c.drawCircle(12,8,4,paint); c.drawArc(5,14,19,28,180,180,false,paint); break;
                case "print": for (int r = 3; r <= 9; r += 3) c.drawArc(12-r,12-r,12+r,12+r,150,240,false,paint); break;
                case "exit": line(c,10,4,4,4); line(c,4,4,4,20); line(c,4,20,10,20); line(c,9,12,20,12); line(c,16,8,20,12); line(c,20,12,16,16); break;
                case "update": c.drawArc(5,5,19,19,30,300,false,paint); line(c,19,4,19,9); line(c,19,9,14,9); break;
                case "trash": line(c,4,7,20,7); line(c,9,4,15,4); line(c,6,7,7,20); line(c,7,20,17,20); line(c,17,20,18,7); line(c,10,11,10,16); line(c,14,11,14,16); break;
                case "copy": c.drawRoundRect(9,9,20,20,2,2,paint); line(c,5,15,4,4); line(c,4,4,15,5); break;
                case "image": c.drawRoundRect(4,5,20,19,2,2,paint); c.drawCircle(9,10,1.5f,paint); line(c,6,18,13,12); line(c,13,12,20,18); break;
                case "sun": c.drawCircle(12,12,4,paint); for (int k = 0; k < 8; k++) { double t = k * Math.PI / 4; line(c,12+7*(float)Math.cos(t),12+7*(float)Math.sin(t),12+10*(float)Math.cos(t),12+10*(float)Math.sin(t)); } break;
                case "reply": line(c,10,6,4,11); line(c,4,11,10,16); c.drawArc(0,11,20,29,270,90,false,paint); break;
                case "gear": c.drawCircle(12,12,3,paint); c.drawCircle(12,12,7,paint); for (int k = 0; k < 8; k++) { double t = k * Math.PI / 4; line(c,12+7*(float)Math.cos(t),12+7*(float)Math.sin(t),12+10*(float)Math.cos(t),12+10*(float)Math.sin(t)); } break;
                default: c.drawCircle(12, 12, 8, paint);
            }
        }
        private void line(Canvas c, float x1, float y1, float x2, float y2) { c.drawLine(x1, y1, x2, y2, paint); }
    }

    private int parseBadgeColor(String value, String key) {
        try { if(value != null && value.matches("#?([0-9A-Fa-f]{6}|[0-9A-Fa-f]{8})")) return android.graphics.Color.parseColor(value.startsWith("#")?value:"#"+value); } catch(Exception ignored) {}
        if("early".equals(key)) return 0xFFFF8A3D; if("admin".equals(key)) return 0xFFFFC857; if("founder".equals(key)) return 0xFFB58CFF; if("verified".equals(key)) return 0xFF55B7FF; if("moderator".equals(key)) return 0xFF55D6A0; return ORANGE;
    }

    private void createGroup() {
        EditText name = new EditText(this);
        name.setHint("Nom (3 à 30 caractères)");
        new Popup(this).setTitle("Nouveau groupe").setView(name)
            .setPositiveButton("Privé", (d, w) -> create(name.getText().toString().trim(), false))
            .setNeutralButton("Public", (d, w) -> create(name.getText().toString().trim(), true))
            .setNegativeButton("Annuler", null).show();
    }

    private void create(String name, boolean open) {
        if (name.length() < 3 || name.length() > 30) { toast("Nom : 3 à 30 caractères"); return; }
        run(() -> rpc("create_group", new JSONObject().put("p_name", name).put("p_public", open)), x -> showGroups());
    }

    private void showGroup(JSONObject g) {
        if (locked) return;
        String group = g.optString("id");
        boolean owner = g.optString("owner_id").equals(me);
        LinearLayout p = page();
        screenPeer = group;
        int id = screen;
        shown = "";
        back = swipeRight = this::showGroups;
        LinearLayout head = column();
        p.addView(head, new LinearLayout.LayoutParams(-1, -2));
        v20.info = new JSONObject();
        Runnable reload = () -> { if (id == screen) { shown = ""; ui.removeCallbacks(poll); poll.run(); } };
        swipeLeft = () -> showGroupMembers(group, g, reload, owner);
        Consumer<View> groupOptions = anchor -> {
            boolean manage = v20.info.optBoolean("manage");
            String leave = owner ? "Supprimer le groupe" : "Quitter le groupe";
            String[] choices = manage ? new String[] {"Copier le code " + g.optString("code"), leave, "Booster le groupe", "Personnaliser"}
                    : new String[] {"Copier le code " + g.optString("code"), leave, "Booster le groupe"};
            new V20.Menu(this).setTitle("Groupe").setItems(choices, (d, w) -> {
                if (w == 0) {
                    getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Code", g.optString("code")));
                    toast("Code copié");
                }
                if (w == 1) confirm(leave + " ?", () ->
                        run(() -> rpc("leave_group", new JSONObject().put("p_id", group)), x -> showGroups()));
                if (w == 2) v20.boostMenu(group, reload);
                if (w == 3) v20.groupMenu(group, reload);
            }).show();
        };
        v20.header(head, g.optString("name"), this::showGroups, groupOptions);
        TextView membersHint = label(head, "Glisse vers la gauche pour voir les membres  ›", 11, MUTED);
        membersHint.setGravity(Gravity.END);
        membersHint.setPadding(0, dp(5), dp(8), dp(5));
        membersHint.setOnClickListener(v -> showGroupMembers(group, g, reload, owner));
        LinearLayout list = column();
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        p.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        v20.composer(p, "g_" + group, reload, () -> { push("group", group); reload.run(); });
        LinearLayout bar = row(p);
        EditText input = field(p, "Message", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        p.removeView(input);
        bar.addView(input, new LinearLayout.LayoutParams(0, -2, 1));
        bar.setBaselineAligned(false);
        bar.setGravity(Gravity.BOTTOM);
        bar.setPadding(0, 0, 0, dp(4));
        input.setMinHeight(dp(48));
        input.setMinimumHeight(dp(48));
        v20.plus(bar, input);
        poll = () -> run(() -> {
            v20.loadInfo(group);
            v20.loadReactions("g_" + group);
            return new JSONArray(rpc("group_history", new JSONObject().put("p_id", group)));
        }, m -> {
            if (id != screen) return;
            String state = m.toString() + v20.stamp() + v20.info;
            if (!state.equals(shown)) {
                shown = state;
                v20.header(head, g.optString("name"), this::showGroups, groupOptions);
                list.removeAllViews();
                for (int i = m.length() - 1; i >= 0; i--) {
                    JSONObject o = m.optJSONObject(i);
                    String author = o.optString("sender_id");
                    if (!author.equals(me)) {
                        LinearLayout who = nameLine(list, author, o.optString("pseudo", "Utilisateur"), 13, false);
                        who.setPadding(dp(4), dp(8), 0, 0);
                        who.setOnClickListener(v -> showUser(author, () -> showGroup(g)));
                        v20.tag(who, author);
                    }
                    String pseudo = o.optString("pseudo", "Utilisateur");
                    boolean manage = v20.info.optBoolean("manage");
                    Runnable member = author.equals(me) && !manage ? null : () -> {
                        if (!manage) { memberMenu(group, author, pseudo, owner); return; }
                        String[] choices = author.equals(me) ? new String[] {"Tag et couleur"} : new String[] {"Tag et couleur", "Modérer"};
                        new V20.Menu(this).setTitle(pseudo).setItems(choices, (d, w) -> {
                            if (w == 0) v20.tagMenu(group, author, reload);
                            else memberMenu(group, author, pseudo, owner);
                        }).show();
                    };
                    v20.bubble(list, o, pseudo, member);
                }
                scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
            }
            ui.removeCallbacks(poll);
            ui.postDelayed(poll, 3000);
        });
        Runnable sendGroupMessage = () -> {
            String text = input.getText().toString().trim();
            if (text.isEmpty()) return;
            if (v20.sendEdit(text)) return;
            String content = v20.wrap(text);
            run(() -> rpc("send_group", new JSONObject().put("p_id", group).put("p_content", content)),
                x -> { push("group", group); v20.clearReply(); input.setText(""); if (id == screen) { ui.removeCallbacks(poll); poll.run(); } });
        };
        sendOnEnter(input, sendGroupMessage);
        IconView send = new IconView(this, "send", 0xFF000000);
        send.setBackground(round(ORANGE));
        LinearLayout.LayoutParams sendLp = new LinearLayout.LayoutParams(dp(48), dp(48));
        sendLp.leftMargin = dp(8);
        bar.addView(send, sendLp);
        send.setOnClickListener(v -> sendGroupMessage.run());
        poll.run();
    }


    /** Panneau des membres : feuille basse animée, organisée par rôles comme Discord. */
    private void showGroupMembers(String group, JSONObject g, Runnable reload, boolean owner) {
        boolean canManage = v20.info.optBoolean("manage");
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout root = column();
        root.setPadding(dp(20), dp(12), dp(20), dp(18));
        GradientDrawable sheetBg = new GradientDrawable();
        sheetBg.setColor(CARD);
        sheetBg.setCornerRadii(new float[] {dp(28),dp(28),dp(28),dp(28),0,0,0,0});
        root.setBackground(sheetBg);

        View handle = new View(this);
        handle.setBackground(round(t(0xFF55555D)));
        LinearLayout.LayoutParams handleLp = new LinearLayout.LayoutParams(dp(42), dp(5));
        handleLp.gravity = Gravity.CENTER; handleLp.bottomMargin = dp(15);
        root.addView(handle, handleLp);

        LinearLayout heading = new LinearLayout(this);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(heading, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout headingText = column();
        heading.addView(headingText, new LinearLayout.LayoutParams(0, -2, 1));
        TextView title = text(headingText, "Membres", 22, WHITE);
        title.setTypeface(android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD));
        text(headingText, "Rôles et permissions du groupe", 13, MUTED);
        TextView close = text(heading, "×", 28, MUTED);
        close.setGravity(Gravity.CENTER); close.setBackground(round(DARK));
        heading.addView(close, new LinearLayout.LayoutParams(dp(40), dp(40)));
        close.setOnClickListener(v -> dialog.dismiss());

        LinearLayout tools = new LinearLayout(this);
        tools.setGravity(Gravity.CENTER_VERTICAL);
        tools.setPadding(0, dp(16), 0, dp(12));
        root.addView(tools, new LinearLayout.LayoutParams(-1, -2));
        TextView count = text(tools, "Chargement des membres…", 13, MUTED);
        tools.addView(count, new LinearLayout.LayoutParams(0, -2, 1));
        if (canManage) {
            TextView create = text(tools, "+  Créer un rôle", 14, 0xFF07120D);
            create.setTypeface(android.graphics.Typeface.create("sans-serif-medium", 0));
            create.setGravity(Gravity.CENTER); create.setPadding(dp(16), 0, dp(16), 0);
            create.setBackground(round(ORANGE));
            tools.addView(create, new LinearLayout.LayoutParams(-2, dp(42)));
            create.setOnClickListener(v -> {
                EditText name = new EditText(this);
                name.setSingleLine(true); name.setTextColor(WHITE); name.setHintTextColor(MUTED);
                name.setHint("Ex. : Modérateur"); name.setTextSize(15);
                name.setPadding(dp(14), dp(12), dp(14), dp(12)); name.setBackground(round(DARK));
                new Popup(this).setTitle("Créer un rôle")
                    .setMessage("Choisis un nom de 1 à 24 caractères.")
                    .setView(name).setNegativeButton("Annuler", null)
                    .setPositiveButton("Créer", (d,w) -> {
                        String value = name.getText().toString().trim();
                        if (value.isEmpty() || value.length() > 24) {
                            toast("Le nom doit contenir de 1 à 24 caractères"); return;
                        }
                        run(() -> rpc("sychat_group_role_create", new JSONObject()
                            .put("p_group", group).put("p_name", value)),
                            x -> { toast("Rôle créé"); dialog.dismiss(); showGroupMembers(group, g, reload, owner); });
                    }).show();
            });
        }

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false); scroll.setClipToPadding(false);
        LinearLayout list = column(); scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        dialog.setContentView(root);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawableResource(android.R.color.transparent);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams lp = window.getAttributes();
            lp.width = -1;
            lp.height = Math.round(getResources().getDisplayMetrics().heightPixels * .78f);
            lp.gravity = Gravity.BOTTOM; lp.dimAmount = .68f;
            window.setAttributes(lp);
        }
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout(-1, Math.round(getResources().getDisplayMetrics().heightPixels * .78f));
            dialog.getWindow().setGravity(Gravity.BOTTOM);
        }
        root.setTranslationY(dp(60)); root.setAlpha(.7f);
        root.animate().translationY(0).alpha(1f).setDuration(240)
            .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();

        run(() -> {
            JSONArray history = new JSONArray(rpc("group_history", new JSONObject().put("p_id", group)));
            JSONArray roles = new JSONArray(rpc("sychat_group_roles", new JSONObject().put("p_group", group)));
            JSONObject members = new JSONObject();
            members.put(me, myName == null ? "Vous" : myName);
            for (int i = 0; i < history.length(); i++) {
                JSONObject msg = history.optJSONObject(i);
                String uid = msg.optString("sender_id");
                if (!uid.isEmpty()) members.put(uid, msg.optString("pseudo", "Utilisateur"));
            }
            JSONArray serverMembers = v20.info.optJSONArray("members");
            if (serverMembers != null) for (int i = 0; i < serverMembers.length(); i++) {
                JSONObject m = serverMembers.optJSONObject(i);
                if (m != null && !m.optString("id").isEmpty())
                    members.put(m.optString("id"), m.optString("pseudo", "Utilisateur"));
            }
            return new JSONObject().put("members", members).put("roles", roles);
        }, data -> {
            list.removeAllViews();
            JSONObject members = data.optJSONObject("members");
            JSONArray roles = data.optJSONArray("roles");
            if (members == null || members.length() == 0) {
                count.setText("0 membre"); text(list, "Aucun membre trouvé.", 14, MUTED); return;
            }
            count.setText(members.length() + (members.length() > 1 ? " membres" : " membre"));
            java.util.TreeMap<String, java.util.ArrayList<String>> sections = new java.util.TreeMap<>();
            java.util.ArrayList<String> userIds = new java.util.ArrayList<>();
            java.util.Iterator<String> iterator = members.keys();
            while (iterator.hasNext()) userIds.add(iterator.next());
            java.util.Collections.sort(userIds, (a,b) -> members.optString(a).compareToIgnoreCase(members.optString(b)));
            for (String uid : userIds) {
                String roleName = "";
                for (int i = 0; roles != null && i < roles.length(); i++) {
                    JSONObject role = roles.optJSONObject(i);
                    if (uid.equals(role.optString("user_id"))) { roleName = role.optString("role_name"); break; }
                }
                String sectionName = roleName.isEmpty() ? "Sans rôle" : roleName;
                if (!sections.containsKey(sectionName)) sections.put(sectionName, new java.util.ArrayList<>());
                sections.get(sectionName).add(uid);
            }
            for (java.util.Map.Entry<String, java.util.ArrayList<String>> entry : sections.entrySet()) {
                LinearLayout section = column();
                TextView sectionTitle = text(section, entry.getKey().toUpperCase(java.util.Locale.ROOT)
                    + "  ·  " + entry.getValue().size(), 11, MUTED);
                sectionTitle.setTypeface(android.graphics.Typeface.create("sans-serif-medium", 0));
                sectionTitle.setLetterSpacing(.08f); sectionTitle.setPadding(dp(2), dp(14), 0, dp(8));
                list.addView(section);
                for (String uid : entry.getValue()) {
                    String pseudo = members.optString(uid, "Utilisateur");
                    LinearLayout item = new LinearLayout(this);
                    item.setGravity(Gravity.CENTER_VERTICAL); item.setPadding(dp(10), dp(9), dp(8), dp(9));
                    item.setBackground(pressable(DARK));
                    LinearLayout.LayoutParams itemLp = new LinearLayout.LayoutParams(-1, -2);
                    itemLp.bottomMargin = dp(6); section.addView(item, itemLp);
                    TextView av = avatar(pseudo); item.addView(av, new LinearLayout.LayoutParams(dp(42), dp(42)));
                    LinearLayout labels = column(); labels.setPadding(dp(12), 0, dp(6), 0);
                    item.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
                    TextView memberName = text(labels, pseudo + (uid.equals(me) ? "  (toi)" : ""), 15, WHITE);
                    memberName.setTypeface(android.graphics.Typeface.create("sans-serif-medium", 0));
                    text(labels, entry.getKey().equals("Sans rôle") ? "Membre" : entry.getKey(), 12,
                        entry.getKey().equals("Sans rôle") ? MUTED : ORANGE);
                    if (canManage) {
                        TextView edit = text(item, "⋯", 25, MUTED);
                        edit.setGravity(Gravity.CENTER); item.addView(edit, new LinearLayout.LayoutParams(dp(36), dp(42)));
                        edit.setOnClickListener(v -> {
                            java.util.ArrayList<String> names = new java.util.ArrayList<>();
                            java.util.ArrayList<String> ids = new java.util.ArrayList<>();
                            names.add("Retirer le rôle"); ids.add("0");
                            java.util.HashSet<String> seen = new java.util.HashSet<>();
                            for (int j = 0; roles != null && j < roles.length(); j++) {
                                JSONObject role = roles.optJSONObject(j);
                                String rid = role.optString("role_id");
                                if (!rid.isEmpty() && seen.add(rid)) {
                                    names.add(role.optString("role_name")); ids.add(rid);
                                }
                            }
                            new Popup(this).setTitle("Rôle de " + pseudo)
                                .setItems(names.toArray(new String[0]), (dlg, which) -> run(() ->
                                    rpc("sychat_group_role_assign", new JSONObject().put("p_group", group)
                                        .put("p_user", uid).put("p_role",
                                            "0".equals(ids.get(which)) ? JSONObject.NULL : ids.get(which))),
                                    x -> { toast("Rôle mis à jour"); dialog.dismiss(); showGroupMembers(group, g, reload, owner); }))
                                .setNegativeButton("Fermer", null).show();
                        });
                    }
                    item.setOnClickListener(v -> { if (!canManage) memberMenu(group, uid, pseudo, owner); });
                }
            }
        });
    }

    private void memberMenu(String group, String user, String name, boolean owner) {
        String[] actions = owner ? new String[] {"Signaler", "Bloquer", "Exclure du groupe"} : new String[] {"Signaler", "Bloquer"};
        new V20.Menu(this).setTitle(name).setItems(actions, (d, w) -> {
            if (w == 0) run(() -> api("POST", "/rest/v1/reports",
                    new JSONObject().put("reported_id", user).put("reason", "Message dans le groupe " + group)), x -> toast("Signalement envoyé"));
            if (w == 1) run(() -> api("POST", "/rest/v1/refused", new JSONObject().put("blocked_id", user)), x -> toast("Bloqué"));
            if (w == 2) run(() -> rpc("kick_member", new JSONObject().put("p_id", group).put("p_user", user)), x -> toast("Exclu"));
        }).show();
    }

    private void section(LinearLayout p, String title) {
        TextView t = new TextView(this);
        t.setText(title.toUpperCase(java.util.Locale.FRANCE));
        t.setTextSize(11);
        t.setLetterSpacing(0.08f);
        t.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        t.setTextColor(0xFF8290A2);
        t.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        t.setPadding(dp(2), dp(20), 0, dp(8));
        p.addView(t, new LinearLayout.LayoutParams(-1, -2));
    }

    void decorate(TextView view, String label) {
        String[][] map = {{"Supprimer", "trash"}, {"Quitter", "exit"}, {"Déconnexion", "exit"}, {"Bloqu", "lock"}, {"Signaler", "flag"},
            {"Copier", "copy"}, {"Modifier", "edit"}, {"Statut", "edit"}, {"Bio", "edit"}, {"Pseudo", "user"}, {"Nom", "edit"},
            {"Description", "edit"}, {"Photo", "image"}, {"Bannière", "image"}, {"Boost", "bolt"}, {"Couleurs", "palette"},
            {"Personnaliser", "palette"}, {"Tag", "palette"}, {"Thème", "moon"}, {"Sombre", "moon"}, {"Clair", "sun"},
            {"Système", "app"}, {"Notif", "bell"}, {"Icône", "app"}, {"Mon profil", "user"}, {"Membre", "user"},
            {"PIN", "lock"}, {"Captures", "image"}, {"Empreinte", "print"}, {"Mise", "update"}, {"Paramètres", "gear"}, {"Réponse", "reply"}, {"Répondre", "reply"}};
        for (String[] entry : map) {
            if (!label.startsWith(entry[0])) continue;
            IconView icon = new IconView(this, entry[1], entry[1].equals("trash") || label.startsWith("Déconnexion") ? 0xFFFF5A5F : WHITE);
            icon.layout(0, 0, dp(26), dp(26));
            Bitmap image = Bitmap.createBitmap(dp(26), dp(26), Bitmap.Config.ARGB_8888);
            icon.draw(new Canvas(image));
            view.setCompoundDrawablesWithIntrinsicBounds(new android.graphics.drawable.BitmapDrawable(getResources(), image), null, null, null);
            view.setCompoundDrawablePadding(dp(12));
            return;
        }
    }

    private void option(LinearLayout p, String text, Runnable action) {
        Button b = button(p, text, DARK);
        b.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        b.setPadding(dp(18), 0, dp(16), 0);
        b.setTextSize(15);
        decorate(b, text);
        if (text.startsWith("Déconnexion")) b.setTextColor(0xFFFF5A5F);
        b.setOnClickListener(v -> action.run());
    }

    private void pick(boolean banner) {
        picking = true;
        pickingBanner = banner;
        startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*"), 2);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        picking = false;
        if (v20.onResult(request, result, data)) return;
        if (request != 2 || result != RESULT_OK || data == null) return;
        Uri uri = data.getData();
        String column = pickingBanner ? "banner" : "avatar";
        int width = pickingBanner ? 600 : 192, height = pickingBanner ? 200 : 192;
        toast("Envoi de l’image...");
        run(() -> {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            try (InputStream in = getContentResolver().openInputStream(uri)) { BitmapFactory.decodeStream(in, null, o); }
            o.inSampleSize = Math.max(1, Math.min(o.outWidth / width, o.outHeight / height));
            o.inJustDecodeBounds = false;
            Bitmap source;
            try (InputStream in = getContentResolver().openInputStream(uri)) { source = BitmapFactory.decodeStream(in, null, o); }
            if (source == null) throw new Exception("Image illisible");
            Bitmap small = ThumbnailUtils.extractThumbnail(source, width, height);
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            small.compress(Bitmap.CompressFormat.JPEG, 70, bytes);
            String text = android.util.Base64.encodeToString(bytes.toByteArray(), android.util.Base64.NO_WRAP);
            return api("PATCH", "/rest/v1/profiles?id=eq." + me, new JSONObject().put(column, text));
        }, x -> { toast("Image enregistrée"); showContacts(); });
    }

    private Bitmap bitmap(String text) {
        if (text == null || text.isEmpty() || text.equals("null")) return null;
        byte[] bytes = android.util.Base64.decode(text, android.util.Base64.DEFAULT);
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
    }

    private void photo(TextView view, String text) {
        if (text == null || text.isEmpty() || text.equals("null")) return;
        Bitmap circle = circles.get(text);
        if (circle == null) {
            Bitmap source = bitmap(text);
            if (source == null) return;
            circle = Bitmap.createBitmap(source.getWidth(), source.getHeight(), Bitmap.Config.ARGB_8888);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setShader(new BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
            new Canvas(circle).drawCircle(source.getWidth() / 2f, source.getHeight() / 2f, source.getWidth() / 2f, paint);
            circles.put(text, circle);
        }
        view.setText("");
        view.setBackground(new BitmapDrawable(getResources(), circle));
    }

    private boolean hasLock() {
        return prefs.contains("pin") || (Build.VERSION.SDK_INT >= 28 && prefs.getBoolean("bio", false));
    }

    private void askFingerprint(String cancelText, Runnable success) {
        if (Build.VERSION.SDK_INT < 28) return;
        if (fingerprint != null) fingerprint.cancel();
        fingerprint = new CancellationSignal();
        new BiometricPrompt.Builder(this).setTitle("Sychat").setSubtitle("Pose ton doigt sur le capteur")
            .setNegativeButton(cancelText, getMainExecutor(), (d, w) -> {}).build()
            .authenticate(fingerprint, getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
                @Override
                public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult r) { success.run(); }
                @Override
                public void onAuthenticationError(int code, CharSequence message) {
                    // 5 et 10 : demande annulée (par le système ou par la personne).
                    if (code != 5 && code != 10)
                        toast(message.toString());
                }
            });
    }

    private void showLock() {
        String friend = peer, friendName = peerName;
        peer = null;
        LinearLayout p = page();
        p.setGravity(Gravity.CENTER);
        label(p, "Sychat est verrouillé", 24, WHITE);
        Runnable open = () -> {
            locked = false;
            if (friend == null) showContacts(); else showChat(friend, friendName);
        };
        boolean hasPin = prefs.contains("pin");
        if (hasPin) {
            EditText pin = field(p, "Code PIN", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
            button(p, "Déverrouiller", ORANGE).setOnClickListener(v -> {
                if (hash(pin.getText().toString()).equals(prefs.getString("pin", ""))) open.run(); else toast("Code incorrect");
            });
        }
        if (Build.VERSION.SDK_INT >= 28 && (hasPin || prefs.getBoolean("bio", false))) {
            String cancel = hasPin ? "Utiliser le PIN" : "Annuler";
            button(p, "Utiliser l’empreinte", DARK).setOnClickListener(v -> askFingerprint(cancel, open));
            if (prefs.getBoolean("bio", false)) p.post(() -> askFingerprint(cancel, open));
        }
        button(p, "Accès impossible : se déconnecter", DARK).setOnClickListener(v -> logout());
    }

    private void logout() {
        prefs.edit().clear().apply();
        if (App.push) com.google.firebase.messaging.FirebaseMessaging.getInstance().deleteToken();
        memory.clear();
        badgeCache = null;
        myPhoto = myName = null;
        online = null;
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
        screenPeer = friend;
        LinearLayout head = row(p);
        TextView back = new TextView(this);
        back.setText("‹   ");
        back.setTextSize(28);
        back.setTextColor(WHITE);
        back.setOnClickListener(v -> showContacts());
        head.addView(back);
        TextView face = avatar(friendName);
        photo(face, friendPhoto);
        FrameLayout faceWrap = avatarStatus(friend, face, 42);
        head.addView(faceWrap, new LinearLayout.LayoutParams(dp(42), dp(42)));
        LinearLayout who = column();
        who.setPadding(dp(12), 0, 0, 0);
        head.addView(who, new LinearLayout.LayoutParams(0, -2, 1));
        nameLine(who, friend, friendName, 19, false);
        TextView state = statusLine(who, friend);
        state.setGravity(Gravity.START);
        dot(state, face);
        View.OnClickListener openProfile = v -> showUser(friend, () -> showChat(friend, friendName));
        who.setOnClickListener(openProfile);
        face.setOnClickListener(openProfile);
        faceWrap.setOnClickListener(openProfile);
        IconView more = new IconView(this, "more", WHITE);
        more.setOnClickListener(v -> chatMenu(v, friend));
        head.addView(more, new LinearLayout.LayoutParams(dp(44), dp(44)));
        LinearLayout list = column();
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        p.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        int current = screen;
        Runnable reload = () -> { if (current == screen && poll != null) { shown = ""; ui.removeCallbacks(poll); poll.run(); } };
        String conv = v20.privateConv(friend);
        v20.composer(p, conv, reload, () -> { push("to", friend); reload.run(); });
        LinearLayout bar = row(p);
        EditText input = field(p, "Message", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        p.removeView(input);
        bar.addView(input, new LinearLayout.LayoutParams(0, -2, 1));
        bar.setBaselineAligned(false);
        bar.setGravity(Gravity.BOTTOM);
        bar.setPadding(0, 0, 0, dp(4));
        input.setMinHeight(dp(48));
        input.setMinimumHeight(dp(48));
        swipeRight = this::showContacts;
        int id = screen;
        poll = () -> run(() -> { v20.loadReactions(conv); return new JSONArray(api("GET", "/rest/v1/messages?select=id,sender_id,content,created_at&order=id.desc&limit=100"
                + "&created_at=gt." + prefs.getString("cleared_" + friend, "1970-01-01T00:00:00Z")
                + "&or=(and(sender_id.eq." + me + ",recipient_id.eq." + friend + "),and(sender_id.eq." + friend + ",recipient_id.eq." + me + "))", null)); }, m -> {
            if (id != screen) return;
            String now = m.toString() + v20.stamp();
            if (!now.equals(shown)) {
                shown = now;
                if (m.length() > 0) prefs.edit().putLong("last", Math.max(prefs.getLong("last", 0), m.optJSONObject(0).optLong("id"))).apply();
                list.removeAllViews();
                for (int i = m.length() - 1; i >= 0; i--) {
                    JSONObject o = m.optJSONObject(i);
                    v20.bubble(list, o, o.optString("sender_id").equals(me) ? "moi" : friendName, null);
                }
                scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
            }
            ui.removeCallbacks(poll);
            ui.postDelayed(poll, 3000);
        });
        IconView send = new IconView(this, "send", 0xFF000000);
        send.setBackground(round(ORANGE));
        LinearLayout.LayoutParams sendLp = new LinearLayout.LayoutParams(dp(48), dp(48));
        sendLp.leftMargin = dp(8);
        bar.addView(send, sendLp);
        Runnable sendPrivateMessage = () -> {
            String text = input.getText().toString().trim();
            if (text.isEmpty()) return;
            if (v20.sendEdit(text)) return;
            String content = v20.wrap(text);
            run(() -> api("POST", "/rest/v1/messages", new JSONObject().put("recipient_id", friend).put("content", content)),
                x -> { push("to", friend); v20.clearReply(); input.setText(""); if (id == screen) { ui.removeCallbacks(poll); poll.run(); } });
        };
        v20.plus(bar, input);
        sendOnEnter(input, sendPrivateMessage);
        send.setOnClickListener(v -> sendPrivateMessage.run());
        run(() -> {
            try {
                JSONArray hidden = new JSONArray(api("GET", "/rest/v1/conversation_hidden?select=hidden_at&user_id=eq." + me
                        + "&other_user_id=eq." + friend + "&limit=1", null));
                if (hidden.length() > 0) prefs.edit().putString("cleared_" + friend,
                        hidden.optJSONObject(0).optString("hidden_at", "1970-01-01T00:00:00Z")).apply();
            } catch (Exception ignored) { }
            return null;
        }, x -> { if (id == screen && poll != null) poll.run(); });
    }

    @Override
    protected void onStart() { super.onStart(); if (locked && me != null) showLock(); }

    @Override
    protected void onStop() { super.onStop(); if (!picking) locked = me != null && hasLock(); if (fingerprint != null) fingerprint.cancel(); }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        return gestures.onTouchEvent(e) || super.dispatchTouchEvent(e);
    }

    @Override
    protected void onPause() { super.onPause(); visible = false; pushNow = null; ui.removeCallbacksAndMessages(null); watcher.removeCallbacks(watch); watcher.removeCallbacks(presence);
        if (me != null) net.execute(() -> {
            try { api("POST", "/rest/v1/rpc/sychat_offline", new JSONObject()); } catch (Exception ignored) { }
        });
    }

    @Override
    protected void onResume() { super.onResume(); visible = true; if (poll != null) poll.run(); watcher.removeCallbacks(watch); watcher.postDelayed(watch, 5000); watcher.removeCallbacks(presence); watcher.post(presence);
        pushNow = () -> watcher.post(() -> { watcher.removeCallbacks(watch); watcher.post(watch); });
        registerPush(); }

    @Override
    public void onBackPressed() { if (back != null) { back.run(); return; } if (me == null) { super.onBackPressed(); return; } if (peer != null) showContacts(); else super.onBackPressed(); }

    <T> void run(Job<T> job, Consumer<T> done) {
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

    /** Affiche la dernière réponse connue, puis la nouvelle seulement si elle a changé. */
    private <T> void cached(String key, Job<T> job, Consumer<T> render) {
        int asked = screen;
        @SuppressWarnings("unchecked") T old = (T) memory.get(key);
        String before = old == null ? null : old.toString();
        if (old != null) render.accept(old);
        run(job, fresh -> {
            memory.put(key, fresh);
            if (asked == screen && !fresh.toString().equals(before)) render.accept(fresh);
        });
    }

    private String friendly(Exception e) {
        String m = String.valueOf(e.getMessage());
        if (e instanceof java.io.IOException) return "Pas de connexion Internet";
        if (m.contains("invalid_credentials")) return "E-mail ou mot de passe incorrect";
        if (m.contains("email_not_confirmed")) return "Confirme d’abord ton e-mail";
        if (m.contains("23505")) return "Contact déjà ajouté";
        if (m.contains("42501")) return "Action refusée par la base de données";
        if (m.contains("over_email_send_rate_limit")) return "Trop d’e-mails envoyés, réessaie plus tard";
        return m;
    }

    private void save(JSONObject s) throws Exception {
        token = s.getString("access_token");
        me = s.getJSONObject("user").getString("id");
        prefs.edit().putString("me", me).putString("refresh", s.getString("refresh_token")).apply();
    }

    /** Un seul renouvellement à la fois, même avec plusieurs requêtes en parallèle. */
    private synchronized void refresh(String stale) throws Exception {
        if (token != null && !token.equals(stale)) return;
        JSONObject b = new JSONObject().put("refresh_token", prefs.getString("refresh", ""));
        save(new JSONObject(http("POST", "/auth/v1/token?grant_type=refresh_token", b)));
    }

    String api(String method, String path, JSONObject body) throws Exception {
        return Crypto.request(this, me, method, path, body);
    }

    String api0(String method, String path, JSONObject body) throws Exception {
        return call(method, path, body, null);
    }

    void saveKey(JSONObject key) throws Exception { apiUpsert("/rest/v1/sychat_keys", key); }

    void note(String text) { ui.post(() -> toast(text)); }

    private void publishKey() {
        String user = me;
        new Thread(() -> { try { Crypto.publish(this, user); } catch (Exception ignored) { } }).start();
    }

    private String apiUpsert(String path, JSONObject body) throws Exception {
        return call("POST", path, body, "resolution=merge-duplicates,return=minimal");
    }

    private String call(String method, String path, JSONObject body, String prefer) throws Exception {
        if (token == null) refresh(null);
        String used = token;
        try {
            return http(method, path, body, prefer);
        } catch (Exception e) {
            if (!String.valueOf(e.getMessage()).startsWith("401")) throw e;
            refresh(used);
            return http(method, path, body, prefer);
        }
    }

    private String http(String method, String path, JSONObject body) throws Exception {
        return http(method, path, body, null);
    }

    private String http(String method, String path, JSONObject body, String prefer) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(BASE + path).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(15000);
        c.setReadTimeout(15000);
        c.setRequestProperty("apikey", KEY);
        if (prefer != null) c.setRequestProperty("Prefer", prefer);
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

    int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    /** Aperçu noir dans les applis récentes quand un verrou est activé. */
    private void hidePreview() {
        boolean locks = prefs.contains("pin") || prefs.getBoolean("bio", false);
        boolean blocked = ui_.getBoolean("noshot", false);
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(!locks && !blocked);
        if (blocked || (locks && Build.VERSION.SDK_INT < 33)) getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        else getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
    }

    private void openMyProfile() {
        run(() -> new JSONArray(api("GET", "/rest/v1/profiles?select=pseudo,code&id=eq." + me, null)), r -> {
            if (r.length() > 0) showProfile(r.optJSONObject(0).optString("pseudo"), r.optJSONObject(0).optString("code"));
        });
    }

    private LinearLayout page() {
        hidePreview();
        screen++;
        screenPeer = null;
        statusViews.clear();
        poll = null;
        back = null;
        ui.removeCallbacksAndMessages(null);
        LinearLayout p = column();
        p.setPadding(dp(20), dp(20), dp(20), dp(20));
        String theme = ui_ == null ? "black" : ui_.getString("theme", "black");
        int pageColor = "dark".equals(theme) ? t(0xFF10151D) : BG;
        p.setBackgroundColor(pageColor);
        getWindow().setStatusBarColor(pageColor);
        getWindow().setNavigationBarColor(pageColor);
        setContentView(p);
        swipeLeft = swipeRight = null;
        if (slide != 0) {
            p.setTranslationX(slide * getResources().getDisplayMetrics().widthPixels);
            p.animate().translationX(0).setDuration(220).start();
            slide = 0;
        } else {
            p.setAlpha(0);
            p.setTranslationY(dp(28));
            p.setScaleX(.97f);
            p.setScaleY(.97f);
            p.animate().alpha(1).translationY(0).scaleX(1).scaleY(1).setDuration(240)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator(2f)).start();
        }
        return p;
    }

    private android.graphics.drawable.Drawable pressable(int color) {
        return new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x40FFFFFF), round(color), round(WHITE));
    }

    GradientDrawable round(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(16));
        return d;
    }

    private TextView label(LinearLayout p, String text, int size, int color) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        p.addView(t, new LinearLayout.LayoutParams(p.getOrientation() == LinearLayout.HORIZONTAL ? -2 : -1, -2));
        return t;
    }

    private void sendOnEnter(EditText input, Runnable action) {
        input.setSingleLine(true);
        input.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEND);
        input.setOnEditorActionListener((view, actionId, event) -> {
            boolean enter = actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEND
                    || (event != null && event.getKeyCode() == android.view.KeyEvent.KEYCODE_ENTER
                    && event.getAction() == android.view.KeyEvent.ACTION_UP);
            if (enter) {
                action.run();
                return true;
            }
            return false;
        });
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

    Button button(LinearLayout p, String text, int color) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(color == ORANGE ? 0xFF07120D : WHITE);
        b.setTextSize(15);
        b.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        b.setMinHeight(dp(48));
        b.setPadding(dp(16), 0, dp(16), 0);
        b.setElevation(0);
        b.setStateListAnimator(null);
        b.setBackground(pressable(color));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(52));
        lp.topMargin = dp(10);
        p.addView(b, lp);
        return b;
    }
}
