const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "Content-Type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
  "Content-Type": "application/json; charset=utf-8",
};

let cachedToken = "";
let tokenExpiresAt = 0;

async function twitchToken(env) {
  const now = Date.now();
  if (cachedToken && now < tokenExpiresAt) return cachedToken;

  const body = new URLSearchParams({
    client_id: env.TWITCH_CLIENT_ID,
    client_secret: env.TWITCH_CLIENT_SECRET,
    grant_type: "client_credentials",
  });
  const response = await fetch("https://id.twitch.tv/oauth2/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body,
  });
  if (!response.ok) throw new Error("Twitch no devolvió un token válido");
  const data = await response.json();
  cachedToken = data.access_token;
  tokenExpiresAt = now + Math.max(60, data.expires_in - 60) * 1000;
  return cachedToken;
}

function json(data, status = 200) {
  return new Response(JSON.stringify(data), { status, headers: corsHeaders });
}

export default {
  async fetch(request, env) {
    if (request.method === "OPTIONS") return new Response(null, { headers: corsHeaders });
    if (request.method !== "POST") return json({ error: "Usa POST." }, 405);
    if (!env.TWITCH_CLIENT_ID || !env.TWITCH_CLIENT_SECRET) {
      return json({ error: "El Worker no tiene sus secretos configurados." }, 500);
    }

    const query = await request.text();
    if (!query || query.length > 12000) return json({ error: "Consulta no válida." }, 400);

    const endpoint = new URL(request.url).pathname.endsWith("/logos") ? "logos" : "games";
    const token = await twitchToken(env);
    const response = await fetch(`https://api.igdb.com/v4/${endpoint}`, {
      method: "POST",
      headers: {
        "Client-ID": env.TWITCH_CLIENT_ID,
        Authorization: `Bearer ${token}`,
        "Content-Type": "text/plain",
      },
      body: query,
    });
    const text = await response.text();
    return new Response(text, { status: response.status, headers: corsHeaders });
  },
};
