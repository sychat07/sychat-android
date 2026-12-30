package fr.sychat.app;

import android.app.Dialog;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONObject;

/** Recherche plein écran et petit menu en haut à droite. */
final class Search {
    static void open(MainActivity a) {
        a.run(() -> new JSONArray(a.api("GET", "/rest/v1/profiles?select=id,pseudo,avatar&order=pseudo.asc&id=in.("
                + ids(a) + ")", null)), found -> show(a, found));
    }

    private static String ids(MainActivity a) throws Exception {
        JSONArray c = new JSONArray(a.api("GET", "/rest/v1/contacts?select=contact_id&owner_id=eq." + a.me, null));
        StringBuilder list = new StringBuilder("00000000-0000-0000-0000-000000000000");
        for (int i = 0; i < c.length(); i++) list.append(',').append(c.getJSONObject(i).getString("contact_id"));
        return list.toString();
    }

    private static void show(MainActivity a, JSONArray people) {
        Dialog d = new Dialog(a, android.R.style.Theme_DeviceDefault_NoActionBar);
        LinearLayout page = a.column();
        page.setPadding(a.dp(12), a.dp(36), a.dp(12), 0);
        page.setBackgroundColor(MainActivity.LIGHT ? 0xFFF1F2F5 : 0xFF17202A);
        LinearLayout bar = new LinearLayout(a);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        android.graphics.drawable.GradientDrawable pill = a.round(MainActivity.LIGHT ? 0xFFFFFFFF : 0xFF26313F);
        pill.setCornerRadius(a.dp(24));
        bar.setBackground(pill);
        EditText field = new EditText(a);
        field.setHint("Utilisateur ou groupe");
        field.setSingleLine();
        field.setBackground(null);
        field.setTextColor(MainActivity.t(0xFFEDEDED));
        field.setHintTextColor(0xFF8A95A3);
        field.setPadding(a.dp(18), 0, 0, 0);
        bar.addView(field, new LinearLayout.LayoutParams(0, a.dp(48), 1));
        TextView close = text(a, bar, "✕", 18, 0xFF8A95A3);
        close.setPadding(a.dp(16), a.dp(10), a.dp(18), a.dp(10));
        close.setOnClickListener(v -> d.dismiss());
        page.addView(bar);
        LinearLayout results = a.column();
        ScrollView scroll = new ScrollView(a);
        scroll.addView(results);
        page.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        Runnable filter = () -> {
            results.removeAllViews();
            String wanted = field.getText().toString().trim().toLowerCase();
            for (int i = 0; i < people.length(); i++) {
                JSONObject p = people.optJSONObject(i);
                String name = p.optString("pseudo");
                if (!name.toLowerCase().contains(wanted)) continue;
                LinearLayout row = new LinearLayout(a);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(a.dp(6), a.dp(10), 0, a.dp(6));
                TextView face = a.avatar(name);
                String picture = p.isNull("avatar") ? null : p.optString("avatar");
                if (picture != null) a.photo(face, picture);
                row.addView(face, new LinearLayout.LayoutParams(a.dp(46), a.dp(46)));
                text(a, row, name, 17, MainActivity.t(0xFFEDEDED)).setPadding(a.dp(14), 0, 0, 0);
                row.setOnClickListener(v -> { d.dismiss(); a.friendPhoto = picture; a.showChat(p.optString("id"), name); });
                results.addView(row);
            }
            if (results.getChildCount() == 0) {
                results.addView(new EmptyArt(a), new LinearLayout.LayoutParams(-1, a.dp(180)));
                text(a, results, "Aucun résultat", 20, MainActivity.t(0xFFEDEDED)).setGravity(Gravity.CENTER);
                TextView add = text(a, results, "Ajouter un contact avec son ID", 15, 0xFF2E9BEF);
                add.setGravity(Gravity.CENTER);
                add.setPadding(0, a.dp(16), 0, a.dp(16));
                add.setOnClickListener(v -> { d.dismiss(); a.addFriend(); });
            }
        };
        Runnable online = () -> {
            String query = field.getText().toString().trim();
            if (query.length() < 2) return;
            a.run(() -> new JSONObject(a.rpc("sychat_search", new JSONObject().put("p_q", query))), found -> {
                if (!d.isShowing() || !query.equals(field.getText().toString().trim())) return;
                filter.run();
                JSONArray users = found.optJSONArray("users"), groups = found.optJSONArray("groups");
                if (users.length() + groups.length() == 0) return;
                if (results.getChildAt(0) instanceof EmptyArt) results.removeAllViews();
                if (users.length() > 0) title(a, results, "Utilisateurs");
                for (int i = 0; i < users.length(); i++) {
                    JSONObject u = users.optJSONObject(i);
                    String name = u.optString("pseudo"), id = u.optString("id");
                    boolean known = false;
                    for (int k = 0; k < people.length(); k++) known |= people.optJSONObject(k).optString("id").equals(id);
                    if (known) continue;
                    String picture = u.isNull("avatar") ? null : u.optString("avatar");
                    result(a, results, name, "Toucher pour ajouter", picture, v -> a.run(
                            () -> a.api("POST", "/rest/v1/contacts", new JSONObject().put("contact_id", id)),
                            x -> { d.dismiss(); a.friendPhoto = picture; a.showChat(id, name); }));
                }
                if (groups.length() > 0) title(a, results, "Groupes");
                for (int i = 0; i < groups.length(); i++) {
                    JSONObject g = groups.optJSONObject(i);
                    boolean open = g.optBoolean("is_public"), joined = g.optBoolean("joined");
                    String state = (open ? "Public" : "Privé") + " · " + (joined ? "Ouvrir"
                            : g.optBoolean("pending") ? "Demande envoyée" : open ? "Rejoindre" : "Demander à rejoindre");
                    result(a, results, g.optString("name"), state, null, v -> {
                        if (joined) { d.dismiss(); openGroup(a, g.optString("id")); return; }
                        a.run(() -> a.rpc("sychat_join", new JSONObject().put("p_group", g.optString("id"))), answer -> {
                            if (answer.contains("joined")) { d.dismiss(); openGroup(a, g.optString("id")); }
                            else { a.note("Demande envoyée au propriétaire"); d.dismiss(); }
                        });
                    });
                }
            });
        };
        field.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int x, int y, int z) { }
            public void onTextChanged(CharSequence s, int x, int y, int z) {
                filter.run();
                field.removeCallbacks(online);
                field.postDelayed(online, 350);
            }
            public void afterTextChanged(android.text.Editable e) { }
        });
        filter.run();
        d.setContentView(page);
        d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        d.show();
        field.requestFocus();
        page.setAlpha(0);
        page.animate().alpha(1).setDuration(200).start();
    }

    private static void title(MainActivity a, LinearLayout list, String value) {
        TextView t = text(a, list, value, 14, 0xFF2E9BEF);
        t.setPadding(a.dp(6), a.dp(16), 0, a.dp(4));
    }

    private static void result(MainActivity a, LinearLayout list, String name, String detail, String picture, View.OnClickListener tap) {
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(a.dp(6), a.dp(8), 0, a.dp(8));
        TextView face = a.avatar(name);
        if (picture != null) a.photo(face, picture);
        row.addView(face, new LinearLayout.LayoutParams(a.dp(46), a.dp(46)));
        android.text.SpannableString two = new android.text.SpannableString(name + "\n" + detail);
        two.setSpan(new android.text.style.RelativeSizeSpan(.82f), name.length(), two.length(), 0);
        two.setSpan(new android.text.style.ForegroundColorSpan(0xFF8A95A3), name.length(), two.length(), 0);
        TextView label = text(a, row, "", 17, MainActivity.t(0xFFEDEDED));
        label.setText(two);
        label.setPadding(a.dp(14), 0, 0, 0);
        row.setOnClickListener(tap);
        list.addView(row);
    }

    private static void openGroup(MainActivity a, String id) {
        a.run(() -> new JSONArray(a.rpc("list_groups", new JSONObject())), all -> {
            for (int i = 0; i < all.length(); i++)
                if (all.optJSONObject(i).optString("id").equals(id)) { a.showGroup(all.optJSONObject(i)); return; }
            a.showGroups();
        });
    }

    static void menu(MainActivity a, String[] labels, Runnable[] actions) {
        Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout card = a.column();
        card.setPadding(a.dp(6), a.dp(6), a.dp(6), a.dp(6));
        card.setBackground(a.round(MainActivity.LIGHT ? 0xFFFFFFFF : 0xFF283646));
        for (int i = 0; i < labels.length; i++) {
            int index = i;
            TextView item = text(a, card, labels[i], 16, MainActivity.t(0xFFEDEDED));
            item.setPadding(a.dp(14), a.dp(13), a.dp(14), a.dp(13));
            a.decorate(item, labels[i]);
            item.setOnClickListener(v -> { d.dismiss(); actions[index].run(); });
        }
        d.setContentView(card);
        Window w = d.getWindow();
        w.setBackgroundDrawableResource(android.R.color.transparent);
        d.show();
        w.setGravity(Gravity.TOP | Gravity.END);
        w.setLayout(a.dp(260), -2);
        card.setPivotX(a.dp(260));
        card.setPivotY(0);
        card.setScaleX(.5f);
        card.setScaleY(.5f);
        card.animate().scaleX(1).scaleY(1).setDuration(180).start();
    }

    private static TextView text(MainActivity a, LinearLayout parent, String value, int size, int color) {
        TextView t = new TextView(a);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        parent.addView(t);
        return t;
    }
}
