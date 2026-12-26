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
        a.run(() -> new JSONObject(a.rpc("sychat_members", new JSONObject().put("p_group", group))), data -> open(a, group, data));
    }

    private static void open(MainActivity a, String group, JSONObject data) {
        Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout list = a.column();
        list.setPadding(a.dp(16), a.dp(36), a.dp(16), a.dp(24));
        JSONArray roles = data.optJSONArray("roles"), members = data.optJSONArray("members");
        boolean manage = data.optBoolean("manage");
        line(a, list, "Membres · " + members.length(), 20, MainActivity.t(0xFFEDEDED));
        if (manage) line(a, list, "+ Nouveau rôle", 15, MainActivity.ORANGE).setOnClickListener(v -> {
            d.dismiss();
            a.v20.stylePicker("Nouveau rôle", 16, (name, c1, c2) -> change(a, group, "sychat_role_save", "p_name", name, "p_color1", c1, "p_color2", c2));
        });
        // -2 : propriétaire, puis chaque rôle, puis les membres sans rôle.
        for (int r = -1; r <= roles.length(); r++) {
            JSONObject role = r >= 0 && r < roles.length() ? roles.optJSONObject(r) : null;
            String title = r < 0 ? "Propriétaire" : role == null ? "Membres" : role.optString("name");
            TextView head = line(a, list, title, 13, MainActivity.t(0xFF9A9AA2));
            paint(a, head, role);
            if (role != null && manage) head.setOnLongClickListener(v -> {
                d.dismiss();
                a.confirm("Supprimer le rôle " + title + " ?", () -> change(a, group, "sychat_role_delete", "p_name", title));
                return true;
            });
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
                if (manage) row.setOnClickListener(v -> assign(a, d, group, m, roles));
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

    private static void assign(MainActivity a, Dialog d, String group, JSONObject member, JSONArray roles) {
        String[] names = new String[roles.length() + 1];
        for (int i = 0; i < roles.length(); i++) names[i] = roles.optJSONObject(i).optString("name");
        names[roles.length()] = "Retirer le rôle";
        new V20.Menu(a).setTitle(member.optString("pseudo")).setItems(names, (x, w) -> {
            d.dismiss();
            JSONObject role = roles.optJSONObject(w);
            change(a, group, "sychat_set_tag", "p_user", member.optString("id"),
                    "p_tag", role == null ? "" : role.optString("name"),
                    "p_color1", role == null ? "#FFFFFF" : role.optString("color1"),
                    "p_color2", role == null || role.isNull("color2") ? JSONObject.NULL : role.optString("color2"));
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
