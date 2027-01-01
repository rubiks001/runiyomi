// Messages that pop up once for everyone who uses the app.
import { button, busy, call, date, done, field, LANGUAGES, languages, later, make } from "./admin-kit.js";

/** One language of a message. */
function wording(lang) {
  const title = make("input", { type: "text", maxLength: 80, lang, dir: "auto" }), text = make("textarea", { rows: 5, maxLength: 1000, lang, dir: "auto" });
  return { lang, title, text, parts: [field("Title", title), field("Message", text)], read: () => ({ title: title.value.trim(), text: text.value.trim() }) };
}

function form(today, close, again) {
  const box = make("form", { className: "survey stack", noValidate: true }), all = ["en", ...LANGUAGES].map(wording), [english, ...others] = all;
  const link = make("input", { type: "url", maxLength: 300, placeholder: "https://", dir: "ltr" }), from = make("input", { type: "date", value: today, min: today }), to = make("input", { type: "date", value: later(today, 14), min: today });
  const row = make("p", { className: "actions" }), send = make("button", { className: "button", text: "Send to everyone" }), first = [send, button("Cancel", close)];
  /** What was typed, or an error that says which language it is about. */
  const read = () => {
    const words = Object.fromEntries(all.map((one) => [one.lang, one.read()]).filter(([lang, { title, text }]) => lang === "en" || title || text)), wrong = Object.entries(words).find(([, { title, text }]) => !title || !text);
    if (!wrong) return words;
    const one = all.find(({ lang }) => lang === wrong[0]), folded = one.title.closest("details");
    if (folded) folded.open = true;
    (wrong[1].title ? one.text : one.title).focus();
    throw new Error(wrong[0] === "en" ? "message" : "message-language");
  };
  // Asks once more, as it can't be changed after that.
  box.onsubmit = (event) => {
    event.preventDefault();
    busy(async () => {
      const words = read(), sure = button("Yes, send it", () => busy(async () => {
        await call("POST", "/api/admin/message", { words, link: link.value, starts: from.value, ends: to.value });
        await again();
        done(from.value <= today ? "The message is sent." : `The message starts on ${date(from.value)}.`);
      }), ""), no = button("Cancel", () => row.replaceChildren(...first));
      row.replaceChildren(make("span", { text: "Everyone who uses the app sees it. It can’t be changed after that, only stopped." }), sure, no);
      no.focus();
    });
  };
  // What was typed since then wouldn't be what is sent.
  box.oninput = () => { if (!send.isConnected) row.replaceChildren(...first); };
  row.append(...first);
  box.append(make("h3", { text: "New message" }), ...english.parts, field("Link", link, "Only if the message needs a button that opens a page"),
    make("details", {}, make("summary", { text: "Other languages" }), make("p", { className: "hint", text: "People see English where a language is empty." }),
      ...others.map((one) => make("fieldset", {}, make("legend", { text: languages.of(one.lang) }), ...one.parts))),
    make("div", { className: "filters" }, field("First day", from), field("Last day", to)),
    make("p", { className: "hint", text: "Who opens the app after the last day doesn’t see it any more. Days change at midnight UTC." }), row);
  return box;
}

const state = (one, today) => (one.stopped !== null ? `Stopped on ${date(new Date(one.stopped).toISOString().slice(0, 10))}` : one.ends < today ? "Over" : one.open ? "The app shows it now" : "Not started yet");

function card(one, today, again) {
  const { title, text } = one.words.en, row = make("p", { className: "actions" }), act = (path, said) => () => busy(async () => { await call("POST", `/api/admin/message/${path}`, { id: one.id }); await again(); done(said); });
  const sure = (name, yes, work) => button(name, () => { const no = button("Cancel", () => row.replaceChildren(...first)); row.replaceChildren(button(yes, work, "danger"), no); no.focus(); });
  const first = [...(one.stopped === null && one.ends >= today ? [sure("Stop", "Yes, stop it", act("end", "The message is stopped. Nobody new sees it."))] : []), ...(one.open ? [] : [sure("Remove", "Yes, remove it", act("remove", "The message is removed."))])];
  row.append(...first);
  return make("article", { className: "author" }, make("h3", { text: title }), make("p", { className: "about", text }), ...(one.link ? [make("p", {}, make("a", { href: one.link, text: one.link, target: "_blank", rel: "noopener noreferrer" }))] : []),
    make("p", { className: "hint", text: `${state(one, today)} · ${date(one.starts)} to ${date(one.ends)} · in ${Object.keys(one.words).length} of ${LANGUAGES.length + 1} languages · by ${one.by}` }), row);
}

export async function messages({ again }) {
  const { today, messages: all } = await call("GET", "/api/admin/messages"), writing = make("div");
  const close = () => { writing.replaceChildren(); fresh.hidden = false; };
  const fresh = button("New message", () => { fresh.hidden = true; writing.replaceChildren(form(today, close, again)); writing.scrollIntoView({ block: "start" }); writing.querySelector("input").focus({ preventScroll: true }); }, "");
  return [
    make("p", { className: "hint", text: "A message pops up once on each phone: within about 15 minutes when the app is open, otherwise the next time it’s opened with internet. Nobody can see who read it. This works from version 0.17.0 of the app." }),
    make("div", { className: "exports" }, fresh), writing,
    make("div", { className: "stack" }, ...(all.length ? all.map((one) => card(one, today, again)) : [make("p", { className: "hint", text: "There are no messages yet." })])),
  ];
}
