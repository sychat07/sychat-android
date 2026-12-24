package fr.sychat.app;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.*;
import android.net.Uri;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;

/** Réponses, réactions, médias, style des groupes et Boosts. */
final class V20 {
    private static final String MARK = "\u2063";
    private final MainActivity a;
    volatile JSONArray reactions = new JSONArray();
    JSONObject info = new JSONObject();
    private JSONObject reply;
    private TextView replyBar;
    private String conv, styleGroup, styleColumn;
    private Runnable refresh, sent, styleDone;

    V20(MainActivity activity) { a = activity; }

    String privateConv(String friend) {
        return a.me.compareTo(friend) < 0 ? "p_" + a.me + "_" + friend : "p_" + friend + "_" + a.me;
    }

    // ---------- Format des messages ----------

    static JSONObject meta(String content) {
        try {
            int end = content.startsWith(MARK) ? content.indexOf(MARK, 1) : -1;
            if (end > 0) return new JSONObject(content.substring(1, end));
        } catch (JSONException ignored) { }
        return new JSONObject();
    }

    static String body(String content) {
        int end = content.startsWith(MARK) ? content.indexOf(MARK, 1) : -1;
        return end > 0 ? content.substring(end + 1) : content;
    }

    static String preview(String content) {
        String type = meta(content).optString("m");
        return type.equals("img") ? "📷 Photo" : type.equals("vid") ? "🎬 Vidéo" : body(content);
    }

    /** Ajoute la citation en cours au texte à envoyer. */
    String wrap(String text) {
        return reply == null ? text : MARK + reply + MARK + text;
    }

    void clearReply() {
        reply = null;
        if (replyBar != null) replyBar.setVisibility(View.GONE);
    }

    // ---------- Conversation ----------

