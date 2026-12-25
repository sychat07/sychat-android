package fr.sychat.app;

import android.content.SharedPreferences;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.*;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.json.JSONArray;
import org.json.JSONObject;

/** Chiffrement de bout en bout des conversations privées (ECDH P-256 + AES-GCM). */
final class Crypto {
    private static final String TAG = "e2e1:";
    private static final java.util.Map<String, String> peers = new java.util.concurrent.ConcurrentHashMap<>();
    private static volatile String published;

    static String request(MainActivity a, String me, String method, String path, JSONObject body) throws Exception {
        boolean messages = path.startsWith("/rest/v1/messages");
        boolean edit = path.endsWith("/rpc/sychat_edit"), edits = path.endsWith("/rpc/sychat_edits_of");
        if (me == null || !(messages || edit || edits)) return a.api0(method, path, body);
        String conv = body == null ? "" : body.optString("p_conv");
        if (method.equals("POST") && messages) body = sealed(a, me, body, "content", body.optString("recipient_id"));
        if (edit && conv.startsWith("p_") && !body.optString("p_content").isEmpty())
            body = sealed(a, me, body, "p_content", other(me, conv));
        String result = a.api0(method, path, body);
        if (!(edits && conv.startsWith("p_")) && !(messages && method.equals("GET"))) return result;
        JSONArray rows = new JSONArray(result);
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.getJSONObject(i);
            String content = row.optString("content");
            if (!content.startsWith(TAG)) continue;
            String peer = edits ? other(me, conv) : row.optString("sender_id");
            if (peer.isEmpty() || peer.equals(me)) peer = row.optString("recipient_id");
            if (peer.isEmpty()) {
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}").matcher(path);
                while (m.find()) if (!m.group().equals(me)) peer = m.group();
            }
            row.put("content", read(a, me, peer, content));
        }
        return rows.toString();
    }

    private static String other(String me, String conv) {
        String[] ids = conv.substring(2).split("_");
        return ids.length < 2 ? "" : ids[0].equals(me) ? ids[1] : ids[0];
    }

    private static JSONObject sealed(MainActivity a, String me, JSONObject body, String field, String peer) throws Exception {
        publish(a, me);
        String key = peerKey(a, peer, true);
        if (key == null) {
            a.note("Non chiffré : ton contact doit mettre SyChat à jour");
            return body;
        }
        byte[] iv = new byte[12];
        new SecureRandom().nextBytes(iv);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, shared(a, me, peer, key), new GCMParameterSpec(128, iv));
        byte[] data = c.doFinal(body.getString(field).getBytes(StandardCharsets.UTF_8));
        byte[] all = Arrays.copyOf(iv, 12 + data.length);
        System.arraycopy(data, 0, all, 12, data.length);
        return new JSONObject(body.toString()).put(field, TAG + b64(all));
    }

    private static String read(MainActivity a, String me, String peer, String content) {
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                byte[] all = Base64.decode(content.substring(TAG.length()), Base64.NO_WRAP);
                Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
                c.init(Cipher.DECRYPT_MODE, shared(a, me, peer, peerKey(a, peer, attempt > 0)), new GCMParameterSpec(128, all, 0, 12));
                return new String(c.doFinal(all, 12, all.length - 12), StandardCharsets.UTF_8);
            } catch (Exception ignored) { }
        }
        return "Message chiffré illisible sur ce téléphone";
    }

    private static String peerKey(MainActivity a, String peer, boolean fresh) throws Exception {
        if (!fresh && peers.containsKey(peer)) return peers.get(peer);
        JSONArray r = new JSONArray(a.api0("GET", "/rest/v1/sychat_keys?select=pub&user_id=eq." + peer, null));
        if (r.length() == 0) return null;
        peers.put(peer, r.getJSONObject(0).getString("pub"));
        return peers.get(peer);
    }

    /** Crée la paire de clés du téléphone si besoin et publie la clé publique. */
    static synchronized void publish(MainActivity a, String me) throws Exception {
        SharedPreferences p = a.getSharedPreferences("e2e", 0);
        if (!p.contains("priv_" + me)) {
            KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
            g.initialize(new ECGenParameterSpec("secp256r1"));
            KeyPair pair = g.generateKeyPair();
            p.edit().putString("priv_" + me, b64(pair.getPrivate().getEncoded()))
                    .putString("pub_" + me, b64(pair.getPublic().getEncoded())).commit();
        }
        if (me.equals(published)) return;
        a.saveKey(new JSONObject().put("user_id", me).put("pub", p.getString("pub_" + me, "")));
        published = me;
    }

    private static SecretKeySpec shared(MainActivity a, String me, String peer, String peerPub) throws Exception {
        KeyFactory f = KeyFactory.getInstance("EC");
        String mine = a.getSharedPreferences("e2e", 0).getString("priv_" + me, "");
        KeyAgreement k = KeyAgreement.getInstance("ECDH");
        k.init(f.generatePrivate(new PKCS8EncodedKeySpec(Base64.decode(mine, Base64.NO_WRAP))));
        k.doPhase(f.generatePublic(new X509EncodedKeySpec(Base64.decode(peerPub, Base64.NO_WRAP))), true);
        MessageDigest h = MessageDigest.getInstance("SHA-256");
        h.update(k.generateSecret());
        h.update((me.compareTo(peer) < 0 ? me + peer : peer + me).getBytes(StandardCharsets.UTF_8));
        return new SecretKeySpec(h.digest(), "AES");
    }

    private static String b64(byte[] data) { return Base64.encodeToString(data, Base64.NO_WRAP); }
}
