package fr.sychat.app;

import android.app.Activity;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Scanner;

public class MainActivity extends Activity {
    private static final String BASE = "https://ffcmhpeyuvlkoiubkeje.supabase.co";
    private static final String KEY = "sb_publishable_GBAlDGIQDgxbElI58664lg_UlI1EerC";
    private EditText pseudo, email, password;
    private TextView status;
    private Button signup, login;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER);
        page.setPadding(64, 64, 64, 64);
        page.setBackgroundColor(0xFF000000);
        TextView title = text(page, 44, 0xFFFF5A36);
        title.setText("Sychat.");
        pseudo = field(page, "Pseudo (inscription)", InputType.TYPE_CLASS_TEXT);
        email = field(page, "Adresse e-mail", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        password = field(page, "Mot de passe", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        signup = button(page, "Créer mon compte");
        login = button(page, "Me connecter");
        status = text(page, 18, 0xFFF2EEEA);
        status.setTextIsSelectable(true);
        signup.setOnClickListener(v -> send(true));
        login.setOnClickListener(v -> send(false));
        setContentView(page);
    }

    private void send(boolean create) {
        String name = pseudo.getText().toString().trim();
        String mail = email.getText().toString().trim();
        String pass = password.getText().toString();
        if (create && (name.length() < 3 || name.length() > 20)) {
            status.setText("Le pseudo doit faire 3 à 20 caractères.");
            return;
        }
        signup.setEnabled(false);
        login.setEnabled(false);
        status.setText("Patiente...");
        new Thread(() -> {
            String result;
            try {
                JSONObject body = new JSONObject().put("email", mail).put("password", pass);
                if (create) {
                    body.put("data", new JSONObject().put("pseudo", name));
                    call("/auth/v1/signup", body, null);
                    result = "Regarde tes e-mails pour confirmer ton compte, puis connecte-toi.";
                } else {
                    JSONObject session = new JSONObject(call("/auth/v1/token?grant_type=password", body, null));
                    String id = session.getJSONObject("user").getString("id");
                    JSONObject me = new JSONArray(call("/rest/v1/profiles?select=pseudo,code&id=eq." + id,
                            null, session.getString("access_token"))).getJSONObject(0);
                    result = "Bienvenue " + me.getString("pseudo") + " !\nTon ID Sychat : " + me.getString("code");
                }
            } catch (Exception e) {
                result = "Erreur : " + e.getMessage();
            }
            String message = result;
            runOnUiThread(() -> {
                status.setText(message);
                signup.setEnabled(true);
                login.setEnabled(true);
            });
        }).start();
    }

    private String call(String path, JSONObject body, String token) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(BASE + path).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(15000);
        c.setRequestProperty("apikey", KEY);
        if (token != null) c.setRequestProperty("Authorization", "Bearer " + token);
        if (body != null) {
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            c.getOutputStream().write(body.toString().getBytes(StandardCharsets.UTF_8));
        }
        boolean ok = c.getResponseCode() < 300;
        InputStream in = ok ? c.getInputStream() : c.getErrorStream();
        String answer = "";
        if (in != null) {
            try (Scanner s = new Scanner(in, "UTF-8")) {
                answer = s.useDelimiter("\\A").hasNext() ? s.next() : "";
            }
        }
        if (!ok) throw new Exception(answer);
        return answer;
    }

    private TextView text(LinearLayout page, int size, int color) {
        TextView t = new TextView(this);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        page.addView(t, new LinearLayout.LayoutParams(-1, -2));
        return t;
    }

    private EditText field(LinearLayout page, String hint, int type) {
        EditText input = new EditText(this);
        input.setHint(hint);
        input.setInputType(type);
        page.addView(input, new LinearLayout.LayoutParams(-1, -2));
        return input;
    }

    private Button button(LinearLayout page, String label) {
        Button b = new Button(this);
        b.setText(label);
        page.addView(b, new LinearLayout.LayoutParams(-1, -2));
        return b;
    }
}
