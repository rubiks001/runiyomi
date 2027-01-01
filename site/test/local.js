// The worker on this computer, for trying the app: Google and the mail service are pretended, and every code is printed.
// npx wrangler d1 execute ACCOUNTS --local -c site/test/local.jsonc --file site/accounts.sql && npx wrangler dev -c site/test/local.jsonc
import worker from "../worker.js";

globalThis.fetch = async (url, init) => {
  if (String(url).startsWith("https://api.resend.com/")) { console.log("MAIL", JSON.parse(init.body).subject); return Response.json({}); }
  const code = new URLSearchParams(init.body).get("code"), claims = { iss: "https://accounts.google.com", aud: "test-app", sub: code, exp: Date.now() / 1000 + 60, email: `${code}@gmail.com`, email_verified: true };
  return Response.json({ id_token: `x.${btoa(JSON.stringify(claims))}.x` });
};

export default {
  ...worker,
  async fetch(request, env, context) {
    const url = new URL(request.url);
    if (url.pathname === "/pretend-google") {
      const back = `/auth/callback?state=${url.searchParams.get("state")}&code=`;
      return new Response(`<meta name="viewport" content="width=device-width"><h1>Pretend Google</h1><p><a href="${back}1001">Person 1</a><p><a href="${back}1002">Person 2</a><p><a href="${back}boss">The boss</a>`, { headers: { "Content-Type": "text/html" } });
    }
    // Saving again at once, for trying things out.
    if (url.pathname === "/hour-later") { await env.ACCOUNTS.prepare("UPDATE saves SET saved = saved - 3600000").run(); return new Response("ok\n"); }
    const res = await worker.fetch(request, env, context), to = res.headers.get("Location") ?? "";
    if (!to.startsWith("https://accounts.google.com/")) return res;
    const headers = new Headers(res.headers);
    headers.set("Location", `/pretend-google?state=${new URL(to).searchParams.get("state")}`);
    headers.set("Set-Cookie", headers.get("Set-Cookie").replace(" Secure;", ""));
    return new Response(null, { status: 302, headers });
  },
};
