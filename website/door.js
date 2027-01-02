// Signing in, for readers (account.js) and for authors (authors.js). Both have the same steps, and someone stays signed in until the
// tab closes. names: what this tab keeps the token under. api: where to sign in. me: where the account itself is. to: the page that
// Google leads back to. open: shows what is inside, and gets what the server says about the account.
import { nameAccount } from "./bar.js";
import { cube, date, words } from "./plain.js";

const [message, ways, choose, have, fresh, google, email, ask, enter, sent, go, other, none, noneText, make, stop, inside, out, all, remove, sure, yes, no] =
  ["message", "ways", "choose", "have", "new", "google", "email", "ask", "enter", "sent", "go", "other", "none", "none-text", "make", "back", "inside", "out", "all", "delete", "sure", "yes", "no"].map((id) => document.getElementById(id));
export const lang = document.documentElement.lang.slice(0, 2);
export const holder = document.getElementById("account");
export const say = (text, values) => text.replace(/\{(\w+)\}/g, (_, key) => values[key]);

// What only this tab knows. Where that is blocked it lasts until the page closes.
const own = {};
export function keep(name, value) {
  try { value ? sessionStorage.setItem(name, value) : sessionStorage.removeItem(name); } catch { /* It's in own. */ }
  own[name] = value;
  if (name === "account") nameAccount();
}
export function kept(name) {
  try { return own[name] ?? sessionStorage.getItem(name); } catch { return own[name]; }
}

/** wait: after how many seconds it makes sense to try again, or how long something is still there. */
export class Refused extends Error {
  constructor(reason, wait) { super(reason); this.wait = wait; }
}

/** Sends a file as it is, and everything else as JSON. A picture comes back as a file. */
export async function call(method, path, body) {
  const token = kept(way.name), file = body instanceof Blob, headers = { ...(body && !file && { "Content-Type": "application/json" }), ...(token && { Authorization: `Bearer ${token}` }) };
  const res = await fetch(path, { method, headers, body: body && (file ? body : JSON.stringify(body)) });
  if (res.ok) return res.status === 204 ? null : res.headers.get("Content-Type")?.startsWith("image/") ? res.blob() : res.json();
  throw new Refused((await res.json().catch(() => ({}))).error ?? "broken", Number(res.headers.get("Retry-After")));
}

export function tell(text, wrong) {
  message.textContent = text ?? "";
  message.hidden = !text;
  message.classList.toggle("wrong", Boolean(wrong));
}
const MANY = ["codes", "quick", "place", "everyone", "emails"];
const reason = (error) => error.message === "email" ? words.error_email : error.message === "code" ? words.error_code
  : MANY.includes(error.message) ? words.error_many : error.message === "terms" ? words.terms_old : error.message === "off" ? words.off : words.error;

/** Does one thing at a time, and says what went wrong. */
export async function busy(work, onRefusal) {
  if (holder.ariaBusy === "true") return;
  holder.ariaBusy = "true";
  tell();
  try { await work(); } catch (error) {
    if (!(error instanceof Refused)) console.error(error);
    if (error.message === "signed-out") { keep(way.name); await signedOut(); } else tell(onRefusal?.(error) ?? reason(error), true);
  } finally { holder.ariaBusy = "false"; }
}

/** What the page says above an account that is open. */
let heading;
function show(...parts) {
  for (const part of [google, email, ask, enter, none]) part.hidden = !parts.includes(part);
  ways.hidden = false;
  inside.hidden = true;
  title();
}

const title = () => { document.querySelector("h1").textContent = !inside.hidden ? heading ?? words.h1_in : creating ? words.create : words.h1; };
/** Signing in and creating an account look alike, but nobody gets an account without having chosen so. */
let creating = false;
function choice(isNew) {
  creating = isNew;
  have.ariaPressed = String(!isNew);
  fresh.ariaPressed = String(isNew);
  go.textContent = isNew ? words.create : words.h1;
  title();
}
/** The first step: how to sign in. */
const first = () => show(doors.google && google, doors.email && (doors.google ? email : ask));
for (const [button, isNew] of [[have, false], [fresh, true]]) button.onclick = () => {
  if (creating !== isNew) cube.turnBoth();
  choice(isNew);
  tell();
  first();
};

let doors;
async function signedOut() {
  ways.hidden = inside.hidden = true;
  doors ??= await call("GET", "/api/options");
  if (!doors.google && !doors.email) return tell(words.off);
  if (doors.google) await prepareGoogle();
  first();
}

