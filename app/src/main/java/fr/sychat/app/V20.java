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
    volatile JSONArray reactions = new JSONArray(), edits = new JSONArray();
    private String editing, editMeta;
    private EditText input;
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
        return type.equals("img") ? "Photo" : type.equals("vid") ? "Vidéo" : type.equals("aud") ? "Vocal" : body(content);
    }

    /** Ajoute la citation en cours au texte à envoyer. */
    String wrap(String text) {
        return reply == null ? text : MARK + reply + MARK + text;
    }

    void clearReply() {
        reply = null;
        editing = null;
        if (replyBar != null) replyBar.setVisibility(View.GONE);
    }

    // ---------- Conversation ----------

    /** Barre « Réponse / Modification », à placer au-dessus de la saisie. */
    void composer(LinearLayout page, String conversation, Runnable onRefresh, Runnable onSent) {
        conv = conversation;
        refresh = onRefresh;
        sent = onSent;
        reply = null;
        editing = null;
        reactions = new JSONArray();
        edits = new JSONArray();
        replyBar = a.text(page, "", 13, MainActivity.t(0xFF9A9AA2));
        replyBar.setPadding(a.dp(8), a.dp(6), a.dp(8), 0);
        replyBar.setVisibility(View.GONE);
        replyBar.setOnClickListener(v -> {
            if (editing != null) input.setText("");
            clearReply();
        });
    }

    /** Bouton « + » à gauche du champ. */
    void plus(LinearLayout bar, EditText field) {
        input = field;
        TextView plus = new TextView(a);
        plus.setText("+");
        plus.setTextSize(26);
        plus.setTextColor(MainActivity.t(0xFFEDEDED));
        plus.setGravity(Gravity.CENTER);
        plus.setBackground(a.round(MainActivity.t(0xFF141414)));
        ((android.graphics.drawable.GradientDrawable) plus.getBackground()).setShape(android.graphics.drawable.GradientDrawable.OVAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(a.dp(48), a.dp(48));
        lp.rightMargin = a.dp(8);
        bar.addView(plus, 0, lp);
        TextView mic = new TextView(a);
        a.decorate(mic, "Vocal");
        mic.setPadding(a.dp(11), 0, 0, 0);
        mic.setGravity(Gravity.CENTER_VERTICAL);
        mic.setBackground(micShape(false));
        LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(a.dp(48), a.dp(48));
        place.rightMargin = a.dp(8);
        bar.addView(mic, 1, place);
        bar.post(() -> {
            ((View) bar.getParent()).setBackground(new Wallpaper(a.wallpaper(), a.getResources().getDisplayMetrics().density));
            android.graphics.drawable.GradientDrawable pill = a.round(MainActivity.LIGHT ? 0xFFFFFFFF : 0xFF212A33);
            pill.setCornerRadius(a.dp(24));
            field.setBackground(pill);
            // Micro tant que le champ est vide, envoi dès qu'on écrit.
            View send = bar.getChildAt(bar.getChildCount() - 1);
            send.setBackground(micShape(false));
            ((android.graphics.drawable.GradientDrawable) send.getBackground()).setColor(MainActivity.ORANGE);
            bar.removeView(mic);
            bar.addView(mic);
            Runnable swap = () -> {
                boolean empty = field.getText().length() == 0;
                mic.setVisibility(empty ? View.VISIBLE : View.GONE);
                send.setVisibility(empty ? View.GONE : View.VISIBLE);
            };
            field.addTextChangedListener(new android.text.TextWatcher() {
                public void beforeTextChanged(CharSequence s, int x, int y, int z) { }
                public void onTextChanged(CharSequence s, int x, int y, int z) { swap.run(); }
                public void afterTextChanged(android.text.Editable e) { }
            });
            place.rightMargin = 0;
            place.leftMargin = a.dp(8);
            mic.setLayoutParams(place);
            swap.run();
        });
        mic.setOnClickListener(x -> { if (recorder == null) startVoice(mic); else stopVoice(true); });
        plus.setOnClickListener(v -> {
            a.picking = true;
            a.startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("*/*")
                    .putExtra(Intent.EXTRA_MIME_TYPES, new String[] {"image/*", "video/*"}), 3);
        });
    }

    /** En mode modification, enregistre au lieu d'envoyer un nouveau message. */
    boolean sendEdit(String text) {
        if (editing == null) return false;
        String key = editing, content = editMeta + text, c = conv;
        a.run(() -> a.rpc("sychat_edit", new JSONObject().put("p_conv", c).put("p_msg", key)
                .put("p_content", content).put("p_deleted", false)), x -> {
            if (!c.equals(conv)) return;
            input.setText("");
            clearReply();
            refresh.run();
        });
        return true;
    }

    String stamp() {
        return reactions.toString() + edits;
    }

    void loadReactions(String conversation) {
        try {
            reactions = new JSONArray(a.rpc("sychat_reactions_of", new JSONObject().put("p_conv", conversation)));
        } catch (Exception ignored) { }
        try {
            edits = new JSONArray(a.rpc("sychat_edits_of", new JSONObject().put("p_conv", conversation)));
        } catch (Exception ignored) { }
    }

    static String key(JSONObject m) {
        return m.has("id") ? m.optString("id") : m.optString("sender_id") + "|" + m.optString("created_at");
    }

    /** Affiche un message. extra ouvre le menu du membre (groupes), ou null. */
    void bubble(LinearLayout list, JSONObject m, String author, Runnable extra) {
        String content = m.optString("content"), key = key(m);

        String sender = m.optString("sender_id");
        boolean own = sender.equals(a.me), deleted = false, edited = false;
        for (int i = 0; i < edits.length(); i++) {
            JSONObject e = edits.optJSONObject(i);
            if (!e.optString("msg").equals(key)) continue;
            boolean author_ = e.optString("user").equals(sender);
            if (e.optBoolean("deleted") && (author_ || e.optBoolean("manager"))) deleted = true;
            else if (author_ && !e.optBoolean("deleted")) { content = e.optString("content"); edited = true; }
        }
        if (deleted) content = "Message supprimé";
        String shownText = content;
        JSONObject meta = meta(content);
        LinearLayout box = a.column();
        android.graphics.drawable.GradientDrawable skin = a.round(own ? MainActivity.ORANGE : MainActivity.LIGHT ? 0xFFFFFFFF : 0xFF212A33);
        float big = a.dp(18), tail = a.dp(3);
        skin.setCornerRadii(new float[] {big, big, big, big, own ? tail : big, own ? tail : big, own ? big : tail, own ? big : tail});
        box.setBackground(skin);
        box.setPadding(a.dp(14), a.dp(9), a.dp(14), a.dp(9));
        int color = own ? 0xFF000000 : MainActivity.t(0xFFEDEDED);
        if (meta.has("q")) line(box, "↪ " + meta.optString("a") + " : " + meta.optString("q"), 12, color).setAlpha(.7f);
        String type = meta.optString("m"), path = meta.optString("p");
        if (type.equals("img")) {
            ImageView image = new ImageView(a);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            box.addView(image, new LinearLayout.LayoutParams(a.dp(220), a.dp(220)));
            a.run(() -> picture(path), bitmap -> image.setImageBitmap(bitmap));
        }
        if (type.equals("vid")) line(box, "▶ Lire la vidéo", 17, color);
        if (type.equals("aud")) {
            int s = meta.optInt("s");
            line(box, "▶  Vocal  " + s / 60 + ":" + String.format("%02d", s % 60), 17, color);
        }
        String time = "";
        try {
            time = java.time.OffsetDateTime.parse(m.optString("created_at"))
                    .atZoneSameInstant(java.time.ZoneId.systemDefault())
                    .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"));
        } catch (Exception ignored) { }
        line(box, body(shownText), 16, color);
        TextView stamp = new TextView(a);
        stamp.setText((edited && !deleted ? "modifié " : "") + time);
        stamp.setTextSize(11);
        stamp.setTextColor(color);
        stamp.setAlpha(.55f);
        LinearLayout.LayoutParams corner = new LinearLayout.LayoutParams(-2, -2);
        corner.gravity = Gravity.END;
        box.addView(stamp, corner);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.gravity = own ? Gravity.END : Gravity.START;
        lp.topMargin = a.dp(6);
        list.addView(box, lp);
        boolean gone = deleted;
        Runnable answer = () -> {
            try {
                String quote = preview(shownText);
                reply = new JSONObject().put("a", author).put("q", quote.length() > 60 ? quote.substring(0, 60) + "…" : quote);
                editing = null;
                replyBar.setText("Réponse à " + author + " : " + reply.optString("q") + "   ✕");
                replyBar.setVisibility(View.VISIBLE);
            } catch (JSONException ignored) { }
        };
        gestures(box, () -> { if (!gone) answer.run(); },
                () -> { if (!gone) messageMenu(key, shownText, own, answer, extra); },
                () -> { if (type.equals("img") || type.equals("vid")) open(type, path); else if (type.equals("aud")) play(path); });
        if (!gone) reactionLine(list, key, lp.gravity);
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

    private void messageMenu(String key, String content, boolean own, Runnable answer, Runnable extra) {
        Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout sheet = a.column();
        sheet.setPadding(a.dp(12), a.dp(14), a.dp(12), a.dp(12));
        sheet.setBackground(a.round(MainActivity.t(0xFF1B1B1F)));
        String[] emojis = {"👍", "👎", "❤️", "🔥", "😂", "🤣", "😊", "😍", "😎", "🤔", "😮", "😱",
                "😢", "😭", "😡", "🤬", "💀", "🤡", "👀", "🙏", "👏", "💪", "🎉", "💯"};
        LinearLayout row = null;
        for (int i = 0; i < emojis.length; i++) {
            if (i % 6 == 0) {
                row = new LinearLayout(a);
                sheet.addView(row, new LinearLayout.LayoutParams(-1, -2));
            }
            String emoji = emojis[i];
            TextView t = new TextView(a);
            t.setText(emoji);
            t.setTextSize(24);
            t.setGravity(Gravity.CENTER);
            t.setOnClickListener(v -> { d.dismiss(); react(key, emoji); });
            row.addView(t, new LinearLayout.LayoutParams(0, a.dp(46), 1));
        }
        action(sheet, d, "↪  Répondre", answer);
        action(sheet, d, "Copier", () -> a.getSystemService(android.content.ClipboardManager.class)
                .setPrimaryClip(android.content.ClipData.newPlainText("Message", body(content))));
        if (own) action(sheet, d, "Modifier", () -> {
            reply = null;
            editing = key;
            editMeta = content.substring(0, content.length() - body(content).length());
            input.setText(body(content));
            input.setSelection(input.length());
            input.requestFocus();
            replyBar.setText("Modification du message   ✕");
            replyBar.setVisibility(View.VISIBLE);
        });
        if (own || info.optBoolean("manage") && conv.startsWith("g_"))
            action(sheet, d, "Supprimer", () -> a.confirm("Supprimer ce message ?", () -> delete(key, content, own)));
        if (extra != null) action(sheet, d, "Membre", extra);
        d.setContentView(sheet);
        d.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        d.getWindow().setLayout(-1, -2);
        d.getWindow().setGravity(Gravity.BOTTOM);
        d.show();
    }

    private void action(LinearLayout sheet, Dialog d, String label, Runnable run) {
        TextView t = a.text(sheet, label, 16, MainActivity.t(0xFFEDEDED));
        t.setPadding(a.dp(10), a.dp(12), a.dp(10), a.dp(12));
        a.decorate(t, label);
        t.setOnClickListener(v -> { d.dismiss(); run.run(); });
    }

    /** Menu en bas d'écran avec une icône par ligne. */
    static final class Menu {
        private final MainActivity a;
        private final Dialog d;
        private final LinearLayout sheet;
        Menu(MainActivity a) {
            this.a = a;
            d = new Dialog(a);
            d.requestWindowFeature(Window.FEATURE_NO_TITLE);
            sheet = a.column();
            sheet.setPadding(a.dp(14), a.dp(14), a.dp(14), a.dp(14));
            sheet.setBackground(a.round(MainActivity.t(0xFF1B1B1F)));
        }
        private String[] previews;
        /** Affiche la vraie icône devant chaque choix. */
        Menu preview(String... aliases) { previews = aliases; return this; }
        Menu setTitle(String title) {
            a.text(sheet, title, 13, MainActivity.t(0xFF9A9AA2));
            return this;
        }
        Menu setItems(String[] items, android.content.DialogInterface.OnClickListener pick) {
            for (int i = 0; i < items.length; i++) {
                final int index = i;
                TextView t = a.text(sheet, items[i], 16, MainActivity.t(0xFFEDEDED));
                t.setPadding(a.dp(10), a.dp(12), a.dp(10), a.dp(12));
                if (previews == null) a.decorate(t, items[i]);
                else try {
                    int id = a.getPackageManager().getActivityInfo(
                            new android.content.ComponentName(a, a.getPackageName() + "." + previews[i]),
                            android.content.pm.PackageManager.MATCH_DISABLED_COMPONENTS).icon;
                    android.graphics.drawable.Drawable icon = a.getDrawable(id);
                    if (icon instanceof android.graphics.drawable.AdaptiveIconDrawable) {
                        // Dessin des deux calques : la palette grise du téléphone n'est pas appliquée.
                        android.graphics.drawable.AdaptiveIconDrawable layers = (android.graphics.drawable.AdaptiveIconDrawable) icon;
                        int size = a.dp(52);
                        Bitmap image = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
                        android.graphics.Canvas canvas = new android.graphics.Canvas(image);
                        android.graphics.Path round = new android.graphics.Path();
                        round.addRoundRect(0, 0, size, size, size / 4f, size / 4f, android.graphics.Path.Direction.CW);
                        canvas.clipPath(round);
                        for (android.graphics.drawable.Drawable layer : new android.graphics.drawable.Drawable[] {layers.getBackground(), layers.getForeground()}) {
                            if (layer == null) continue;
                            layer.setBounds(-size / 4, -size / 4, size + size / 4, size + size / 4);
                            layer.draw(canvas);
                        }
                        icon = new android.graphics.drawable.BitmapDrawable(a.getResources(), image);
                    }
                    icon.setBounds(0, 0, a.dp(52), a.dp(52));
                    t.setCompoundDrawables(icon, null, null, null);
                    t.setCompoundDrawablePadding(a.dp(16));
                    t.setGravity(Gravity.CENTER_VERTICAL);
                } catch (Exception ignored) { }
                t.setOnClickListener(v -> { d.dismiss(); pick.onClick(d, index); });
            }
            return this;
        }
        /** Toucher à côté ferme le menu : pas besoin de bouton. */
        Menu setNegativeButton(String label, android.content.DialogInterface.OnClickListener l) { return this; }
        Menu setPositiveButton(String label, android.content.DialogInterface.OnClickListener l) { return this; }
        void show() {
            android.widget.ScrollView scroll = new android.widget.ScrollView(a);
            scroll.addView(sheet);
            d.setContentView(scroll);
            Window w = d.getWindow();
            w.setBackgroundDrawableResource(android.R.color.transparent);
            d.show();
            w.setGravity(Gravity.BOTTOM);
            w.setLayout(-1, -2);
        }
    }

    private void delete(String key, String content, boolean own) {
        String c = conv, path = meta(content).optString("p");
        a.run(() -> {
            a.rpc("sychat_edit", new JSONObject().put("p_conv", c).put("p_msg", key).put("p_content", "").put("p_deleted", true));
            if (own && !path.isEmpty()) try { transfer("DELETE", path, null, null); } catch (Exception ignored) { }
            return null;
        }, x -> refresh.run());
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
        t.setTextColor(MainActivity.t(0xFFEDEDED));
        t.setBackground(a.round(MainActivity.t(0xFF222226)));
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
                + (method.equals("GET") ? "authenticated/" : "") + "sychat-media/" + path).openConnection();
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

    private android.media.MediaRecorder recorder;
    private android.media.MediaPlayer player;
    private String playing, voiceConv;
    private File voiceFile;
    private long voiceStart;
    private TextView voiceButton;
    private Runnable voiceSent;

    private android.graphics.drawable.GradientDrawable micShape(boolean on) {
        android.graphics.drawable.GradientDrawable g = a.round(on ? 0xFFE0383E : MainActivity.t(0xFF141414));
        g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        return g;
    }

    private void startVoice(TextView button) {
        if (a.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            a.requestPermissions(new String[] {android.Manifest.permission.RECORD_AUDIO}, 77);
            return;
        }
        if (player != null) { player.release(); player = null; }
        try {
            voiceFile = File.createTempFile("vocal", ".m4a", a.getCacheDir());
            recorder = new android.media.MediaRecorder();
            recorder.setAudioSource(android.media.MediaRecorder.AudioSource.MIC);
            recorder.setOutputFormat(android.media.MediaRecorder.OutputFormat.MPEG_4);
            recorder.setAudioEncoder(android.media.MediaRecorder.AudioEncoder.AAC);
            recorder.setAudioEncodingBitRate(64000);
            recorder.setAudioSamplingRate(44100);
            recorder.setMaxDuration(120000);
            recorder.setOutputFile(voiceFile.getPath());
            recorder.setOnInfoListener((r, what, extra) -> {
                if (what == android.media.MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) stopVoice(true);
            });
            recorder.prepare();
            recorder.start();
        } catch (Exception e) {
            if (recorder != null) recorder.release();
            recorder = null;
            a.toast("Micro indisponible");
            return;
        }
        voiceConv = conv;
        voiceSent = sent;
        voiceStart = System.currentTimeMillis();
        voiceButton = button;
        button.setBackground(micShape(true));
        button.animate().scaleX(1.18f).scaleY(1.18f).setDuration(200).start();
        a.toast("Enregistrement… touche le micro pour envoyer");
    }

    void stopVoice(boolean send) {
        if (recorder == null) return;
        boolean ok = true;
        try { recorder.stop(); } catch (RuntimeException e) { ok = false; }
        recorder.release();
        recorder = null;
        voiceButton.setBackground(micShape(false));
        voiceButton.animate().scaleX(1).scaleY(1).setDuration(150).start();
        int seconds = (int) ((System.currentTimeMillis() - voiceStart) / 1000);
        File source = voiceFile;
        if (!send || !ok || seconds < 1) { source.delete(); return; }
        String c = voiceConv;
        Runnable done = voiceSent;
        a.toast("Envoi…");
        a.run(() -> {
            byte[] bytes;
            try (InputStream in = new java.io.FileInputStream(source)) { bytes = read(in); }
            String path = c + "/" + java.util.UUID.randomUUID() + ".m4a";
            transfer("POST", path, bytes, "audio/mp4");
            source.delete();
            String content = MARK + new JSONObject().put("m", "aud").put("p", path).put("s", seconds) + MARK;
            if (c.startsWith("g_")) a.rpc("send_group", new JSONObject().put("p_id", c.substring(2)).put("p_content", content));
            else {
                String[] ids = c.split("_");
                a.api("POST", "/rest/v1/messages", new JSONObject()
                        .put("recipient_id", ids[1].equals(a.me) ? ids[2] : ids[1]).put("content", content));
            }
            return path;
        }, x -> done.run());
    }

    private void play(String path) {
        if (player != null) {
            player.release();
            player = null;
            if (path.equals(playing)) return;
        }
        playing = path;
        a.run(() -> file("aud", path), f -> {
            try {
                if (player != null) player.release();
                player = new android.media.MediaPlayer();
                player.setDataSource(f.getPath());
                player.prepare();
                player.start();
            } catch (Exception e) { a.toast("Lecture impossible"); }
        });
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
                d.setContentView(withSave(d, image, f, false));
            } else {
                VideoView video = new VideoView(a);
                video.setVideoPath(f.getPath());
                video.setMediaController(new MediaController(a));
                d.setContentView(withSave(d, video, f, true));
                video.start();
            }
            d.show();
        });
    }

    private android.view.View withSave(Dialog d, android.view.View media, File source, boolean video) {
        android.widget.FrameLayout frame = new android.widget.FrameLayout(a);
        frame.addView(media, new android.widget.FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        TextView save = new TextView(a);
        save.setText("Enregistrer");
        save.setTextColor(0xFFFFFFFF);
        save.setBackground(a.round(0xCC222226));
        save.setPadding(a.dp(18), a.dp(12), a.dp(18), a.dp(12));
        save.setOnClickListener(x -> toGallery(source, video));
        android.widget.FrameLayout.LayoutParams place = new android.widget.FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        place.setMargins(a.dp(16), a.dp(40), a.dp(16), 0);
        frame.addView(save, place);
        return frame;
    }

    private void toGallery(File source, boolean video) {
        if (android.os.Build.VERSION.SDK_INT < 29) { a.toast("Enregistrement possible à partir d’Android 10"); return; }
        a.run(() -> {
            android.content.ContentValues values = new android.content.ContentValues();
            values.put("_display_name", "sychat_" + System.currentTimeMillis() + (video ? ".mp4" : ".jpg"));
            values.put("mime_type", video ? "video/mp4" : "image/jpeg");
            values.put("relative_path", (video ? "Movies" : "Pictures") + "/SyChat");
            Uri target = a.getContentResolver().insert(video ? android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                    : android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
            try (InputStream in = new java.io.FileInputStream(source); OutputStream out = a.getContentResolver().openOutputStream(target)) {
                byte[] buffer = new byte[65536];
                for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
            }
            return target;
        }, x -> a.toast("Enregistré dans la galerie"));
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

    void header(LinearLayout head, String name, Runnable back, java.util.function.Consumer<View> menu) {
        head.removeAllViews();
        JSONObject s = info.optJSONObject("style");
        if (s == null) s = new JSONObject();
        LinearLayout top = new LinearLayout(a);
        top.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(top, new LinearLayout.LayoutParams(-1, -2));
        TextView arrow = a.text(top, "‹", 32, MainActivity.t(0xFFEDEDED));
        arrow.setLayoutParams(new LinearLayout.LayoutParams(a.dp(32), -2));
        arrow.setOnClickListener(v -> back.run());
        if (!s.isNull("name") && !s.optString("name").isEmpty()) name = s.optString("name");
        TextView face = new TextView(a);
        face.setText(name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase());
        face.setTextSize(19);
        face.setTextColor(0xFF000000);
        face.setGravity(Gravity.CENTER);
        face.setBackground(a.round(MainActivity.ORANGE));
        Bitmap avatar = s.isNull("avatar") ? null : decode(s.optString("avatar"));
        if (avatar != null) {
            face.setText("");
            face.setBackground(new android.graphics.drawable.BitmapDrawable(a.getResources(), avatar));
            face.setClipToOutline(true);
            face.setOutlineProvider(oval(0));
        }
        top.addView(face, new LinearLayout.LayoutParams(a.dp(44), a.dp(44)));
        LinearLayout titles = a.column();
        titles.setPadding(a.dp(12), 0, 0, 0);
        top.addView(titles, new LinearLayout.LayoutParams(0, -2, 1));
        TextView title = a.text(titles, name, 19, MainActivity.t(0xFFEDEDED));
        title.setTypeface(null, Typeface.BOLD);
        title.setSingleLine(true);
        String description = s.isNull("description") ? "" : s.optString("description");
        String sub = (s.optInt("boosts") > 0 ? "" + s.optInt("boosts") + " Boosts  " : "") + description;
        if (!sub.isEmpty()) {
            TextView t = a.text(titles, sub, 12, MainActivity.t(0xFF9A9AA2));
            t.setSingleLine(true);
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        }
        TextView more = a.text(top, "⋮", 26, MainActivity.t(0xFFEDEDED));
        more.setGravity(Gravity.CENTER);
        more.setLayoutParams(new LinearLayout.LayoutParams(a.dp(40), a.dp(44)));
        more.setOnClickListener(menu::accept);
        Bitmap banner = s.isNull("banner") ? null : decode(s.optString("banner"));
        if (banner != null) {
            ImageView image = new ImageView(a);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            image.setImageBitmap(banner);
            image.setClipToOutline(true);
            image.setOutlineProvider(oval(a.dp(16)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, a.dp(80));
            lp.topMargin = a.dp(10);
            head.addView(image, lp);
        }
    }

    /** radius 0 : rond ; sinon coins arrondis. */
    private static ViewOutlineProvider oval(int radius) {
        return new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline o) {
                if (radius == 0) o.setOval(0, 0, v.getWidth(), v.getHeight());
                else o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius);
            }
        };
    }

    /** Tag coloré à côté du pseudo. */
    void tag(LinearLayout line, String user) {
        JSONObject g = info.optJSONObject("style");
        if (g != null && !g.isNull("tag")) chip(line, g.optString("tag"), g.optString("tag_color1"),
                g.isNull("tag_color2") ? "" : g.optString("tag_color2"));
        JSONObject tags = info.optJSONObject("tags"), t = tags == null ? null : tags.optJSONObject(user);
        if (t != null) chip(line, t.optString("tag"), t.optString("color1"), t.isNull("color2") ? "" : t.optString("color2"));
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
        String[] items = {"Nom", "Description", "Photo", "Bannière (10 Boosts)", "Tag du groupe"};
        new Menu(a).setTitle("Personnaliser le groupe").setItems(items, (d, w) -> {
            if (w == 0) ask("Nom", "30 caractères max", v -> { if (!v.isEmpty()) change("sychat_set_style", json("p_group", group, "p_name", v), done); });
            if (w == 1) ask("Description", "200 caractères max", v -> change("sychat_set_style", json("p_group", group, "p_description", v), done));
            if (w == 2 || w == 3) {
                styleGroup = group;
                styleColumn = w == 2 ? "p_avatar" : "p_banner";
                styleDone = done;
                a.picking = true;
                a.startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*"), 4);
            }
            if (w == 4) stylePicker("Tag du groupe", 6, (tag, c1, c2) -> change("sychat_set_group_tag",
                    json("p_group", group, "p_tag", tag, "p_color1", c1, "p_color2", c2), done));
        }).show();
    }

    void boostMenu(String group, Runnable done) {
        a.run(() -> new JSONObject(a.rpc("sychat_boost_status", new JSONObject())), st ->
                ask("Booster (" + (st.optBoolean("admin") ? "illimité" : st.optInt("balance") + " restants") + ")", "Nombre", v -> {
                    if (v.matches("[1-9][0-9]{0,3}")) change("sychat_boost_group", json("p_group", group, "p_n", Integer.parseInt(v)), done);
                    else a.toast("Nombre invalide");
                }));
    }

    private void chip(LinearLayout line, String label, String c1, String c2) {
        if (label.isEmpty() || c1.isEmpty()) return;
        TextView view = new TextView(a);
        view.setText("  [" + label + "]");
        view.setTextSize(12);
        int first = Color.parseColor(c1);
        view.setTextColor(first);
        view.setShadowLayer(8f, 0, 0, first);
        if (!c2.isEmpty()) view.getPaint().setShader(new LinearGradient(0, 0, a.dp(90), 0,
                first, Color.parseColor(c2), Shader.TileMode.MIRROR));
        line.addView(view);
    }

    void tagMenu(String group, String user, Runnable done) {
        stylePicker("Rôle", 16, (tag, c1, c2) -> change("sychat_set_tag", json("p_group", group, "p_user", user,
                "p_tag", tag, "p_color1", c1, "p_color2", c2), done));
    }

    interface Style { void save(String tag, String c1, Object c2); }

    private static final int[] PRESETS = {0xFF1ABC9C, 0xFF2ECC71, 0xFF3498DB, 0xFF9B59B6, 0xFFE91E63,
            0xFFF1C40F, 0xFFE67E22, 0xFFE74C3C, 0xFF95A5A6, 0xFFFFFFFF};

    void stylePicker(String title, int max, Style done) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(a.dp(8), 0, a.dp(8), 0);
        EditText name = new EditText(a);
        name.setHint("Nom (vide = retirer)");
        name.setFilters(new android.text.InputFilter[] {new android.text.InputFilter.LengthFilter(max)});
        box.addView(name);
        int[] pick = {PRESETS[2], PRESETS[3]};
        boolean[] gradient = {false};
        LinearLayout cards = new LinearLayout(a);
        TextView[] styles = new TextView[2];
        TextView[] colors = new TextView[2];
        Runnable paint = () -> {
            for (int n = 0; n < 2; n++) {
                styles[n].setBackground(frame(MainActivity.t(0xFF121214), gradient[0] == (n == 1) ? 0xFF5865F2 : 0));
                styles[n].getPaint().setShader(n == 1 ? new LinearGradient(0, 0, a.dp(90), 0, pick[0], pick[1], Shader.TileMode.MIRROR) : null);
                styles[n].setTextColor(pick[0]);
                styles[n].invalidate();
                colors[n].setText((n == 0 ? "Couleur   " : "Seconde couleur   ") + hex(pick[n]));
                colors[n].setBackground(frame(MainActivity.t(0xFF121214), pick[n]));
            }
            colors[1].setVisibility(gradient[0] ? android.view.View.VISIBLE : android.view.View.GONE);
        };
        for (int n = 0; n < 2; n++) {
            final int slot = n;
            styles[n] = tile(n == 0 ? "Pseudo\nSolide" : "Pseudo\nDégradé", 80);
            styles[n].setOnClickListener(x -> { gradient[0] = slot == 1; paint.run(); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, a.dp(80), 1);
            lp.setMargins(a.dp(4), a.dp(10), a.dp(4), a.dp(4));
            cards.addView(styles[n], lp);
        }
        box.addView(cards);
        for (int n = 0; n < 2; n++) {
            final int slot = n;
            colors[n] = tile("", 48);
            colors[n].setOnClickListener(x -> brush(pick[slot], color -> { pick[slot] = color; paint.run(); }));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, a.dp(48));
            lp.topMargin = a.dp(8);
            box.addView(colors[n], lp);
        }
        paint.run();
        new Popup(a).setTitle(title).setView(box).setNegativeButton("Annuler", null)
                .setPositiveButton("OK", (d, w) -> done.save(name.getText().toString().trim(), hex(pick[0]),
                        gradient[0] ? hex(pick[1]) : JSONObject.NULL)).show();
    }

    private TextView tile(String label, int height) {
        TextView t = new TextView(a);
        t.setText(label);
        t.setTextColor(MainActivity.t(0xFFEDEDED));
        t.setGravity(android.view.Gravity.CENTER);
        return t;
    }

    private android.graphics.drawable.GradientDrawable frame(int fill, int border) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(a.dp(12));
        if (border != 0) g.setStroke(a.dp(2), border);
        return g;
    }

    private static String hex(int c) { return String.format("#%06X", c & 0xFFFFFF); }

    /** Choix libre comme sur Discord : carré, barre des teintes et code. */
    void brush(int start, java.util.function.IntConsumer done) {
        float[] hsv = new float[3];
        Color.colorToHSV(start, hsv);
        EditText code = new EditText(a);
        code.setText(hex(start));
        code.setSingleLine();
        android.view.View square = new android.view.View(a) {
            private final android.graphics.Paint paint = new android.graphics.Paint(1);
            @Override protected void onDraw(android.graphics.Canvas c) {
                float w = getWidth(), h = getHeight();
                paint.setStyle(android.graphics.Paint.Style.FILL);
                paint.setShader(new LinearGradient(0, 0, w, 0, Color.WHITE, Color.HSVToColor(new float[] {hsv[0], 1, 1}), Shader.TileMode.CLAMP));
                c.drawRect(0, 0, w, h, paint);
                paint.setShader(new LinearGradient(0, 0, 0, h, 0, Color.BLACK, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, w, h, paint);
                paint.setShader(null);
                paint.setStyle(android.graphics.Paint.Style.STROKE);
                paint.setStrokeWidth(a.dp(3));
                paint.setColor(Color.WHITE);
                c.drawCircle(hsv[1] * w, (1 - hsv[2]) * h, a.dp(9), paint);
            }
        };
        android.view.View bar = new android.view.View(a) {
            private final android.graphics.Paint paint = new android.graphics.Paint(1);
            @Override protected void onDraw(android.graphics.Canvas c) {
                int[] rainbow = new int[7];
                for (int i = 0; i < 7; i++) rainbow[i] = Color.HSVToColor(new float[] {i * 60 % 360, 1, 1});
                paint.setShader(new LinearGradient(0, 0, getWidth(), 0, rainbow, null, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, getWidth(), getHeight(), paint);
                paint.setShader(null);
                paint.setColor(Color.WHITE);
                float x = hsv[0] / 360 * getWidth();
                c.drawRect(x - a.dp(3), 0, x + a.dp(3), getHeight(), paint);
            }
        };
        android.view.View.OnTouchListener touch = (view, e) -> {
            view.getParent().requestDisallowInterceptTouchEvent(true);
            float x = Math.max(0, Math.min(1, e.getX() / view.getWidth())), y = Math.max(0, Math.min(1, e.getY() / view.getHeight()));
            if (view == bar) hsv[0] = Math.min(359.9f, x * 360);
            else { hsv[1] = x; hsv[2] = 1 - y; }
            code.setText(hex(Color.HSVToColor(hsv)));
            square.invalidate();
            bar.invalidate();
            return true;
        };
        square.setOnTouchListener(touch);
        bar.setOnTouchListener(touch);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(code);
        box.addView(square, new LinearLayout.LayoutParams(-1, a.dp(220)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, a.dp(36));
        lp.topMargin = a.dp(12);
        box.addView(bar, lp);
        new Popup(a).setTitle("Choisir une couleur").setView(box).setNegativeButton("Annuler", null)
                .setPositiveButton("Sélectionner", (d, w) -> {
                    String typed = code.getText().toString().trim();
                    done.accept(typed.matches("#[0-9A-Fa-f]{6}") ? Color.parseColor(typed) : Color.HSVToColor(hsv));
                }).show();
    }

    // ---------- Boosts ----------

    private static final String PAYPAL = "https://paypal.me/Skyrez64";

    /** Onglet Boost : solde, abonnement et achat. */
    void boostPage(LinearLayout p, int screen) {
        TextView balance = a.text(p, "Chargement…", 30, MainActivity.t(0xFFEDEDED));
        TextView status = a.text(p, "", 14, MainActivity.t(0xFF9A9AA2));
        a.text(p, "\n1. Indique l’ID du compte à booster\n2. Paie avec PayPal et écris cet ID dans le message du paiement\n3. L’administrateur vérifie puis active (2 Boosts par mois)\n", 14, MainActivity.t(0xFFEDEDED));
        EditText code = new EditText(a);
        code.setHint("Ton ID SyChat");
        code.setHintTextColor(0xFF777777);
        code.setTextColor(MainActivity.t(0xFFEDEDED));
        code.setSingleLine(true);
        code.setBackground(a.round(MainActivity.t(0xFF141414)));
        code.setPadding(a.dp(18), a.dp(14), a.dp(18), a.dp(14));
        p.addView(code, new LinearLayout.LayoutParams(-1, -2));
        Button pay = a.button(p, "Acheter avec PayPal", MainActivity.ORANGE);
        String[] price = {""};
        a.run(() -> new JSONObject(a.rpc("sychat_boost_status", new JSONObject())), s -> {
            if (screen != a.screen) return;
            price[0] = s.optString("price");
            balance.setText("" + (s.optBoolean("admin") ? "Boosts illimités" : s.optInt("balance") + " Boosts restants"));
            status.setText((s.isNull("expires") ? "Aucun abonnement actif" : "Abonnement actif jusqu’au " + s.optString("expires"))
                    + " · " + price[0] + "/mois");
            pay.setText("Acheter avec PayPal (" + price[0] + ")");
        });
        a.run(() -> new JSONArray(a.api("GET", "/rest/v1/profiles?select=code&id=eq." + a.me, null)), rows -> {
            if (code.length() == 0 && rows.length() > 0) code.setText(rows.optJSONObject(0).optString("code"));
        });
        pay.setOnClickListener(v -> {
            String id = code.getText().toString().trim();
            if (id.isEmpty()) { a.toast("Indique ton ID"); return; }
            pay.setEnabled(false);
            a.run(() -> {
                try {
                    return a.rpc("sychat_request_boost", json("p_code", id));
                } finally {
                    a.runOnUiThread(() -> pay.setEnabled(true));
                }
            }, x -> {
                a.getSystemService(android.content.ClipboardManager.class)
                        .setPrimaryClip(android.content.ClipData.newPlainText("ID", id));
                a.toast("ID copié : colle-le dans le message PayPal");
                String amount = price[0].replaceAll("[^0-9,.]", "").replace(',', '.');
                String url = amount.matches("[0-9]+(\\.[0-9]{1,2})?") ? PAYPAL + "/" + amount + "EUR" : PAYPAL;
                try {
                    a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                } catch (android.content.ActivityNotFoundException e) {
                    a.toast("Ouvre " + url);
                }
            });
        });
    }

    /** Administration : demandes en attente. */
    void requests(LinearLayout p, int screen, Runnable reload) {
        a.text(p, "Vérifie que le paiement est bien arrivé sur PayPal avant d’activer.", 13, MainActivity.t(0xFF9A9AA2));
        a.run(() -> new JSONArray(a.rpc("sychat_requests_list", new JSONObject())), list -> {
            if (screen != a.screen) return;
            if (list.length() == 0) a.text(p, "Aucune demande.", 14, MainActivity.t(0xFF9A9AA2));
            for (int i = 0; i < list.length(); i++) {
                JSONObject r = list.optJSONObject(i);
                String label = r.optString("pseudo") + " · ID " + r.optString("code");
                Button b = a.button(p, label + " · " + r.optString("date"), MainActivity.t(0xFF141414));
                b.setOnClickListener(v -> new Popup(a).setTitle(label)
                        .setMessage("Demandé par " + r.optString("from_pseudo"))
                        .setPositiveButton("Activer 1 mois", (d, w) -> change("sychat_request_done",
                                json("p_id", r.optLong("id"), "p_ok", true), reload))
                        .setNeutralButton("Refuser", (d, w) -> change("sychat_request_done",
                                json("p_id", r.optLong("id"), "p_ok", false), reload))
                        .setNegativeButton("Fermer", null).show());
            }
        });
    }

    void editPrice() {
        ask("Prix mensuel", "2,99 €", v -> { if (!v.isEmpty()) change("sychat_set_price", json("p_price", v), () -> { }); });
    }

    void adminUser(String user) {
        String[] items = {"Voir l’abonnement", "Activer ou prolonger (mois)", "Arrêter l’abonnement", "Ajouter ou retirer des Boosts"};
        new Menu(a).setTitle("Boosts").setItems(items, (d, w) -> {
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
