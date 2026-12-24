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
    private static int ORANGE = 0xFF00E676;
    private static final int DARK = 0xFF141414, WHITE = 0xFFEDEDED;
    private SharedPreferences ui_;
    private boolean picking, pickingBanner;
    private String friendPhoto;
    private Runnable back;
    private final ExecutorService net = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private static final int BG = 0xFF000000;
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
        ui_ = getSharedPreferences("ui", MODE_PRIVATE);
        ORANGE = ui_.getInt("accent", 0xFF00E676);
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

        // Header inspiré d'une messagerie minimaliste : profil, marque, recherche.
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(0, dp(2), 0, dp(14));
        p.addView(head, new LinearLayout.LayoutParams(-1, dp(58)));
        TextView myAvatar = avatar("S");
        myAvatar.setLayoutParams(new LinearLayout.LayoutParams(dp(42), dp(42)));
        myAvatar.setOnClickListener(v -> run(() -> new JSONArray(api("GET", "/rest/v1/profiles?select=pseudo,code&id=eq." + me, null)), a -> {
            if (a.length() > 0) showProfile(a.optJSONObject(0).optString("pseudo"), a.optJSONObject(0).optString("code"));
        }));
        head.addView(myAvatar);
        TextView brand = new TextView(this);
        brand.setText("SYCHAT");
        brand.setTextSize(25);
        brand.setLetterSpacing(.08f);
        brand.setTypeface(android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD));
        brand.setTextColor(WHITE);
        brand.setGravity(Gravity.CENTER);
        head.addView(brand, new LinearLayout.LayoutParams(0, -1, 1));
        TextView search = new TextView(this);
        search.setText("⌕");
        search.setTextSize(34);
        search.setTextColor(WHITE);
        search.setGravity(Gravity.CENTER);
        search.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(48)));
        search.setOnClickListener(v -> addFriend());
        head.addView(search);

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

        swipeRight = this::addFriend;
        run(() -> {
            JSONArray contacts = new JSONArray(api("GET", "/rest/v1/contacts?select=contact_id&owner_id=eq." + me, null));
            JSONArray hidden = new JSONArray();
            try { hidden = new JSONArray(api("GET", "/rest/v1/conversation_hidden?select=other_user_id&user_id=eq." + me, null)); }
            catch (Exception ignored) { }
            java.util.HashSet<String> hiddenIds = new java.util.HashSet<>();
            for (int h = 0; h < hidden.length(); h++) hiddenIds.add(hidden.optJSONObject(h).optString("other_user_id"));
            JSONArray visibleContacts = new JSONArray();
            for (int i = 0; i < contacts.length(); i++) {
                String friendId = contacts.optJSONObject(i).optString("contact_id");
                if (friendId.isEmpty() || hiddenIds.contains(friendId)) continue;
                JSONArray profile = new JSONArray(api("GET", "/rest/v1/profiles?select=id,pseudo,code,avatar&id=eq." + friendId + "&limit=1", null));
                if (profile.length() > 0) visibleContacts.put(profile.optJSONObject(0));
            }
            return visibleContacts;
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
                label(texts, name, 16, WHITE).setGravity(Gravity.START);
                label(texts, "Ouvrir la discussion", 13, 0xFF8A8A8A).setGravity(Gravity.START);
                item.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
                TextView more = label(item, "⋮", 24, 0xFF9A9A9A);
                more.setLayoutParams(new LinearLayout.LayoutParams(dp(34), dp(44)));
                more.setOnClickListener(v -> chatMenu(v, friend));
                item.setOnLongClickListener(v -> { chatMenu(v, friend); return true; });
                item.setOnClickListener(v -> { friendPhoto = pic; showChat(friend, name); });
                View line = new View(this);
                line.setBackgroundColor(0xFF202020);
                LinearLayout.LayoutParams lineLp = new LinearLayout.LayoutParams(-1, dp(1));
                lineLp.leftMargin = dp(58);
                list.addView(line, lineLp);
            }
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
        menu.getMenu().add(0, 4, 0, "Supprimer le contact");
        menu.getMenu().add(0, 2, 0, "Bloquer");
        menu.getMenu().add(0, 3, 0, "Signaler");
        menu.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == 1) confirm("Supprimer définitivement cette conversation de ton compte ? Elle ne sera plus visible sur tes appareils. L’autre personne conservera sa copie.", () -> {
                run(() -> {
                    String now = java.time.Instant.now().toString();
                    apiUpsert("/rest/v1/conversation_hidden?on_conflict=user_id,other_user_id",
                            new JSONObject().put("user_id", me).put("other_user_id", friend).put("hidden_at", now));
                    prefs.edit().putString("cleared_" + friend, now).apply();
                    try { rpc("remove_contact", new JSONObject().put("p_id", friend)); } catch (Exception ignored) {}
                    return null;
                }, x -> { toast("Conversation supprimée de ton compte"); showContacts(); });
            });
            if (item.getItemId() == 4) confirm("Supprimer ce contact de ta liste ?", () ->
                run(() -> rpc("remove_contact", new JSONObject().put("p_id", friend)), x -> showContacts()));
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
                x -> { if (accept) { friendPhoto = null; showChat(friend, name); } else showContacts(); }));
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(10);
        boxes.addView(box, lp);
    }

    private void showProfile(String name, String code) {
        LinearLayout p = column();
        LinearLayout outer = page();
        swipeRight = this::showContacts;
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
        TextView profileSettings = label(profileHead, "⚙︎", 21, 0xFFB8C0CC);
        profileSettings.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(44)));
        profileSettings.setBackground(round(DARK));
        profileSettings.setOnClickListener(v -> showSettings());
        ImageView banner = new ImageView(this);
        banner.setScaleType(ImageView.ScaleType.CENTER_CROP);
        banner.setBackground(round(DARK));
        banner.setClipToOutline(true);
        p.addView(banner, new LinearLayout.LayoutParams(-1, dp(120)));
        TextView big = avatar(name);
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(dp(96), dp(96));
        size.gravity = Gravity.CENTER_HORIZONTAL;
        size.topMargin = -dp(48);
        p.addView(big, size);
        label(p, name, 24, WHITE).setTypeface(android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD));
        label(p, "ID " + code, 13, ORANGE);
        section(p, "badges du profil");
        HorizontalScrollView badgeScroll = new HorizontalScrollView(this);
        badgeScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout badgeRow = new LinearLayout(this);
        badgeRow.setOrientation(LinearLayout.HORIZONTAL);
        badgeRow.setGravity(Gravity.CENTER_VERTICAL);
        badgeScroll.addView(badgeRow, new HorizontalScrollView.LayoutParams(-2, -2));
        LinearLayout.LayoutParams badgeScrollLp = new LinearLayout.LayoutParams(-1, -2);
        badgeScrollLp.topMargin = dp(8);
        p.addView(badgeScroll, badgeScrollLp);
        label(badgeRow, "Chargement des distinctions...", 13, 0xFF8994A3).setGravity(Gravity.START);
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
                    badgeCard(badgeRow, def.optString("name"), def.optString("description"), def.optString("color"), key);
                }
            }
        });
        run(() -> new JSONArray(api("GET", "/rest/v1/profiles?select=avatar,banner&id=eq." + me, null)), a -> {
            JSONObject o = a.optJSONObject(0);
            if (id != screen || o == null) return;
            photo(big, o.optString("avatar"));
            Bitmap b = bitmap(o.optString("banner"));
            if (b != null) banner.setImageBitmap(b);
        });
        section(p, "profil");
        option(p, "Changer la photo", () -> pick(false));
        option(p, "Changer la bannière", () -> pick(true));
        option(p, "Changer le pseudo", () -> {
            EditText input = new EditText(this);
            input.setText(name);
            new AlertDialog.Builder(this).setTitle("Pseudo").setView(input).setNegativeButton("Annuler", null)
                .setPositiveButton("OK", (d, w) -> {
                    String n = input.getText().toString().trim();
                    if (n.length() < 3 || n.length() > 20) { toast("Pseudo : 3 à 20 caractères"); return; }
                    run(() -> api("PATCH", "/rest/v1/profiles?id=eq." + me, new JSONObject().put("pseudo", n)), x -> showProfile(n, code));
                }).show();
        });
        option(p, "Copier mon ID", () -> {
            getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("ID Sychat", code));
            toast("ID copié");
        });
        section(p, "apparence");
        option(p, "Thème et couleurs", this::showThemeSettings);
        option(p, "Icône de l’application", () -> new AlertDialog.Builder(this).setTitle("Icône")
            .setItems(new String[] {"Sombre", "Verte", "Claire"}, (d, w) -> {
                String[] icons = {"IconDark", "IconGreen", "IconLight"};
                for (int pass = 0; pass < 2; pass++)
                    for (int i = 0; i < 3; i++)
                        if ((i == w) == (pass == 0)) getPackageManager().setComponentEnabledSetting(
                                new ComponentName(this, getPackageName() + "." + icons[i]),
                                i == w ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED : PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                                PackageManager.DONT_KILL_APP);
                toast("L’icône change dans quelques secondes");
            }).show());
        section(p, "confidentialité");
        option(p, prefs.contains("pin") ? "Désactiver le verrou" : "Activer le verrou (PIN)", () -> {
            if (prefs.contains("pin")) { prefs.edit().remove("pin").apply(); showProfile(name, code); return; }
            EditText input = new EditText(this);
            input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
            new AlertDialog.Builder(this).setTitle("PIN (4 à 8 chiffres)").setView(input).setNegativeButton("Annuler", null)
                .setPositiveButton("OK", (d, w) -> {
                    String n = input.getText().toString();
                    if (n.length() < 4 || n.length() > 8) { toast("4 à 8 chiffres"); return; }
                    prefs.edit().putString("pin", hash(n)).apply();
                    showProfile(name, code);
                }).show();
        });
        option(p, "Personnes bloquées", this::showBlocked);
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
        option(p, "Chercher une mise à jour", () -> { toast("Recherche..."); checkUpdate(); });
        option(p, "Se déconnecter", () -> confirm("Se déconnecter ?", this::logout));
    }

    private String rpc(String function, JSONObject body) throws Exception {
        return api("POST", "/rest/v1/rpc/" + function, body);
    }


    private void showAdminPanel() {
        run(() -> new JSONArray(api("GET", "/rest/v1/user_roles?select=role&user_id=eq." + me, null)), roles -> {
            boolean admin = false;
            for (int i = 0; i < roles.length(); i++)
                if ("admin".equals(roles.optJSONObject(i).optString("role"))) admin = true;
            if (!admin) { toast("Accès administrateur refusé"); return; }
            LinearLayout p = page();
            LinearLayout top = row(p);
            TextView backAdmin = label(top, "‹", 30, WHITE);
            backAdmin.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(44)));
            backAdmin.setOnClickListener(v -> showContacts());
            label(p, "CENTRE DE CONTRÔLE", 11, ORANGE).setGravity(Gravity.START);
            TextView adminTitle = label(p, "Administration", 29, WHITE);
            adminTitle.setGravity(Gravity.START);
            adminTitle.setTypeface(android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD));
            label(p, "Gestion et modération de la communauté", 14, 0xFF8994A3).setGravity(Gravity.START);
            LinearLayout stats = row(p);
            statTile(stats, "01", "UTILISATEURS");
            statTile(stats, "02", "SIGNALEMENTS");
            section(p, "outils de gestion");
            adminTile(p, "Utilisateurs", "Rôles, informations et distinctions", "01", this::showAdminUsers);
            adminTile(p, "Signalements", "Consulter et traiter les alertes", "02", this::showAdminReports);
            adminTile(p, "Actualiser", "Recharger les données", "↻", this::showAdminPanel);
        });
    }

    private void showAdminUsers() {
        LinearLayout p = page();
        button(p, "< administration", DARK).setOnClickListener(v -> showAdminPanel());
        label(p, "Utilisateurs", 24, WHITE);
        LinearLayout list = column();
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        p.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        run(() -> new JSONArray(api("GET",
                "/rest/v1/profiles?select=id,pseudo,code,bio&order=pseudo.asc&limit=200", null)), users -> {
            if (users.length() == 0) {
                label(list, "Aucun utilisateur trouvé.", 15, 0xFF999999);
                return;
            }
            for (int i = 0; i < users.length(); i++) {
                JSONObject u = users.optJSONObject(i);
                if (u == null) continue;
                String name = u.optString("pseudo", "Utilisateur");
                LinearLayout userCard = row(list);
                userCard.setBackground(round(0xFF171D25));
                userCard.setPadding(dp(14), dp(12), dp(14), dp(12));
                TextView avatar = avatar(name);
                userCard.addView(avatar);
                LinearLayout info = column();
                info.setPadding(dp(12), 0, 0, 0);
                label(info, name, 15, WHITE).setGravity(Gravity.START);
                label(info, "ID " + u.optString("code"), 12, 0xFF8994A3).setGravity(Gravity.START);
                userCard.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
                label(userCard, "•••", 18, ORANGE);
                userCard.setOnClickListener(v -> adminUserMenu(u));
            }
        });
    }

    private void adminUserMenu(JSONObject user) {
        String id = user.optString("id");
        String name = user.optString("pseudo", "Utilisateur");
        if (id.isEmpty()) return;
        String[] actions = {"Voir les informations", "Promouvoir modérateur", "Retirer le rôle modérateur", "Attribuer un badge"};
        new AlertDialog.Builder(this).setTitle(name).setItems(actions, (d, which) -> {
            if (which == 0) {
                new AlertDialog.Builder(this).setTitle(name)
                    .setMessage("ID : " + id + "\nCode : " + user.optString("code")
                        + "\nBio : " + user.optString("bio"))
                    .setPositiveButton("Fermer", null).show();
            } else if (which == 1) {
                if (id.equals(me)) { toast("Tu es déjà administrateur"); return; }
                run(() -> {
                    JSONArray existing = new JSONArray(api("GET",
                        "/rest/v1/user_roles?select=role&user_id=eq." + id, null));
                    if (existing.length() == 0)
                        return api("POST", "/rest/v1/user_roles",
                            new JSONObject().put("user_id", id).put("role", "moderator"));
                    return api("PATCH", "/rest/v1/user_roles?user_id=eq." + id,
                        new JSONObject().put("role", "moderator"));
                }, x -> { toast(name + " est maintenant modérateur"); showAdminUsers(); });
            } else if (which == 2) {
                run(() -> api("DELETE", "/rest/v1/user_roles?user_id=eq." + id + "&role=eq.moderator", null),
                    x -> { toast("Rôle modérateur retiré"); showAdminUsers(); });
            } else if (which == 3) {
                adminAssignBadge(id, name);
            }
        }).show();
    }

    private void adminAssignBadge(String userId, String name) {
        run(() -> new JSONArray(api("GET",
                "/rest/v1/badge_definitions?select=badge_key,name,description&order=name.asc", null)), badges -> {
            if (badges.length() == 0) { toast("Aucun badge disponible"); return; }
            String[] labels = new String[badges.length()];
            for (int i = 0; i < badges.length(); i++) {
                JSONObject b = badges.optJSONObject(i);
                labels[i] = b.optString("name") + "  ·  " + b.optString("description");
            }
            new AlertDialog.Builder(this).setTitle("Badge pour " + name).setItems(labels, (d, w) -> {
                String key = badges.optJSONObject(w).optString("badge_key");
                run(() -> {
                    JSONArray existing = new JSONArray(api("GET", "/rest/v1/user_badges?select=badge_key"
                        + "&user_id=eq." + userId + "&badge_key=eq." + key, null));
                    if (existing.length() > 0) return "";
                    return api("POST", "/rest/v1/user_badges",
                        new JSONObject().put("user_id", userId).put("badge_key", key).put("awarded_by", me));
                }, x -> toast("Badge attribué à " + name));
            }).setNegativeButton("Annuler", null).show();
        });
    }

    private void showAdminReports() {
        LinearLayout p = page();
        button(p, "< administration", DARK).setOnClickListener(v -> showAdminPanel());
        label(p, "Signalements", 24, WHITE);
        LinearLayout list = column();
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        p.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        label(list, "Signalements classiques", 17, ORANGE);
        run(() -> new JSONArray(api("GET",
                "/rest/v1/reports?select=id,reporter_id,reported_id,reason,created_at&order=created_at.desc&limit=100", null)), old -> {
            if (old.length() == 0) label(list, "Aucun signalement classique.", 14, 0xFF999999);
            for (int i = 0; i < old.length(); i++) {
                JSONObject r = old.optJSONObject(i);
                if (r == null) continue;
                String reason = r.optString("reason", "Sans motif");
                option(list, reason + "  ·  " + r.optString("reported_id"), () ->
                    new AlertDialog.Builder(this).setTitle("Signalement")
                        .setMessage("Motif : " + reason + "\nAuteur : " + r.optString("reporter_id")
                            + "\nUtilisateur signalé : " + r.optString("reported_id"))
                        .setPositiveButton("Fermer", null).show());
            }
        });
        label(list, "\nSignalements détaillés", 17, ORANGE);
        run(() -> new JSONArray(api("GET",
                "/rest/v1/sychat_reports?select=id,reporter_id,reported_user_id,reason,details,status,created_at&order=created_at.desc&limit=100", null)), reports -> {
            if (reports.length() == 0) label(list, "Aucun signalement détaillé.", 14, 0xFF999999);
            for (int i = 0; i < reports.length(); i++) {
                JSONObject r = reports.optJSONObject(i);
                if (r == null) continue;
                String reportId = r.optString("id");
                String reason = r.optString("reason", "Sans motif");
                String status = r.optString("status", "pending");
                option(list, "[" + status + "] " + reason, () ->
                    new AlertDialog.Builder(this).setTitle("Signalement")
                        .setMessage("Motif : " + reason + "\nDétails : " + r.optString("details")
                            + "\nAuteur : " + r.optString("reporter_id")
                            + "\nUtilisateur signalé : " + r.optString("reported_user_id")
                            + "\nStatut : " + status)
                        .setNegativeButton("Fermer", null)
                        .setPositiveButton("Marquer examiné", (dlg, w) ->
                            run(() -> api("PATCH", "/rest/v1/sychat_reports?id=eq." + reportId,
                                    new JSONObject().put("status", "reviewed")),
                                x -> { toast("Signalement mis à jour"); showAdminReports(); }))
                        .setNeutralButton("Clôturer", (dlg, w) ->
                            run(() -> api("PATCH", "/rest/v1/sychat_reports?id=eq." + reportId,
                                    new JSONObject().put("status", "closed")),
                                x -> { toast("Signalement clôturé"); showAdminReports(); })).show());
            }
        });
    }

    private void showBlocked() {
        run(() -> new JSONArray(rpc("blocked_list", new JSONObject())), a -> {
            if (a.length() == 0) { toast("Personne n’est bloqué"); return; }
            String[] names = new String[a.length()];
            for (int i = 0; i < names.length; i++) names[i] = a.optJSONObject(i).optString("pseudo");
            new AlertDialog.Builder(this).setTitle("Toucher pour débloquer").setItems(names, (d, w) ->
                run(() -> api("DELETE", "/rest/v1/refused?blocked_id=eq." + a.optJSONObject(w).optString("id"), null),
                    x -> toast(names[w] + " débloqué"))).show();
        });
    }

    private void showGroups() {
        if (locked) return;
        peer = null;
        LinearLayout p = page();
        int id = screen;
        back = swipeRight = this::showContacts;
        LinearLayout gh = row(p);
        TextView backGroups = label(gh, "‹", 30, WHITE);
        backGroups.setLayoutParams(new LinearLayout.LayoutParams(dp(42), dp(46)));
        backGroups.setOnClickListener(v -> showContacts());
        TextView groupTitle = label(gh, "Groupes", 25, WHITE);
        groupTitle.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        groupTitle.setTypeface(android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD));
        groupTitle.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        TextView addGroup = label(gh, "+", 29, ORANGE);
        addGroup.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(46)));
        addGroup.setBackground(round(DARK));
        addGroup.setOnClickListener(v -> showGroupActions());
        option(p, "Créer un groupe", this::createGroup);
        option(p, "Rejoindre avec un code", () -> {
            EditText code = new EditText(this);
            new AlertDialog.Builder(this).setTitle("Code du groupe").setView(code).setNegativeButton("Annuler", null)
                .setPositiveButton("Rejoindre", (d, w) -> run(() -> rpc("join_group",
                        new JSONObject().put("p_code", code.getText().toString().trim())), x -> showGroups())).show();
        });
        LinearLayout list = column();
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        p.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        run(() -> new JSONArray(rpc("list_groups", new JSONObject())), a -> {
            if (id != screen) return;
            for (int i = 0; i < a.length(); i++) {
                JSONObject g = a.optJSONObject(i);
                boolean joined = g.optBoolean("joined"), open = g.optBoolean("is_public");
                LinearLayout card = row(list);
                card.setBackground(round(0xFF171D25));
                card.setPadding(dp(15), dp(15), dp(15), dp(15));
                TextView symbol = label(card, open ? "◇" : "▣", 22, ORANGE);
                symbol.setLayoutParams(new LinearLayout.LayoutParams(dp(36), dp(42)));
                LinearLayout details = column();
                details.setPadding(dp(10), 0, 0, 0);
                label(details, g.optString("name"), 16, WHITE).setGravity(Gravity.START);
                label(details, open ? "Groupe public" : "Groupe privé", 12, 0xFF8994A3).setGravity(Gravity.START);
                card.addView(details, new LinearLayout.LayoutParams(0, -2, 1));
                label(card, joined ? "OUVRIR  ›" : "REJOINDRE  +", 11, joined ? ORANGE : 0xFFB8C0CC);
                card.setOnClickListener(v -> {
                    if (joined) showGroup(g);
                    else run(() -> rpc("join_group", new JSONObject().put("p_code", g.optString("code"))), x -> showGroups());
                });
            }
        });
    }

    private void showQuickActions() {
        Dialog dialog = new Dialog(this);
        LinearLayout sheet = column();
        sheet.setBackground(round(0xFF1B1B1B));
        sheet.setPadding(dp(22), dp(18), dp(22), dp(24));
        LinearLayout titleRow = row(sheet);
        TextView title = label(titleRow, "Démarrer une conversation", 21, WHITE);
        title.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        title.setTypeface(android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD));
        title.setLayoutParams(new LinearLayout.LayoutParams(0, dp(52), 1));
        TextView close = label(titleRow, "×", 30, 0xFFB8B8B8);
        close.setLayoutParams(new LinearLayout.LayoutParams(dp(42), dp(48)));
        close.setOnClickListener(v -> dialog.dismiss());
        quickAction(sheet, "▢", "Nouveau message", "Ajouter un contact avec son ID Sychat", () -> { dialog.dismiss(); addFriend(); });
        quickAction(sheet, "♧", "Créer un groupe", "Lancer une conversation de groupe", () -> { dialog.dismiss(); createGroup(); });
        quickAction(sheet, "◎", "Rejoindre la communauté", "Entrer le code d’un groupe", () -> { dialog.dismiss(); joinGroupByCode(); });
        quickAction(sheet, "+", "Inviter un ami", "Partager ton identifiant Sychat", () -> { dialog.dismiss(); showInvite(); });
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
        TextView icon = label(item, glyph, 25, WHITE);
        icon.setBackground(round(0xFF292929));
        icon.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(48)));
        LinearLayout info = column();
        info.setPadding(dp(16), 0, 0, 0);
        label(info, title, 16, WHITE).setGravity(Gravity.START);
        label(info, subtitle, 12, 0xFF999999).setGravity(Gravity.START);
        item.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
        item.setOnClickListener(v -> action.run());
        View divider = new View(this);
        divider.setBackgroundColor(0xFF353535);
        parent.addView(divider, new LinearLayout.LayoutParams(-1, dp(1)));
    }

    private void showInvite() {
        run(() -> new JSONArray(api("GET", "/rest/v1/profiles?select=code&id=eq." + me, null)), a -> {
            if (a.length() == 0) { toast("Identifiant introuvable"); return; }
            String code = a.optJSONObject(0).optString("code");
            new AlertDialog.Builder(this).setTitle("Inviter un ami")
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
        new AlertDialog.Builder(this).setTitle("Rejoindre un groupe").setView(code)
            .setNegativeButton("Annuler", null)
            .setPositiveButton("Rejoindre", (dlg, which) -> run(() -> rpc("join_group", new JSONObject().put("p_code", code.getText().toString().trim())), x -> showGroups())).show();
    }

    private void showGroupActions() {
        new AlertDialog.Builder(this).setTitle("Actions des groupes")
            .setItems(new String[] {"Créer un groupe", "Rejoindre avec un code"}, (d, w) -> {
                if (w == 0) createGroup(); else joinGroupByCode();
            }).show();
    }

    private void showSettings() {
        LinearLayout p = page();
        LinearLayout head = row(p);
        TextView backSettings = label(head, "‹", 30, WHITE);
        backSettings.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(44)));
        backSettings.setOnClickListener(v -> showContacts());
        label(head, "Paramètres", 25, WHITE).setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        label(p, "Personnalise ton expérience Sychat.", 14, 0xFF8994A3).setGravity(Gravity.START);
        section(p, "personnalisation");
        option(p, "Thème et couleurs", this::showThemeSettings);
        option(p, "Notifications", () -> {
            ui_.edit().putBoolean("notif", !ui_.getBoolean("notif", true)).apply();
            toast(ui_.getBoolean("notif", true) ? "Notifications activées" : "Notifications désactivées");
            showSettings();
        });
        option(p, "Icône de l’application", () -> new AlertDialog.Builder(this).setTitle("Icône de l’application")
            .setItems(new String[] {"Sombre", "Verte", "Claire"}, (d, w) -> {
                String[] icons = {"IconDark", "IconGreen", "IconLight"};
                for (int i = 0; i < 3; i++) getPackageManager().setComponentEnabledSetting(new ComponentName(this, getPackageName() + "." + icons[i]), i == w ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED : PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
                toast("Icône mise à jour");
            }).show());
        section(p, "compte et sécurité");
        option(p, "Mon profil", () -> run(() -> new JSONArray(api("GET", "/rest/v1/profiles?select=pseudo,code&id=eq." + me, null)), a -> { if (a.length() > 0) showProfile(a.optJSONObject(0).optString("pseudo"), a.optJSONObject(0).optString("code")); }));
        option(p, "Personnes bloquées", this::showBlocked);
        option(p, prefs.contains("pin") ? "Désactiver le verrouillage PIN" : "Activer le verrouillage PIN", () -> {
            if (prefs.contains("pin")) { prefs.edit().remove("pin").apply(); toast("Verrouillage désactivé"); showSettings(); return; }
            EditText pin = new EditText(this); pin.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
            new AlertDialog.Builder(this).setTitle("Créer un code PIN").setView(pin).setNegativeButton("Annuler", null).setPositiveButton("Valider", (d,w) -> { String value=pin.getText().toString(); if(value.length()<4||value.length()>8){toast("Entre 4 à 8 chiffres");return;} prefs.edit().putString("pin",hash(value)).apply(); showSettings(); }).show();
        });
        option(p, "Se déconnecter", () -> confirm("Se déconnecter ?", this::logout));
        section(p, "à propos");
        option(p, "Rechercher une mise à jour", () -> { toast("Recherche en cours..."); checkUpdate(); });
    }

    private void showThemeSettings() {
        LinearLayout p = page();
        LinearLayout h = row(p);
        TextView backTheme = label(h, "‹", 30, WHITE); backTheme.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(44))); backTheme.setOnClickListener(v -> showSettings());
        label(h, "Thème et couleurs", 23, WHITE).setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        label(p, "Choisis une apparence sobre et lisible.", 14, 0xFF8994A3).setGravity(Gravity.START);
        section(p, "couleur d’accentuation");
        int[] colors = {0xFF00D68F, 0xFF9B8CFF, 0xFF5AA9FF, 0xFFFF7043, 0xFFFF6B9D, 0xFFE6EAF0};
        String[] names = {"Émeraude", "Lavande", "Bleu", "Corail", "Rose", "Argent"};
        for (int i=0;i<colors.length;i++) { final int c=colors[i]; final String n=names[i]; Button b=button(p, n, 0xFF202833); b.setTextColor(c); b.setCompoundDrawablePadding(dp(12)); b.setOnClickListener(v->{ORANGE=c;ui_.edit().putInt("accent",c).apply();getWindow().setStatusBarColor(BG);toast("Accentuation mise à jour");showThemeSettings();}); }
        section(p, "style de l’application");
        option(p, "Mode sombre graphite", () -> { ui_.edit().putString("theme", "dark").apply(); toast("Thème graphite activé"); });
        option(p, "Mode noir profond", () -> { ui_.edit().putString("theme", "black").apply(); toast("Thème noir activé"); });
    }

    private void badgeCard(LinearLayout parent, String name, String desc, String color, String key) {
        int c = parseBadgeColor(color, key);
        LinearLayout card = column();
        card.setGravity(Gravity.CENTER);
        card.setBackground(round(0xFF1B2432));
        card.setPadding(dp(10), dp(10), dp(10), dp(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(142), dp(118));
        lp.rightMargin = dp(10);
        parent.addView(card, lp);

        BadgeGlyph mark = new BadgeGlyph(this, key, c);
        mark.setBackground(round(0xFF26364E));
        LinearLayout.LayoutParams markLp = new LinearLayout.LayoutParams(-1, dp(48));
        card.addView(mark, markLp);

        TextView title = new TextView(this);
        title.setText(name);
        title.setTextSize(13);
        title.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        title.setTextColor(WHITE);
        title.setGravity(Gravity.CENTER);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(-1, -2);
        titleLp.topMargin = dp(7);
        card.addView(title, titleLp);

        TextView description = new TextView(this);
        description.setText(desc);
        description.setTextSize(10);
        description.setTextColor(0xFF9AA7B8);
        description.setGravity(Gravity.CENTER);
        description.setMaxLines(2);
        description.setEllipsize(android.text.TextUtils.TruncateAt.END);
        card.addView(description, new LinearLayout.LayoutParams(-1, -2));
    }
    private final class BadgeGlyph extends View {
        private final String kind;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int tint;
        BadgeGlyph(Context context, String kind, int tint) { super(context); this.kind = kind; this.tint = tint; }
        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            float scale = dp(1);
            paint.setColor(tint); paint.setStyle(Paint.Style.FILL);
            if ("verified".equals(kind)) {
                Path shield = new Path();
                shield.moveTo(cx, cy-dp(15)); shield.lineTo(cx+dp(13), cy-dp(9));
                shield.lineTo(cx+dp(11), cy+dp(5)); shield.quadTo(cx, cy+dp(20), cx-dp(11), cy+dp(5));
                shield.lineTo(cx-dp(13), cy-dp(9)); shield.close(); canvas.drawPath(shield, paint);
                paint.setColor(0xFF101820); paint.setStrokeWidth(dp(2.4)); paint.setStyle(Paint.Style.STROKE);
                Path tick = new Path(); tick.moveTo(cx-dp(6),cy); tick.lineTo(cx-dp(1),cy+dp(5)); tick.lineTo(cx+dp(7),cy-dp(5)); canvas.drawPath(tick,paint);
            } else if ("founder".equals(kind)) {
                Path diamond = new Path(); diamond.moveTo(cx,cy-dp(16)); diamond.lineTo(cx+dp(14),cy); diamond.lineTo(cx,cy+dp(16)); diamond.lineTo(cx-dp(14),cy); diamond.close(); canvas.drawPath(diamond,paint);
                paint.setColor(0x55FFFFFF); paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(dp(1.2)); canvas.drawPath(diamond,paint);
            } else if ("admin".equals(kind)) {
                Path crown = new Path(); crown.moveTo(cx-dp(16),cy+dp(10)); crown.lineTo(cx-dp(13),cy-dp(8)); crown.lineTo(cx-dp(4),cy+dp(1)); crown.lineTo(cx,cy-dp(13)); crown.lineTo(cx+dp(5),cy+dp(1)); crown.lineTo(cx+dp(14),cy-dp(8)); crown.lineTo(cx+dp(16),cy+dp(10)); crown.close(); canvas.drawPath(crown,paint);
                canvas.drawRoundRect(cx-dp(15),cy+dp(12),cx+dp(15),cy+dp(16),dp(2),dp(2),paint);
            } else {
                Path hex = new Path(); for(int i=0;i<6;i++){ double a=Math.PI/3*i-Math.PI/2; float x=cx+(float)Math.cos(a)*dp(15), y=cy+(float)Math.sin(a)*dp(15); if(i==0)hex.moveTo(x,y);else hex.lineTo(x,y);} hex.close(); canvas.drawPath(hex,paint);
                paint.setColor(0xFF101820); paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(dp(2)); canvas.drawCircle(cx,cy,dp(5),paint);
            }
        }
    }

    private int parseBadgeColor(String value, String key) {
        try { if(value != null && value.matches("#?[0-9A-Fa-f]{6,8}")) return android.graphics.Color.parseColor(value.startsWith("#")?value:"#"+value); } catch(Exception ignored) {}
        if("admin".equals(key)) return 0xFFFFC857; if("founder".equals(key)) return 0xFFB58CFF; if("verified".equals(key)) return 0xFF55B7FF; if("moderator".equals(key)) return 0xFF55D6A0; return ORANGE;
    }
    private void statTile(LinearLayout parent, String value, String title) {
        LinearLayout tile=column(); tile.setBackground(round(0xFF1A222D)); tile.setPadding(dp(12),dp(12),dp(12),dp(12)); LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.rightMargin=dp(8);parent.addView(tile,lp);label(tile,value,22,ORANGE);label(tile,title,9,0xFF9AA4B2);
    }
    private void adminTile(LinearLayout parent, String title, String subtitle, String mark, Runnable action) {
        LinearLayout tile = row(parent);
        tile.setBackground(round(0xFF1A222D));
        tile.setPadding(dp(16), dp(16), dp(16), dp(16));
        tile.setMinimumHeight(dp(82));

        TextView icon = new TextView(this);
        icon.setText(mark);
        icon.setTextSize(18);
        icon.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        icon.setTextColor(ORANGE);
        icon.setGravity(Gravity.CENTER);
        icon.setBackground(round(0xFF26364E));
        tile.addView(icon, new LinearLayout.LayoutParams(dp(46), dp(46)));

        LinearLayout info = column();
        info.setPadding(dp(14), 0, dp(8), 0);
        TextView heading = new TextView(this);
        heading.setText(title);
        heading.setTextSize(16);
        heading.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        heading.setTextColor(WHITE);
        info.addView(heading, new LinearLayout.LayoutParams(-1, -2));
        TextView detail = new TextView(this);
        detail.setText(subtitle);
        detail.setTextSize(12);
        detail.setTextColor(0xFF8994A3);
        info.addView(detail, new LinearLayout.LayoutParams(-1, -2));
        tile.addView(info, new LinearLayout.LayoutParams(0, -2, 1));

        TextView arrow = new TextView(this);
        arrow.setText("›");
        arrow.setTextSize(27);
        arrow.setTextColor(0xFF9AA4B2);
        arrow.setGravity(Gravity.CENTER);
        tile.addView(arrow, new LinearLayout.LayoutParams(dp(24), -1));
        tile.setOnClickListener(v -> action.run());
    }

    private void createGroup() {
        EditText name = new EditText(this);
        name.setHint("Nom (3 à 30 caractères)");
        new AlertDialog.Builder(this).setTitle("Nouveau groupe").setView(name)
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
        int id = screen;
        shown = "";
        back = swipeRight = this::showGroups;
        button(p, "< " + g.optString("name"), DARK).setOnClickListener(v -> showGroups());
        option(p, "Code : " + g.optString("code") + " (copier)", () -> {
            getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Code", g.optString("code")));
            toast("Code copié");
        });
        option(p, owner ? "Supprimer le groupe" : "Quitter le groupe", () -> confirm("Confirmer ?", () ->
            run(() -> rpc("leave_group", new JSONObject().put("p_id", group)), x -> showGroups())));
        LinearLayout list = column();
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        p.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        EditText input = field(p, "Message", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        poll = () -> run(() -> new JSONArray(rpc("group_history", new JSONObject().put("p_id", group))), m -> {
            if (id != screen) return;
            if (!m.toString().equals(shown)) {
                shown = m.toString();
                list.removeAllViews();
                for (int i = m.length() - 1; i >= 0; i--) {
                    JSONObject o = m.optJSONObject(i);
                    bubble(list, o);
                    String sender = o.optString("sender_id");
                    if (!sender.equals(me)) list.getChildAt(list.getChildCount() - 1).setOnLongClickListener(v -> {
                        memberMenu(group, sender, o.optString("pseudo"), owner);
                        return true;
                    });
                }
                scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
            }
            ui.removeCallbacks(poll);
            ui.postDelayed(poll, 3000);
        });
        button(p, "Envoyer", ORANGE).setOnClickListener(v -> {
            String text = input.getText().toString().trim();
            if (text.isEmpty()) return;
            run(() -> rpc("send_group", new JSONObject().put("p_id", group).put("p_content", text)),
                x -> { input.setText(""); if (id == screen) { ui.removeCallbacks(poll); poll.run(); } });
        });
        poll.run();
    }

    private void memberMenu(String group, String user, String name, boolean owner) {
        String[] actions = owner ? new String[] {"Signaler", "Bloquer", "Exclure du groupe"} : new String[] {"Signaler", "Bloquer"};
        new AlertDialog.Builder(this).setTitle(name).setItems(actions, (d, w) -> {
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

    private void option(LinearLayout p, String text, Runnable action) {
        Button b = button(p, text + "     ›", DARK);
        b.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        b.setPadding(dp(18), 0, dp(16), 0);
        b.setTextSize(15);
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
        Bitmap source = bitmap(text);
        if (source == null) return;
        Bitmap circle = Bitmap.createBitmap(source.getWidth(), source.getHeight(), Bitmap.Config.ARGB_8888);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setShader(new BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        new Canvas(circle).drawCircle(source.getWidth() / 2f, source.getHeight() / 2f, source.getWidth() / 2f, paint);
        view.setText("");
        view.setBackground(new BitmapDrawable(getResources(), circle));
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
        TextView face = avatar(friendName);
        photo(face, friendPhoto);
        head.addView(face);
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

    private void bubble(LinearLayout list, JSONObject m) {
        boolean own = m.optString("sender_id").equals(me);
        TextView t = new TextView(this);
        String time = java.time.OffsetDateTime.parse(m.optString("created_at"))
                .atZoneSameInstant(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"));
        t.setText((own || !m.has("pseudo") ? "" : m.optString("pseudo") + "\n") + m.optString("content") + "   " + time);
        t.setTextSize(16);
        t.setTextColor(WHITE);
        t.setBackground(round(own ? ORANGE : DARK));
        if (own) t.setTextColor(0xFF000000);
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
    protected void onStop() { super.onStop(); if (!picking) locked = me != null && prefs.contains("pin"); }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        return gestures.onTouchEvent(e) || super.dispatchTouchEvent(e);
    }

    @Override
    protected void onPause() { super.onPause(); visible = false; ui.removeCallbacksAndMessages(null); }

    @Override
    protected void onResume() { super.onResume(); visible = true; if (poll != null) poll.run(); }

    @Override
    public void onBackPressed() { if (back != null) { back.run(); return; } if (me == null) { super.onBackPressed(); return; } if (peer != null) showContacts(); else super.onBackPressed(); }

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

    private String apiUpsert(String path, JSONObject body) throws Exception {
        if (token == null) refresh();
        try {
            return http("POST", path, body, "resolution=merge-duplicates,return=minimal");
        } catch (Exception e) {
            if (!String.valueOf(e.getMessage()).startsWith("401")) throw e;
            token = null;
            refresh();
            return http("POST", path, body, "resolution=merge-duplicates,return=minimal");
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
        back = null;
        ui.removeCallbacksAndMessages(null);
        LinearLayout p = column();
        p.setPadding(dp(20), dp(20), dp(20), dp(20));
        String theme = ui_ == null ? "black" : ui_.getString("theme", "black");
        int pageColor = "dark".equals(theme) ? 0xFF10151D : BG;
        p.setBackgroundColor(pageColor);
        getWindow().setStatusBarColor(pageColor);
        getWindow().setNavigationBarColor(pageColor);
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
        b.setTextColor(color == ORANGE ? 0xFF07120D : WHITE);
        b.setTextSize(15);
        b.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        b.setMinHeight(dp(48));
        b.setPadding(dp(16), 0, dp(16), 0);
        b.setElevation(0);
        b.setBackground(round(color));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(52));
        lp.topMargin = dp(10);
        p.addView(b, lp);
        return b;
    }
}
