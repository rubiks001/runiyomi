// The translation add-on. Its files are larger than a website file may be (25 MB), so they are in the storage next to the authors' pages,
// under "addon/". The website's addon/transight.json says which one is the newest. A name has the version in it, and is never used twice.
const NAME = /^\/(addon\/[a-z0-9][\w.-]*\.apk)$/;

/** The name in the storage that this address asks for, if any. */
export const addonKey = (path) => NAME.exec(path)?.[1];

export async function addon(request, env, key) {
  const { method, headers: asked } = request;
  if (method !== "GET" && method !== "HEAD") return new Response(null, { status: 405, headers: { Allow: "GET, HEAD" } });
  const file = await env.PAGES.head(key);
  if (!file) return new Response(null, { status: 404 });
  const headers = {
    "Content-Type": "application/vnd.android.package-archive", "Content-Length": String(file.size), "Accept-Ranges": "bytes",
    ETag: file.httpEtag, "Cache-Control": "public, max-age=604800", "X-Content-Type-Options": "nosniff",
  };
  if (method === "HEAD") return new Response(null, { headers });

  // A download that broke off asks for the rest.
  const part = /^bytes=(\d+)-(\d*)$/.exec(asked.get("Range") ?? "");
  if (!part) return new Response((await env.PAGES.get(key)).body, { headers });
  const from = Number(part[1]), to = Math.min(part[2] ? Number(part[2]) : Infinity, file.size - 1);
  if (from > to) return new Response(null, { status: 416, headers: { "Content-Range": `bytes */${file.size}` } });
  const { body } = await env.PAGES.get(key, { range: { offset: from, length: to - from + 1 } });
  return new Response(body, { status: 206, headers: { ...headers, "Content-Length": String(to - from + 1), "Content-Range": `bytes ${from}-${to}/${file.size}` } });
}
