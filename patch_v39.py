from pathlib import Path
import re

p = Path("app/src/main/java/fr/sychat/app/MainActivity.java")
s = p.read_text(encoding="utf-8")

popup = r"""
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
"""

start = s.index("    /** Petit wrapper de dialogue utilisé dans les écrans Sychat. */")
end = s.index("\n    private void showUser(", start)
s = s[:start] + popup + s[end:]

members = r"""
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
"""

start = s.index("    /** Panneau des membres du groupe, accessible par un balayage vers la gauche. */")
end = s.index("\n    private void memberMenu(", start)
s = s[:start] + members + s[end:]

p.write_text(s, encoding="utf-8")
print("MainActivity.java corrigé : popups harmonisés et panneau des membres refait.")