    /** Barre « Réponse à » et bouton photo/vidéo, à placer au-dessus du champ de saisie. */
    void composer(LinearLayout page, String conversation, Runnable onRefresh, Runnable onSent) {
        conv = conversation;
        refresh = onRefresh;
        sent = onSent;
        reply = null;
        reactions = new JSONArray();
        replyBar = a.text(page, "", 13, 0xFF9A9AA2);
        replyBar.setVisibility(View.GONE);
        replyBar.setOnClickListener(v -> clearReply());
        Button media = a.button(page, "📎 Photo ou vidéo", 0xFF141414);
        media.setLayoutParams(new LinearLayout.LayoutParams(-1, a.dp(40)));
        media.setOnClickListener(v -> {
            a.picking = true;
            a.startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("*/*")
                    .putExtra(Intent.EXTRA_MIME_TYPES, new String[] {"image/*", "video/*"}), 3);
        });
    }

    void loadReactions(String conversation) {
        try {
            reactions = new JSONArray(a.rpc("sychat_reactions_of", new JSONObject().put("p_conv", conversation)));
        } catch (Exception ignored) { }
    }

    static String key(JSONObject m) {
        return m.has("id") ? m.optString("id") : m.optString("sender_id") + "|" + m.optString("created_at");
    }

    /** Affiche un message. extra ouvre le menu du membre (groupes), ou null. */
    void bubble(LinearLayout list, JSONObject m, String author, Runnable extra) {
        String content = m.optString("content"), key = key(m);
        JSONObject meta = meta(content);
        boolean own = m.optString("sender_id").equals(a.me);
        LinearLayout box = a.column();
        box.setBackground(a.round(own ? MainActivity.ORANGE : 0xFF141414));
        box.setPadding(a.dp(14), a.dp(9), a.dp(14), a.dp(9));
        int color = own ? 0xFF000000 : 0xFFEDEDED;
        if (meta.has("q")) line(box, "↪ " + meta.optString("a") + " : " + meta.optString("q"), 12, color).setAlpha(.7f);
        String type = meta.optString("m"), path = meta.optString("p");
        if (type.equals("img")) {
            ImageView image = new ImageView(a);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            box.addView(image, new LinearLayout.LayoutParams(a.dp(220), a.dp(220)));
            a.run(() -> picture(path), bitmap -> image.setImageBitmap(bitmap));
        }
        if (type.equals("vid")) line(box, "▶ Lire la vidéo", 17, color);
        String time = "";
        try {
            time = java.time.OffsetDateTime.parse(m.optString("created_at"))
                    .atZoneSameInstant(java.time.ZoneId.systemDefault())
                    .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"));
        } catch (Exception ignored) { }
        line(box, body(content) + "   " + time, 16, color);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.gravity = own ? Gravity.END : Gravity.START;
        lp.topMargin = a.dp(6);
        list.addView(box, lp);
        gestures(box, () -> {
            try {
                String quote = preview(content);
                reply = new JSONObject().put("a", author).put("q", quote.length() > 60 ? quote.substring(0, 60) + "…" : quote);
                replyBar.setText("↪ Réponse à " + author + " : " + reply.optString("q") + "   ✕");
                replyBar.setVisibility(View.VISIBLE);
            } catch (JSONException ignored) { }
        }, () -> messageMenu(key, extra), () -> {
            if (type.equals("img") || type.equals("vid")) open(type, path);
        });
        reactionLine(list, key, lp.gravity);
    }

    private TextView line(LinearLayout p, String value, int size, int color) {
        TextView t = new TextView(a);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setMaxWidth(a.dp(250));
        p.addView(t, new LinearLayout.LayoutParams(-2, -2));
        return t;
    }

    private void gestures(View view, Runnable swipe, Runnable hold, Runnable tap) {
        int slop = ViewConfiguration.get(a).getScaledTouchSlop();
        float[] start = new float[2];
        boolean[] state = new boolean[2]; // glisse, appui long fait
        Runnable longPress = () -> { state[1] = true; hold.run(); };
        view.setOnTouchListener((v, e) -> {
            float dx = e.getRawX() - start[0], dy = e.getRawY() - start[1];
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    start[0] = e.getRawX();
                    start[1] = e.getRawY();
                    state[0] = state[1] = false;
                    v.postDelayed(longPress, ViewConfiguration.getLongPressTimeout());
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (Math.abs(dx) > slop || Math.abs(dy) > slop) v.removeCallbacks(longPress);
                    if (dx < -slop && Math.abs(dx) > Math.abs(dy)) {
                        state[0] = true;
                        v.getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    if (state[0]) v.setTranslationX(Math.max(-a.dp(90), Math.min(0, dx)));
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    v.removeCallbacks(longPress);
                    v.animate().translationX(0).setDuration(150).start();
                    if (e.getActionMasked() == MotionEvent.ACTION_UP && !state[1]) {
                        if (state[0] && dx < -a.dp(60)) swipe.run();
                        else if (!state[0] && Math.abs(dx) <= slop && Math.abs(dy) <= slop) tap.run();
                    }
                    break;
            }
            return true;
        });
    }

    private void messageMenu(String key, Runnable extra) {
        String[] emojis = {"👍", "❤️", "😂", "😮", "😢", "🔥"};
        String[] items = extra == null ? emojis : new String[] {"👍", "❤️", "😂", "😮", "😢", "🔥", "Membre…"};
        new Popup(a).setTitle("Réagir").setItems(items, (d, w) -> {
            if (w < emojis.length) react(key, emojis[w]); else extra.run();
        }).show();
    }

    private void react(String key, String emoji) {
        String c = conv;
        a.run(() -> a.rpc("sychat_react", new JSONObject().put("p_conv", c).put("p_msg", key).put("p_emoji", emoji)),
                x -> refresh.run());
    }

    private void reactionLine(LinearLayout list, String key, int gravity) {
        java.util.LinkedHashMap<String, Integer> count = new java.util.LinkedHashMap<>();
        StringBuilder who = new StringBuilder();
        boolean mine = false;
        for (int i = 0; i < reactions.length(); i++) {
            JSONObject r = reactions.optJSONObject(i);
            if (!r.optString("msg").equals(key)) continue;
            count.merge(r.optString("emoji"), 1, Integer::sum);
            who.append(r.optString("emoji")).append("  ").append(r.optString("pseudo", "Utilisateur")).append('\n');
            if (r.optString("user").equals(a.me)) mine = true;
        }
        if (count.isEmpty()) return;
        StringBuilder label = new StringBuilder();
        for (java.util.Map.Entry<String, Integer> e : count.entrySet()) label.append(e.getKey()).append(' ').append(e.getValue()).append("  ");
        TextView t = new TextView(a);
        t.setText(label.toString().trim());
        t.setTextColor(0xFFEDEDED);
        t.setBackground(a.round(0xFF222226));
        t.setPadding(a.dp(10), a.dp(3), a.dp(10), a.dp(3));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.gravity = gravity;
        list.addView(t, lp);
        boolean reacted = mine;
        t.setOnClickListener(v -> {
            Popup p = new Popup(a).setTitle("Réactions").setMessage(who.toString().trim()).setNegativeButton("Fermer", null);
            if (reacted) p.setPositiveButton("Retirer la mienne", (d, w) -> react(key, ""));
            p.show();
        });
    }

    // ---------- Médias ----------

    private byte[] transfer(String method, String path, byte[] data, String type) throws Exception {
        a.rpc("sychat_can_conv", new JSONObject().put("p_conv", path.substring(0, path.indexOf('/')))); // renouvelle la session
        HttpURLConnection c = (HttpURLConnection) new URL(MainActivity.BASE + "/storage/v1/object/"
                + (data == null ? "authenticated/" : "") + "sychat-media/" + path).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(15000);
        c.setReadTimeout(60000);
        c.setRequestProperty("apikey", MainActivity.KEY);
        c.setRequestProperty("Authorization", "Bearer " + a.token);
        if (data != null) {
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", type);
            c.setFixedLengthStreamingMode(data.length);
            try (OutputStream out = c.getOutputStream()) { out.write(data); }
        }
        if (c.getResponseCode() >= 300) throw new Exception("Média refusé (" + c.getResponseCode() + ")");
        try (InputStream in = c.getInputStream()) { return read(in); }
    }

    private static byte[] read(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[65536];
        for (int n; (n = in.read(buffer)) > 0; ) {
            out.write(buffer, 0, n);
            if (out.size() > 20 * 1024 * 1024) throw new Exception("Fichier trop lourd (20 Mo maximum)");
        }
        return out.toByteArray();
    }

    private File file(String type, String path) throws Exception {
        File f = new File(a.getCacheDir(), path.replace('/', '_'));
        if (!f.exists()) {
            byte[] data = transfer("GET", path, null, null);
            File part = File.createTempFile("media", null, a.getCacheDir());
            try (OutputStream out = new FileOutputStream(part)) { out.write(data); }
            if (!part.renameTo(f)) throw new Exception("Enregistrement impossible");
        }
        return f;
    }

    private Bitmap picture(String path) throws Exception {
        String name = file("img", path).getPath();
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = 2;
        return BitmapFactory.decodeFile(name, o);
    }

    private void open(String type, String path) {
        a.toast("Chargement…");
        a.run(() -> file(type, path), f -> {
            Dialog d = new Dialog(a, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
            if (type.equals("img")) {
                ImageView image = new ImageView(a);
                image.setImageBitmap(BitmapFactory.decodeFile(f.getPath()));
                image.setOnClickListener(v -> d.dismiss());
                d.setContentView(image);
            } else {
                VideoView video = new VideoView(a);
                video.setVideoPath(f.getPath());
                video.setMediaController(new MediaController(a));
                d.setContentView(video);
                video.start();
            }
            d.show();
        });
    }

    private byte[] jpeg(Uri uri, int max) throws Exception {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (InputStream in = a.getContentResolver().openInputStream(uri)) { BitmapFactory.decodeStream(in, null, o); }
        o.inSampleSize = 1;
        while (Math.max(o.outWidth, o.outHeight) / o.inSampleSize > max) o.inSampleSize *= 2;
        o.inJustDecodeBounds = false;
        Bitmap b;
        try (InputStream in = a.getContentResolver().openInputStream(uri)) { b = BitmapFactory.decodeStream(in, null, o); }
        if (b == null) throw new Exception("Image illisible");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.JPEG, 80, out);
        return out.toByteArray();
    }

    boolean onResult(int request, int result, Intent data) {
        if (request != 3 && request != 4) return false;
        if (result != Activity.RESULT_OK || data == null) return true;
        Uri uri = data.getData();
        a.toast("Envoi…");
        if (request == 4) {
            boolean banner = "p_banner".equals(styleColumn);
            String group = styleGroup, column = styleColumn;
            Runnable done = styleDone;
            a.run(() -> a.rpc("sychat_set_style", new JSONObject().put("p_group", group)
                    .put(column, android.util.Base64.encodeToString(jpeg(uri, banner ? 800 : 256), android.util.Base64.NO_WRAP))),
                    x -> done.run());
            return true;
        }
        String c = conv;
        Runnable done = sent;
        String quoted = reply == null ? "{}" : reply.toString();
        String mime = String.valueOf(a.getContentResolver().getType(uri));
        boolean video = mime.startsWith("video/");
        a.run(() -> {
            byte[] bytes;
            if (video) {
                try (InputStream in = a.getContentResolver().openInputStream(uri)) { bytes = read(in); }
            } else bytes = jpeg(uri, 1600);
            String path = c + "/" + java.util.UUID.randomUUID() + (video ? ".mp4" : ".jpg");
            transfer("POST", path, bytes, video ? mime : "image/jpeg");
            String content = MARK + new JSONObject(quoted).put("m", video ? "vid" : "img").put("p", path) + MARK;
            if (c.startsWith("g_")) {
                a.rpc("send_group", new JSONObject().put("p_id", c.substring(2)).put("p_content", content));
            } else {
                String[] ids = c.split("_");
                a.api("POST", "/rest/v1/messages", new JSONObject()
                        .put("recipient_id", ids[1].equals(a.me) ? ids[2] : ids[1]).put("content", content));
            }
            return null;
        }, x -> { if (c.equals(conv)) clearReply(); done.run(); });
        return true;
    }

    // ---------- Style des groupes ----------

    void loadInfo(String group) {
        try {
            info = new JSONObject(a.rpc("sychat_group_info", new JSONObject().put("p_group", group)));
        } catch (Exception ignored) { }
    }

    void header(LinearLayout head) {
        head.removeAllViews();
        JSONObject s = info.optJSONObject("style");
        if (s == null) return;
        Bitmap banner = s.isNull("banner") ? null : decode(s.optString("banner"));
        if (banner != null) {
            ImageView image = new ImageView(a);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            image.setImageBitmap(banner);
            head.addView(image, new LinearLayout.LayoutParams(-1, a.dp(90)));
        }
        Bitmap avatar = s.isNull("avatar") ? null : decode(s.optString("avatar"));
        if (avatar != null) {
            ImageView image = new ImageView(a);
            image.setImageBitmap(avatar);
            head.addView(image, new LinearLayout.LayoutParams(a.dp(48), a.dp(48)));
        }
        if (!s.isNull("description") && !s.optString("description").isEmpty()) a.text(head, s.optString("description"), 13, 0xFF9A9AA2);
        if (s.optInt("boosts") > 0) a.text(head, "🚀 " + s.optInt("boosts") + " Boosts", 12, 0xFF9A9AA2);
    }

    /** Tag coloré à côté du pseudo. */
    void tag(LinearLayout line, String user) {
        JSONObject tags = info.optJSONObject("tags"), t = tags == null ? null : tags.optJSONObject(user);
        if (t == null) return;
        TextView view = new TextView(a);
        view.setText("  [" + t.optString("tag") + "]");
        view.setTextSize(12);
        int first = Color.parseColor(t.optString("color1"));
        view.setTextColor(first);
        if (!t.isNull("color2")) view.getPaint().setShader(new LinearGradient(0, 0, a.dp(90), 0,
                first, Color.parseColor(t.optString("color2")), Shader.TileMode.MIRROR));
        line.addView(view);
    }

    private static Bitmap decode(String text) {
        try {
            byte[] bytes = android.util.Base64.decode(text, android.util.Base64.DEFAULT);
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
        } catch (Exception e) { return null; }
    }

    private void ask(String title, String hint, java.util.function.Consumer<String> done) {
        EditText input = new EditText(a);
        input.setHint(hint);
        new Popup(a).setTitle(title).setView(input)
                .setPositiveButton("OK", (d, w) -> done.accept(input.getText().toString().trim()))
                .setNegativeButton("Annuler", null).show();
    }

    private void change(String function, JSONObject body, Runnable done) {
        a.run(() -> a.rpc(function, body), x -> { a.toast("Enregistré"); done.run(); });
    }

    private static JSONObject json(Object... pairs) {
        JSONObject o = new JSONObject();
        try {
            for (int i = 0; i < pairs.length; i += 2) o.put((String) pairs[i], pairs[i + 1]);
        } catch (JSONException e) { throw new IllegalStateException(e); }
        return o;
    }

    void groupMenu(String group, Runnable done) {
        String[] items = {"Nom", "Description", "Photo", "Bannière (10 Boosts)", "Dépenser des Boosts"};
        new Popup(a).setTitle("Personnaliser le groupe").setItems(items, (d, w) -> {
            if (w == 0) ask("Nom", "30 caractères max", v -> { if (!v.isEmpty()) change("sychat_set_style", json("p_group", group, "p_name", v), done); });
            if (w == 1) ask("Description", "200 caractères max", v -> change("sychat_set_style", json("p_group", group, "p_description", v), done));
            if (w == 2 || w == 3) {
                styleGroup = group;
                styleColumn = w == 2 ? "p_avatar" : "p_banner";
                styleDone = done;
                a.picking = true;
                a.startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*"), 4);
            }
            if (w == 4) ask("Boosts à dépenser", "Nombre", v -> {
                if (v.matches("[1-9][0-9]{0,3}")) change("sychat_boost_group", json("p_group", group, "p_n", Integer.parseInt(v)), done);
                else a.toast("Nombre invalide");
            });
        }).show();
    }

    void tagMenu(String group, String user, Runnable done) {
        ask("Tag et couleur", "Ex : VIP #FF0000 (#0000FF)", v -> {
            if (v.isEmpty()) { change("sychat_set_tag", json("p_group", group, "p_user", user, "p_tag", "", "p_color1", "#FFFFFF", "p_color2", JSONObject.NULL), done); return; }
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("(.{1,16}?)\\s+(#[0-9A-Fa-f]{6})(?:\\s+(#[0-9A-Fa-f]{6}))?").matcher(v);
            if (!m.matches()) { a.toast("Format : Tag #RRGGBB, puis #RRGGBB pour un dégradé"); return; }
            change("sychat_set_tag", json("p_group", group, "p_user", user, "p_tag", m.group(1), "p_color1", m.group(2),
                    "p_color2", m.group(3) == null ? JSONObject.NULL : m.group(3)), done);
        });
    }

    // ---------- Boosts ----------

    void showStatus() {
        a.run(() -> new JSONObject(a.rpc("sychat_boost_status", new JSONObject())), s -> {
            String text = "Abonnement : " + s.optString("price") + "/mois (2 Boosts par mois)\n\n"
                    + (s.optBoolean("admin") ? "Boosts : illimités" : "Boosts disponibles : " + s.optInt("balance"))
                    + (s.isNull("expires") ? "\nAucun abonnement actif. Contacte un administrateur pour l’activer."
                            : "\nActif jusqu’au " + s.optString("expires"));
            new Popup(a).setTitle("SyChat Boost").setMessage(text).setNegativeButton("Fermer", null).show();
        });
    }

    void editPrice() {
        ask("Prix mensuel", "2,99 €", v -> { if (!v.isEmpty()) change("sychat_set_price", json("p_price", v), () -> { }); });
    }

    void adminUser(String user) {
        String[] items = {"Voir l’abonnement", "Activer ou prolonger (mois)", "Arrêter l’abonnement", "Ajouter ou retirer des Boosts"};
        new Popup(a).setTitle("Boosts").setItems(items, (d, w) -> {
            if (w == 0) a.run(() -> new JSONObject(a.rpc("sychat_boost_status", json("p_user", user))), s ->
                    a.toast("Boosts : " + s.optInt("balance") + (s.isNull("expires") ? " (pas d’abonnement)" : " (jusqu’au " + s.optString("expires") + ")")));
            if (w == 1) ask("Durée en mois", "1", v -> {
                if (v.matches("[1-9][0-9]?")) change("sychat_admin_boost", json("p_user", user, "p_months", Integer.parseInt(v), "p_delta", 0), () -> { });
                else a.toast("Nombre invalide");
            });
            if (w == 2) a.confirm("Arrêter l’abonnement ?", () ->
                    change("sychat_admin_boost", json("p_user", user, "p_months", 0, "p_delta", 0), () -> { }));
            if (w == 3) ask("Boosts à ajouter (ex : 5 ou -5)", "5", v -> {
                if (v.matches("-?[0-9]{1,4}")) change("sychat_admin_boost", json("p_user", user, "p_months", JSONObject.NULL, "p_delta", Integer.parseInt(v)), () -> { });
                else a.toast("Nombre invalide");
            });
        }).show();
    }
}