/** Google sends people back with a ticket that only works together with the secret in this tab. */
async function prepareGoogle() {
  const hex = (buffer) => [...new Uint8Array(buffer)].map((byte) => byte.toString(16).padStart(2, "0")).join("");
  const secret = hex(crypto.getRandomValues(new Uint8Array(32)));
  google.href = `/auth/google?challenge=${hex(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(secret)))}&to=${way.to}-${lang}`;
  google.onclick = () => { keep(`${way.name}-secret`, secret); keep(`${way.name}-creating`, creating ? "yes" : ""); };
}

export async function signedIn() {
  heading = await way.open(await call("GET", way.me));
  sure.hidden = ways.hidden = true;
  inside.hidden = false;
  title();
}

/** What was right, but leads nowhere yet: none when there is no account, leaving when it was deleted and can still come back. */
let proof, lacks;
async function signIn(next, back = false) {
  proof = next;
  try {
    const { token, made, back: returned } = await call("POST", `${way.api}/login`, { ...proof, new: creating, back, web: true, lang });
    keep(way.name, token);
    keep(`${way.name}-email`, proof.email);
    await signedIn();
    cube.hop();
    if (returned) tell(words.back_done); else if (made) tell(words.made); else if (creating) tell(words.had);
  } catch (error) {
    if (!["none", "leaving"].includes(error.message)) throw error;
    lacks = error.message;
    if (lacks === "leaving") choice(false);
    doors ??= await call("GET", "/api/options");
    make.textContent = lacks === "leaving" ? words.back_yes : words.make;
    noneText.textContent = lacks === "leaving" ? say(words.leaving, { date: date(Date.now() + error.wait * 1000) }) : proof.email ? say(words.none, { email: proof.email }) : words.none_google;
    show(none);
    make.focus();
  }
}
make.onclick = () => busy(async () => {
  if (lacks === "leaving") return signIn(proof, true);
  choice(true);
  await signIn(proof);
});
stop.onclick = () => { tell(); first(); };

email.onclick = () => { show(ask); tell(); ask.email.focus(); };
ask.onsubmit = (event) => {
  event.preventDefault();
  const address = ask.email.value.trim();
  busy(async () => {
    await call("POST", `${way.api}/code`, { email: address, lang, new: creating });
    sent.textContent = say(words.sent, { email: address });
    enter.reset();
    show(enter);
    enter.code.focus();
  }, (error) => error.message === "code" && words.error_many);
};
enter.onsubmit = (event) => {
  event.preventDefault();
  busy(() => signIn({ email: ask.email.value.trim(), code: enter.code.value }));
};
enter.code.oninput = () => {
  enter.code.value = enter.code.value.replace(/\D/g, "");
  if (enter.code.value.length === 6) enter.requestSubmit();
};
other.onclick = () => { show(ask); tell(); ask.email.focus(); };
const leave = () => { keep(way.name); keep(`${way.name}-email`); };
out.onclick = () => busy(async () => { await call("POST", `${way.api}/logout`); leave(); await signedOut(); });
all.onclick = () => busy(async () => { await call("POST", `${way.api}/logout?all`); leave(); await signedOut(); tell(words.everywhere_done); });
remove.onclick = () => { sure.hidden = false; no.focus(); };
no.onclick = () => { sure.hidden = true; remove.focus(); };
yes.onclick = () => busy(async () => {
  // The address is only for the email that says so. An account with nothing in it is gone at once.
  const stays = await call("DELETE", way.me, { email: kept(`${way.name}-email`), lang });
  leave();
  choice(false);
  await signedOut();
  tell(stays ? say(words.deleted, { date: date(stays.until) }) : words.deleted_now);
  message.scrollIntoView({ block: "center" });
});

let way;
/** Starts the page. */
export function begin(which) {
  way = which;
  choice(location.hash === "#new");
  const back = /^#google=([\w-]+)$/.exec(location.hash)?.[1];
  if (back) history.replaceState(null, "", location.pathname);
  busy(async () => {
    if (back?.length === 43) {
      const secret = kept(`${way.name}-secret`);
      choice(Boolean(kept(`${way.name}-creating`)));
      keep(`${way.name}-secret`);
      keep(`${way.name}-creating`);
      try { return await signIn({ ticket: back, secret: secret ?? "" }); } catch (error) {
        await signedOut();
        throw error;
      }
    }
    if (kept(way.name)) return signedIn();
    await signedOut();
    if (back === "failed" || back === "later") throw new Refused(back);
  }, (error) => error.message === "later" ? words.error_many : error.message === "failed" || (back && error.message === "code") ? words.error_google : null);
}
