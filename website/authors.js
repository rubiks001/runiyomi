// The page of an author: asking to publish, and what came of it. Signing in is in door.js.
import { begin, busy, call, kept, lang, say, signedIn, tell } from "./door.js";
import { cube, date, words } from "./plain.js";
import { works } from "./works.js";

const [state, stateTitle, stateText, note, noteText, request, confirm, confirmSend, confirmCode, send] =
  ["state", "state-title", "state-text", "note", "note-text", "request", "confirm", "confirm-send", "confirm-code", "request-send"].map((id) => document.getElementById(id));
const fields = request.elements;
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
  confirm.hidden = Boolean(known);
}

const REASONS = { link: "error_link", wrong: "error_wrong", waiting: "error_waiting", later: "error_later", terms: "terms_old", paused: "paused" };
const why = (error) => (error.message === "changed" ? null : words[REASONS[error.message]]);

confirmSend.onclick = () => busy(async () => {
  const email = fields.address.value.trim();
  await call("POST", "/api/author/confirm", { email, lang });
  tell(say(words.sent, { email }));
  confirmCode.hidden = false;
  fields.code.focus();
}, (error) => error.message === "code" && words.error_many);

request.onsubmit = (event) => {
  event.preventDefault();
  // Only the tick is missing, so it says just that.
  if (!fields.mine.checked && fields.pen.value.trim() && fields.about.value.trim().length >= 10) { tell(words.terms_first, true); return fields.mine.focus(); }
  busy(async () => {
    const sent = { terms: words.terms, pen: fields.pen.value, link: fields.link.value.trim(), about: fields.about.value, mine: fields.mine.checked, email: known ?? fields.address.value.trim() };
    try {
      await call("PUT", "/api/author/request", known ? sent : { ...sent, code: fields.code.value.trim() });
    } catch (error) {
      // Decided in the meantime, or sent from another tab: show how it is now.
      if (error.message !== "changed") throw error;
    }
    await signedIn();
    fields.mine.checked = false;
    cube.hop();
    state.scrollIntoView({ block: "center" });
  }, why);
};

begin({ name: "author", api: "/api/author", me: "/api/author", to: "author", open });
