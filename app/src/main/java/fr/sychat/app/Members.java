package fr.sychat.app;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;

/** Panneau des membres d'un groupe, rangés par rôle. */
final class Members {
    static void show(MainActivity a, String group) {
        a.run(() -> {
            JSONObject body = new JSONObject().put("p_group", group);
            int mine = Integer.parseInt(a.rpc("sychat_mine", body).trim());
            return new JSONObject(a.rpc("sychat_members", body)).put("manage", (mine & 2) != 0).put("kick", (mine & 4) != 0);
        }, data -> open(a, group, data));
    }

    private static void open(MainActivity a, String group, JSONObject data) {
        Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout list = a.column();
        list.setPadding(a.dp(16), a.dp(36), a.dp(16), a.dp(24));
        JSONArray roles = data.optJSONArray("roles"), members = data.optJSONArray("members");
        boolean manage = data.optBoolean("manage"), kick = data.optBoolean("kick");
        line(a, list, "Membres · " + members.length(), 20, MainActivity.t(0xFFEDEDED));
        if (manage) card(a, list, "Rôles  ·  " + roles.length() + "                ›", MainActivity.t(0xFFEDEDED))
                .setOnClickListener(v -> { d.dismiss(); roleList(a, group, roles); });
        if (manage) a.run(() -> new JSONArray(a.rpc("sychat_join_list", new JSONObject().put("p_group", group))), asks -> {
            for (int i = 0; i < asks.length(); i++) {
                JSONObject ask = asks.optJSONObject(i);
                TextView row = card(a, list, ask.optString("pseudo") + " veut rejoindre  ›", 0xFF2E9BEF);
                list.removeView(row);
                list.addView(row, 1);
                row.setOnClickListener(v -> new V20.Menu(a).setTitle(ask.optString("pseudo"))
                        .setItems(new String[] {"Accepter", "Refuser"}, (x, w) -> {
                            d.dismiss();
                            change(a, group, "sychat_join_answer", "p_user", ask.optString("id"), "p_ok", w == 0);
                        }).show());
            }
        });
        // -2 : propriétaire, puis chaque rôle, puis les membres sans rôle.
        for (int r = -1; r <= roles.length(); r++) {
            JSONObject role = r >= 0 && r < roles.length() ? roles.optJSONObject(r) : null;
            String title = r < 0 ? "Propriétaire" : role == null ? "Membres" : role.optString("name");
            TextView head = line(a, list, title, 13, MainActivity.t(0xFF9A9AA2));
            paint(a, head, role);
            if (role != null && manage) head.setOnClickListener(v -> { d.dismiss(); editor(a, group, role); });
            int count = 0;
            for (int i = 0; i < members.length(); i++) {
                JSONObject m = members.optJSONObject(i);
                boolean owner = m.optBoolean("owner");
                String tag = m.isNull("tag") ? "" : m.optString("tag");
                JSONObject mine = find(roles, tag);
                if (r < 0 ? !owner : owner || (role == null ? mine != null : mine != role)) continue;
                count++;
                LinearLayout row = new LinearLayout(a);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(0, a.dp(6), 0, a.dp(6));
                TextView face = a.avatar(m.optString("pseudo"));
                if (!m.isNull("avatar")) a.photo(face, m.optString("avatar"));
                row.addView(face, new LinearLayout.LayoutParams(a.dp(40), a.dp(40)));
                TextView name = new TextView(a);
                name.setText(m.optString("pseudo"));
                name.setTextSize(16);
                name.setTextColor(MainActivity.t(0xFFEDEDED));
                name.setPadding(a.dp(12), 0, 0, 0);
                paint(a, name, mine);
                row.addView(name);
                list.addView(row);
                row.setAlpha(0);
                row.setTranslationX(a.dp(50));
                row.animate().alpha(1).translationX(0).setStartDelay(i * 35L).setDuration(250).start();
                if ((manage || kick) && !owner) row.setOnClickListener(v -> assign(a, d, group, m, manage ? roles : new JSONArray(), manage, kick));
            }
            if (count == 0 && role == null) list.removeView(head);
        }
        ScrollView scroll = new ScrollView(a);
        scroll.setBackgroundColor(MainActivity.t(0xFF1B1B1F));
        scroll.addView(list);
        d.setContentView(scroll);
        Window w = d.getWindow();
        w.setBackgroundDrawableResource(android.R.color.transparent);
        d.show();
        w.setGravity(Gravity.END);
        int width = a.getResources().getDisplayMetrics().widthPixels * 82 / 100;
        w.setLayout(width, -1);
        scroll.setTranslationX(width);
        scroll.animate().translationX(0).setDuration(280)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(2f)).start();
    }

    /** Écran plein format, comme les réglages d'un serveur. */
    private static LinearLayout screen(MainActivity a, Dialog d, String title) {
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = a.column();
        box.setPadding(a.dp(16), a.dp(36), a.dp(16), a.dp(32));
        line(a, box, "‹   " + title, 21, MainActivity.t(0xFFEDEDED)).setOnClickListener(v -> d.dismiss());
        ScrollView scroll = new ScrollView(a);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(MainActivity.t(0xFF121214));
        scroll.addView(box);
        d.setContentView(scroll);
        return box;
    }

    private static void present(MainActivity a, Dialog d) {
        Window w = d.getWindow();
        w.setBackgroundDrawableResource(android.R.color.transparent);
        d.show();
        w.setLayout(-1, -1);
        View content = w.findViewById(android.R.id.content);
        content.setTranslationY(a.dp(500));
        content.animate().translationY(0).setDuration(300)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(2f)).start();
    }

    private static TextView card(MainActivity a, LinearLayout list, String text, int color) {
        TextView t = line(a, list, text, 16, color);
        t.setBackground(shape(a, MainActivity.t(0xFF222226), 0));
        t.setPadding(a.dp(16), a.dp(15), a.dp(16), a.dp(15));
        ((LinearLayout.LayoutParams) t.getLayoutParams()).topMargin = a.dp(8);
        ((LinearLayout.LayoutParams) t.getLayoutParams()).width = -1;
        return t;
    }

    private static android.graphics.drawable.GradientDrawable shape(MainActivity a, int fill, int border) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(a.dp(14));
        if (border != 0) g.setStroke(a.dp(2), border);
        return g;
    }

    private static void roleList(MainActivity a, String group, JSONArray roles) {
        Dialog d = new Dialog(a);
        LinearLayout box = screen(a, d, "Rôles");
        card(a, box, "+   Créer un rôle", 0xFF5865F2).setOnClickListener(v -> { d.dismiss(); editor(a, group, null); });
        line(a, box, "TOUCHE UN RÔLE POUR LE MODIFIER", 12, MainActivity.t(0xFF9A9AA2));
        for (int i = 0; i < roles.length(); i++) {
            JSONObject role = roles.optJSONObject(i);
            TextView row = card(a, box, "●   " + role.optString("name"), 0xFFFFFFFF);
            paint(a, row, role);
            row.setOnClickListener(v -> { d.dismiss(); editor(a, group, role); });
        }
        present(a, d);
    }

    private static void editor(MainActivity a, String group, JSONObject role) {
        Dialog d = new Dialog(a);
        LinearLayout box = screen(a, d, role == null ? "Nouveau rôle" : "Modifier le rôle");
        int[] pick = {role == null ? 0xFF3498DB : Color.parseColor(role.optString("color1")),
                role == null || role.isNull("color2") ? 0xFF9B59B6 : Color.parseColor(role.optString("color2"))};
        boolean[] gradient = {role != null && !role.isNull("color2")};
        line(a, box, "Nom du rôle", 13, MainActivity.t(0xFF9A9AA2));
        android.widget.EditText name = new android.widget.EditText(a);
        name.setText(role == null ? "" : role.optString("name"));
        name.setSingleLine();
        name.setTextColor(MainActivity.t(0xFFEDEDED));
        name.setFilters(new android.text.InputFilter[] {new android.text.InputFilter.LengthFilter(16)});
        name.setBackground(shape(a, MainActivity.t(0xFF222226), 0));
        name.setPadding(a.dp(16), a.dp(14), a.dp(16), a.dp(14));
        box.addView(name, new LinearLayout.LayoutParams(-1, -2));
        TextView preview = card(a, box, "Aperçu du pseudo", 0xFFFFFFFF);
        TextView style = card(a, box, "", MainActivity.t(0xFFEDEDED));
        TextView first = card(a, box, "", MainActivity.t(0xFFEDEDED));
        TextView second = card(a, box, "", MainActivity.t(0xFFEDEDED));
        int[] palette = {0xFF1ABC9C, 0xFF2ECC71, 0xFF3498DB, 0xFF9B59B6, 0xFFE91E63, 0xFFF1C40F, 0xFFE67E22, 0xFFE74C3C, 0xFF95A5A6, 0xFF607D8B};
        android.widget.GridLayout grid = new android.widget.GridLayout(a);
        grid.setColumnCount(5);
        box.addView(grid, box.indexOfChild(first) + 1);
        int[] perms = {role == null ? 0 : role.optInt("perms")};
        line(a, box, "PERMISSIONS", 12, MainActivity.t(0xFF9A9AA2));
        String[] titles = {"Administrateur\nToutes les permissions", "Gérer les rôles\nCréer, modifier et attribuer", "Expulser des membres\nRetirer quelqu’un du groupe"};
        for (int i = 0; i < 3; i++) {
            int bit = 1 << i;
            android.widget.Switch toggle = new android.widget.Switch(a);
            toggle.setText(titles[i]);
            toggle.setTextColor(MainActivity.t(0xFFEDEDED));
            toggle.setChecked((perms[0] & bit) != 0);
            toggle.setBackground(shape(a, MainActivity.t(0xFF222226), 0));
            toggle.setPadding(a.dp(16), a.dp(12), a.dp(12), a.dp(12));
            toggle.setOnCheckedChangeListener((v, on) -> perms[0] = on ? perms[0] | bit : perms[0] & ~bit);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = a.dp(8);
            box.addView(toggle, lp);
        }
        Runnable refresh = () -> {
            preview.setTextColor(pick[0]);
            preview.getPaint().setShader(gradient[0] ? new LinearGradient(0, 0, a.dp(110), 0, pick[0], pick[1], Shader.TileMode.MIRROR) : null);
            preview.invalidate();
            style.setText("Style de rôle : " + (gradient[0] ? "Dégradé" : "Solide") + "     ›");
            first.setText("●   Couleur du rôle     ›");
            first.setTextColor(pick[0]);
            second.setText("●   Seconde couleur     ›");
            second.setTextColor(pick[1]);
            second.setVisibility(gradient[0] ? View.VISIBLE : View.GONE);
        };
        refresh.run();
        for (int color : palette) {
            View dot = new View(a);
            android.graphics.drawable.GradientDrawable ball = shape(a, color, 0);
            ball.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            dot.setBackground(ball);
            dot.setOnClickListener(v -> { pick[0] = color; refresh.run(); });
            android.widget.GridLayout.LayoutParams at = new android.widget.GridLayout.LayoutParams();
            at.width = at.height = a.dp(42);
            at.setMargins(a.dp(10), a.dp(10), a.dp(10), 0);
            grid.addView(dot, at);
        }
        style.setOnClickListener(v -> new V20.Menu(a).setTitle("Style de rôle")
                .setItems(new String[] {"Solide", "Dégradé (3 Syras)"}, (x, w) -> { gradient[0] = w == 1; refresh.run(); }).show());
        first.setOnClickListener(v -> a.v20.brush(pick[0], c -> { pick[0] = c; refresh.run(); }));
        second.setOnClickListener(v -> a.v20.brush(pick[1], c -> { pick[1] = c; refresh.run(); }));
        TextView save = card(a, box, "Enregistrer", 0xFFFFFFFF);
        save.setGravity(Gravity.CENTER);
        save.setBackground(shape(a, 0xFF5865F2, 0));
        save.setOnClickListener(v -> {
            String text = name.getText().toString().trim();
            if (text.isEmpty()) { a.note("Donne un nom au rôle"); return; }
            String c1 = String.format("#%06X", pick[0] & 0xFFFFFF);
            Object c2 = gradient[0] ? String.format("#%06X", pick[1] & 0xFFFFFF) : JSONObject.NULL;
            d.dismiss();
            change(a, group, "sychat_role_put", "p_old", role == null ? JSONObject.NULL : role.optString("name"),
                    "p_name", text, "p_color1", c1, "p_color2", c2, "p_perms", perms[0]);
        });
        if (role != null) {
            TextView delete = card(a, box, "Supprimer le rôle", 0xFFFF5A5F);
            delete.setGravity(Gravity.CENTER);
            delete.setOnClickListener(v -> a.confirm("Supprimer le rôle " + role.optString("name") + " ?", () -> {
                d.dismiss();
                change(a, group, "sychat_role_drop", "p_name", role.optString("name"));
            }));
        }
        present(a, d);
    }

    private static void assign(MainActivity a, Dialog d, String group, JSONObject member, JSONArray roles, boolean manage, boolean kick) {
        java.util.List<String> names = new java.util.ArrayList<>();
        for (int i = 0; i < roles.length(); i++) names.add(roles.optJSONObject(i).optString("name"));
        if (manage) names.add("Retirer le rôle");
        if (kick) names.add("Expulser");
        new V20.Menu(a).setTitle(member.optString("pseudo")).setItems(names.toArray(new String[0]), (x, w) -> {
            d.dismiss();
            String user = member.optString("id");
            if (kick && w == names.size() - 1)
                a.confirm("Expulser " + member.optString("pseudo") + " ?", () -> change(a, group, "sychat_role_kick", "p_user", user));
            else change(a, group, "sychat_role_assign", "p_user", user, "p_name", w < roles.length() ? names.get(w) : "");
        }).show();
    }

    private static void change(MainActivity a, String group, String function, Object... pairs) {
        a.run(() -> {
            JSONObject body = new JSONObject().put("p_group", group);
            for (int i = 0; i < pairs.length; i += 2) body.put((String) pairs[i], pairs[i + 1]);
            return a.rpc(function, body);
        }, x -> show(a, group));
    }

    private static JSONObject find(JSONArray roles, String name) {
        for (int i = 0; i < roles.length(); i++)
            if (roles.optJSONObject(i).optString("name").equals(name)) return roles.optJSONObject(i);
        return null;
    }

    private static TextView line(MainActivity a, LinearLayout list, String text, int size, int color) {
        TextView t = new TextView(a);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setPadding(0, a.dp(10), 0, a.dp(6));
        list.addView(t);
        return t;
    }

    private static void paint(MainActivity a, TextView view, JSONObject role) {
        if (role == null) return;
        int first = Color.parseColor(role.optString("color1"));
        view.setTextColor(first);
        if (!role.isNull("color2")) view.getPaint().setShader(new LinearGradient(0, 0, a.dp(110), 0,
                first, Color.parseColor(role.optString("color2")), Shader.TileMode.MIRROR));
    }
}
