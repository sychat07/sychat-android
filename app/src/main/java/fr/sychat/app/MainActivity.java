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
        TextView[] tabs = new TextView[4];
        String[] names = {"➕\nAjouter", "💬\nDiscussions", "👤\nProfil", "👥\nGroupes"};
        for (int i = 0; i < 4; i++) {
            tabs[i] = label(nav, names[i], 13, i == 1 ? ORANGE : 0xFF8A8A99);
            tabs[i].setPadding(0, dp(8), 0, dp(8));
            tabs[i].setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        }
        tabs[0].setOnClickListener(v -> addFriend());
        tabs[3].setOnClickListener(v -> { slide = 1; showGroups(); });
        swipeRight = this::addFriend;
        run(() -> new JSONArray(api("GET", "/rest/v1/profiles?select=id,pseudo,code,avatar&order=pseudo", null)), all -> {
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
                TextView face = avatar(name);
                photo(face, o.optString("avatar"));
                item.addView(face);
                String pic = o.optString("avatar");
                LinearLayout texts = column();
                texts.setPadding(dp(14), 0, 0, 0);
                label(texts, name, 17, WHITE).setGravity(Gravity.START);
                label(texts, "Ouvrir la discussion", 14, 0xFF7F8C99).setGravity(Gravity.START);
                item.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
                item.setOnLongClickListener(v -> { chatMenu(v, friend); return true; });
                item.setOnClickListener(v -> { slide = 1; friendPhoto = pic; showChat(friend, name); });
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
        menu.getMenu().add(0, 4, 0, "Supprimer le contact");
        menu.getMenu().add(0, 2, 0, "Bloquer");
        menu.getMenu().add(0, 3, 0, "Signaler");
        menu.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == 1) confirm("Effacer les messages sur ce téléphone ?", () -> {
                prefs.edit().putString("cleared_" + friend, java.time.Instant.now().toString()).apply();
                showContacts();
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
        button(p, "< retour", DARK).setOnClickListener(v -> showContacts());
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
        label(p, name, 22, WHITE);
        label(p, "ID " + code, 14, ORANGE);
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
        option(p, "Couleur", () -> {
            int[] colors = {0xFF00E676, 0xFFB388FF, 0xFF4FC3F7, 0xFFFF7043, 0xFFFF4081};
            new AlertDialog.Builder(this).setTitle("Couleur").setItems(new String[] {"Vert", "Violet", "Bleu", "Orange", "Rose"}, (d, w) -> {
                ui_.edit().putInt("accent", colors[w]).apply();
                ORANGE = colors[w];
                showProfile(name, code);
            }).show();
        });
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
            button(p, "< retour au profil", DARK).setOnClickListener(v -> showContacts());
            label(p, "Administration", 26, WHITE);
            label(p, "Gestion de la communauté Sychat", 14, 0xFF999999);
            option(p, "Utilisateurs", this::showAdminUsers);
            option(p, "Signalements", this::showAdminReports);
            option(p, "Actualiser", this::showAdminPanel);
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
                option(list, name + "  ·  " + u.optString("code"), () -> adminUserMenu(u));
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
        button(p, "< discussions", DARK).setOnClickListener(v -> showContacts());
        label(p, "Groupes", 24, WHITE);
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
                option(list, (open ? "# " : "🔒 ") + g.optString("name") + (joined ? "" : "  · rejoindre"), () -> {
                    if (joined) showGroup(g);
                    else run(() -> rpc("join_group", new JSONObject().put("p_code", g.optString("code"))), x -> showGroups());
                });
            }
        });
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
        TextView t = label(p, "\n// " + title, 13, 0xFF777777);
        t.setGravity(Gravity.START);
    }

    private void option(LinearLayout p, String text, Runnable action) {
        Button b = button(p, text + "  >", DARK);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setPadding(dp(16), 0, dp(16), 0);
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
        poll.run();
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
        back = null;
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
        d.setColor(color);
        d.setCornerRadius(dp(12));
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
