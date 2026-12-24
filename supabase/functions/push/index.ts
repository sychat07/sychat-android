// Réveille les téléphones concernés par un nouveau message. Aucun contenu ne passe par Firebase.
import { createClient } from "npm:@supabase/supabase-js@2.49.1";
import { JWT } from "npm:google-auth-library@9.15.1";

const url = Deno.env.get("SUPABASE_URL")!;
const admin = createClient(url, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!);

Deno.serve(async (req) => {
  const authorization = req.headers.get("Authorization") ?? "";
  const { data: { user } } = await admin.auth.getUser(authorization.replace("Bearer ", ""));
  if (!user) return new Response("Non connecté", { status: 401 });

  const asUser = createClient(url, req.headers.get("apikey")!, {
    global: { headers: { Authorization: authorization } },
  });
  const { to, group } = await req.json();
  let devices = admin.from("sychat_devices").select("token").neq("user_id", user.id);

  if (to) {
    const { data } = await asUser.from("messages").select("id")
      .eq("sender_id", user.id).eq("recipient_id", to).limit(1);
    if (!data?.length) return new Response("Refusé", { status: 403 });
    devices = devices.eq("user_id", to);
  } else if (group) {
    const { data } = await asUser.rpc("list_groups");
    if (!data?.some((g: { id: unknown; joined: boolean }) => String(g.id) === String(group) && g.joined)) {
      return new Response("Refusé", { status: 403 });
    }
    devices = devices.contains("groups", [String(group)]);
  } else {
    return new Response("Demande incomplète", { status: 400 });
  }

  const { data: targets, error } = await devices;
  if (error) return new Response(error.message, { status: 500 });
  if (!targets?.length) return new Response("Aucun appareil");

  const account = JSON.parse(Deno.env.get("FCM_SERVICE_ACCOUNT")!);
  const { token: access } = await new JWT({
    email: account.client_email,
    key: account.private_key,
    scopes: ["https://www.googleapis.com/auth/firebase.messaging"],
  }).getAccessToken();

  await Promise.all(targets.map(async ({ token }) => {
    const res = await fetch(`https://fcm.googleapis.com/v1/projects/${account.project_id}/messages:send`, {
      method: "POST",
      headers: { Authorization: `Bearer ${access}`, "Content-Type": "application/json" },
      body: JSON.stringify({ message: { token, data: { type: "wake" }, android: { priority: "HIGH" } } }),
    });
    // Appareil désinstallé ou jeton périmé.
    if (res.status === 404) await admin.from("sychat_devices").delete().eq("token", token);
    else if (!res.ok) console.error(await res.text());
  }));
  return new Response("OK");
});
