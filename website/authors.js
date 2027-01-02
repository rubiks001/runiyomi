// The page of an author: asking to publish, and what came of it. Signing in is in door.js.
import { begin, busy, call, holder, kept, lang, say, signedIn, tell } from "./door.js";
import { cube, date, words } from "./plain.js";
import { works } from "./works.js";

const [state, stateTitle, stateText, note, noteText, request, confirm, confirmSend, confirmCode, confirmed, missing, send] =
  ["state", "state-title", "state-text", "note", "note-text", "request", "confirm", "confirm-send", "confirm-code", "confirmed", "missing", "request-send"].map((id) => document.getElementById(id));
const fields = request.elements, message = document.getElementById("message");
/** The form is long, so what is said about a part of it stands right there. */
const sayAt = (place) => place.before(message);
holder.addEventListener("click", ({ target }) => { if (!request.contains(target)) holder.prepend(message); }, true);
let known;

/** What the page says for each state, and whether someone can send the form. */
const STATES = {
  new: (at) => (at.paused ? [words.paused_title, words.paused, false] : [null, null, true]),
  asked: (at) => [words.asked_title, say(words.asked, { date: date(at.asked), email: at.email }), false],
  more: () => [words.more_title, null, true],
  no: (at) => [words.no_title, at.paused ? words.paused : at.again > Date.now() ? say(words.again, { date: date(at.again) }) : null, at.again <= Date.now() && !at.paused],
  yes: () => [words.yes_title, words.yes, false],
  out: () => [words.out_title, words.out_text, false],
};

async function open(at) {
  // Whoever has been confirmed sees their manga. Until uploading is open there is only a word about it.
  const shelf = at.state === "yes" && await works();
  // It asks for the manga next, which nobody can send while requests are paused.
  if (at.paused) words.made = null;
  const [title, text, form] = STATES[at.state](at);
  state.hidden = !title || shelf;
  stateTitle.textContent = title ?? "";
  stateText.textContent = text ?? "";
  stateText.hidden = !text;
  note.hidden = !at.note;
  noteText.textContent = at.note ?? "";
  request.hidden = !form;
  send.textContent = at.state === "new" ? words.send : words.again_send;
  for (const name of ["pen", "link", "about"]) if (!fields[name].value) fields[name].value = at[name] ?? "";
  // Who signed in by email has shown that the address is theirs. Google doesn't tell us one.
  known = at.email ?? kept("author-email");
  confirmed.hidden = true;
  missing.hidden = true;
  confirm.hidden = Boolean(known);
}

const REASONS = { link: "error_link", wrong: "error_wrong", waiting: "error_waiting", later: "error_later", terms: "terms_old", paused: "paused" };
const why = (error) => (error.message === "changed" ? null : words[REASONS[error.message]]);

confirmSend.onclick = () => { sayAt(confirmCode); return busy(async () => {
  const email = fields.address.value.trim();
  await call("POST", "/api/author/confirm", { email, lang });
  tell(say(words.sent, { email }));
  confirmCode.hidden = false;
  fields.code.value = "";
  fields.code.focus();
}, (error) => error.message === "code" && words.error_many); };

/** The code is checked as soon as it's whole, and not only together with everything else. */
const prove = () => busy(async () => {
  const email = fields.address.value.trim();
  try { await call("PUT", "/api/author/confirm", { email, code: fields.code.value }); } catch (error) {
    fields.code.value = "";
    fields.code.focus();
    throw error;
  }
  known = email;
  confirm.hidden = true;
  confirmed.textContent = say(words.confirmed, { email });
  confirmed.hidden = false;
  if (!missing.hidden) lacking();
  cube.hop();
});
fields.code.oninput = () => {
  fields.code.value = fields.code.value.replace(/\D/g, "");
  if (fields.code.value.length === 6) { sayAt(confirmCode); prove(); }
};

/** What is left to fill in, as the fields and what to say. The button always says it, instead of only being grey. */
function lacking() {
  const empty = [[fields.pen, words.pen], [fields.link, words.link], [fields.about, words.about], ...(known ? [] : confirmCode.hidden ? [[fields.address, fields.address.value.trim() ? words.code_label : words.email_label]] : [[fields.code, words.code_label]])].filter(([field]) => field === fields.address || !field.value.trim() || field === fields.code);
  const short = !empty.length && fields.about.value.trim().length < 10, tick = !empty.length && !short && !fields.mine.checked;
  const text = empty.length ? say(words.missing, { what: new Intl.ListFormat(lang, { type: "conjunction" }).format(empty.map(([, name]) => name)) }) : short ? words.about_short : tick ? words.terms_first : "";
  missing.textContent = text;
  missing.hidden = !text;
  for (const field of [fields.pen, fields.link, fields.about, fields.address, fields.code]) field.ariaInvalid = empty.some(([one]) => one === field) || (short && field === fields.about) ? "true" : null;
  return empty[0]?.[0] ?? (short ? fields.about : tick ? fields.mine : null);
}
request.addEventListener("input", () => { if (!missing.hidden) lacking(); });

request.onsubmit = (event) => {
  event.preventDefault();
  const first = lacking();
  if (first) return first.focus();
  sayAt(send);
  busy(async () => {
    const sent = { terms: words.terms, pen: fields.pen.value, link: fields.link.value.trim(), about: fields.about.value, mine: fields.mine.checked, email: known };
    try {
      await call("PUT", "/api/author/request", sent);
    } catch (error) {
      // Decided in the meantime, or sent from another tab: show how it is now.
      if (error.message !== "changed") throw error;
    }
    await signedIn();
    holder.prepend(message);
    fields.mine.checked = false;
    cube.hop();
    state.scrollIntoView({ block: "center" });
  }, why);
};

begin({ name: "author", api: "/api/author", me: "/api/author", to: "author", open });
