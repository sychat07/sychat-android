package fr.sychat.app;

import android.app.*;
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

    interface Job<T> { T run() throws Exception; }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("session", MODE_PRIVATE);
        me = prefs.getString("me", null);
        if (me == null) showLogin(); else showContacts();
    }

    private void showLogin() {
        LinearLayout p = page();
        p.setGravity(Gravity.CENTER);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.logo);
        p.addView(logo, new LinearLayout.LayoutParams(-1, dp(140)));
        label(p, "Sychat", 36, WHITE);
        EditText name = field(p, "Pseudo (seulement pour créer un compte)", InputType.TYPE_CLASS_TEXT);
        EditText mail = field(p, "Adresse e-mail", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        EditText pass = field(p, "Mot de passe", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        button(p, "Se connecter", ORANGE).setOnClickListener(v -> run(() -> {
            JSONObject b = new JSONObject().put("email", mail.getText().toString().trim()).put("password", pass.getText().toString());
            save(new JSONObject(http("POST", "/auth/v1/token?grant_type=password", b)));
            return null;
        }, x -> showContacts()));
        button(p, "Créer mon compte", DARK).setOnClickListener(v -> {
            String n = name.getText().toString().trim();
            if (n.length() < 3 || n.length() > 20) { toast("Pseudo : 3 à 20 caractères"); return; }
            run(() -> http("POST", "/auth/v1/signup", new JSONObject().put("email", mail.getText().toString().trim())
                    .put("password", pass.getText().toString()).put("data", new JSONObject().put("pseudo", n))),
                x -> toast("Confirme ton compte avec l’e-mail reçu, puis connecte-toi"));
        });
    }

    private void showContacts() {
        peer = null;
        LinearLayout p = page();
        int id = screen;
        label(p, "Sychat", 30, ORANGE);
        TextView mine = label(p, "Chargement...", 16, WHITE);
        mine.setTextIsSelectable(true);
        EditText code = field(p, "ID de ton ami", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        button(p, "Ajouter", ORANGE).setOnClickListener(v -> run(() -> {
            JSONArray found = new JSONArray(api("POST", "/rest/v1/rpc/find_by_code",
                    new JSONObject().put("p_code", code.getText().toString().trim())));
            if (found.length() == 0) throw new Exception("Aucun compte avec cet ID");
            String friend = found.getJSONObject(0).getString("id");
            if (friend.equals(me)) throw new Exception("C’est ton propre ID");
            api("POST", "/rest/v1/contacts", new JSONObject().put("contact_id", friend));
            return null;
        }, x -> showContacts()));
        LinearLayout list = column();
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        p.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        button(p, "Se déconnecter", DARK).setOnClickListener(v -> { prefs.edit().clear().apply(); token = me = null; showLogin(); });
        run(() -> new JSONArray(api("GET", "/rest/v1/profiles?select=id,pseudo,code&order=pseudo", null)), all -> {
            if (id != screen) return;
            for (int i = 0; i < all.length(); i++) {
                JSONObject o = all.optJSONObject(i);
                if (o.optString("id").equals(me)) {
                    mine.setText(o.optString("pseudo") + " · Ton ID : " + o.optString("code"));
                } else {
                    button(list, o.optString("pseudo"), DARK).setOnClickListener(v -> showChat(o.optString("id"), o.optString("pseudo")));
                }
            }
            if (list.getChildCount() == 0) label(list, "Aucun contact. Ajoutez chacun l’ID de l’autre.", 15, 0xFF999999);
        });
    }

    private void showChat(String friend, String friendName) {
        peer = friend;
        peerName = friendName;
        shown = "";
        LinearLayout p = page();
        button(p, "←  " + friendName, DARK).setOnClickListener(v -> showContacts());
        LinearLayout list = column();
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        p.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        EditText input = field(p, "Message", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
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
        button(p, "Envoyer", ORANGE).setOnClickListener(v -> {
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

    @Override
    protected void onPause() { super.onPause(); ui.removeCallbacksAndMessages(null); }

    @Override
    protected void onResume() { super.onResume(); if (peer != null) poll.run(); }

    @Override
    public void onBackPressed() { if (peer != null) showContacts(); else super.onBackPressed(); }

    private <T> void run(Job<T> job, Consumer<T> done) {
        net.execute(() -> {
            try {
                T result = job.run();
                ui.post(() -> done.accept(result));
            } catch (Exception e) {
                ui.post(() -> {
                    toast(friendly(e));
                    if (peer != null) { ui.removeCallbacks(poll); ui.postDelayed(poll, 8000); }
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
