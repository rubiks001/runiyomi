// Messages that pop up once for everyone who uses the app.
import { button, busy, call, choice, date, done, field, LANGUAGES, languages, later, make } from "./admin-kit.js";
import { picture } from "./looks.js";
import { LOOKS, READY } from "./message-words.js";

const named = (look) => LOOKS.find(([id]) => id === look)?.[1] ?? "Plain";

/** One language of a message. */
function wording(lang) {
  const title = make("input", { type: "text", maxLength: 80, lang, dir: "auto" }), text = make("textarea", { rows: 5, maxLength: 1000, lang, dir: "auto" });
  return { lang, title, text, parts: [field("Title", title), field("Message", text)], read: () => ({ title: title.value.trim(), text: text.value.trim() }), write: (words) => { title.value = words?.title ?? ""; text.value = words?.text ?? ""; } };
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
  // What people will see, as it is right now.
  let look = "plain";
  const shown = make("div", { className: "popup" }), others_ = make("summary", { text: "Other languages" });
  const words = () => {
    const { title, text } = english.read(), filled = others.filter((one) => one.title.value).length;
    others_.textContent = `Other languages (${filled} of ${others.length} filled in)`;
    shown.querySelector("strong").textContent = title || "Your title";
    shown.querySelector("p").textContent = text || "Your message";
    shown.querySelector("span.button").textContent = link.value.trim() ? "Open in browser" : "OK";
  };
  const draw = () => {
    shown.replaceChildren(picture(look, true), make("strong"), make("p"), make("span", { className: "button" }));
    shown.dataset.look = look;
    for (const one of looks.children) one.ariaPressed = String(one.value === look);
    words();
  };
  const looks = make("div", { className: "looks", role: "group", ariaLabel: "Design" }, ...LOOKS.map(([id, text]) => make("button", { type: "button", value: id, onclick: () => { look = id; draw(); box.oninput(); } }, picture(id, false), make("span", { text }))));
  const ready = choice("Start with", [["", "An empty message"], ...READY.map(({ name }, i) => [String(i), name])], "", (value) => {
    const one = READY[value];
    for (const each of all) each.write(one?.words[each.lang]);
    look = one?.look ?? "plain";
    draw();
    box.oninput();
  });
  // Asks once more, as it can't be changed after that.
  box.onsubmit = (event) => {
    event.preventDefault();
    busy(async () => {
      const typed = read(), sure = button("Yes, send it", () => busy(async () => {
        await call("POST", "/api/admin/message", { words: typed, look, link: link.value, starts: from.value, ends: to.value });
        await again();
        done(from.value <= today ? "The message is sent." : `The message starts on ${date(from.value)}.`);
      }), ""), no = button("Cancel", () => row.replaceChildren(...first));
      row.replaceChildren(make("span", { text: "Everyone who uses the app sees it. It can’t be changed after that, only stopped." }), sure, no);
      no.focus();
    });
  };
  // What was typed since then wouldn't be what is sent.
  box.oninput = () => { words(); if (!send.isConnected) row.replaceChildren(...first); };
  row.append(...first);
  box.append(make("h3", { text: "New message" }), ready, make("b", { text: "Design" }), looks, shown, ...english.parts, field("Link", link, "Only if the message needs a button that opens a page"),
    make("details", {}, others_, make("p", { className: "hint", text: "People see English where a language is empty." }),
      ...others.map((one) => make("fieldset", {}, make("legend", { text: languages.of(one.lang) }), ...one.parts))),
    make("div", { className: "filters" }, field("First day", from), field("Last day", to)),
    make("p", { className: "hint", text: "Versions older than 1.0.0 show the same words without the design." }), row);
  draw();
  return box;
}

const state = (one, today) => (one.stopped !== null ? `Stopped on ${date(new Date(one.stopped).toISOString().slice(0, 10))}` : one.ends < today ? "Over" : one.open ? "The app shows it now" : "Not started yet");

function card(one, today, again) {
  const { title, text } = one.words.en, row = make("p", { className: "actions" }), act = (path, said) => () => busy(async () => { await call("POST", `/api/admin/message/${path}`, { id: one.id }); await again(); done(said); });
  const sure = (name, yes, work) => button(name, () => { const no = button("Cancel", () => row.replaceChildren(...first)); row.replaceChildren(button(yes, work, "danger"), no); no.focus(); });
  const first = [...(one.stopped === null && one.ends >= today ? [sure("Stop", "Yes, stop it", act("end", "The message is stopped. Nobody new sees it."))] : []), ...(one.open ? [] : [sure("Remove", "Yes, remove it", act("remove", "The message is removed."))])];
  row.append(...first);
  return make("article", { className: "author" }, make("h3", { text: title }), make("p", { className: "about", text }), ...(one.link ? [make("p", {}, make("a", { href: one.link, text: one.link, target: "_blank", rel: "noopener noreferrer" }))] : []),
    make("p", { className: "hint", text: `${state(one, today)} · ${named(one.look)} · ${date(one.starts)} to ${date(one.ends)} · in ${Object.keys(one.words).length} of ${LANGUAGES.length + 1} languages · by ${one.by}` }), row);
}

export async function messages({ again }) {
  const { today, messages: all } = await call("GET", "/api/admin/messages"), writing = make("div");
  const close = () => { writing.replaceChildren(); fresh.hidden = false; };
  const fresh = button("New message", () => { fresh.hidden = true; writing.replaceChildren(form(today, close, again)); writing.scrollIntoView({ block: "start" }); writing.querySelector("select").focus({ preventScroll: true }); }, "");
  return [
    make("p", { className: "hint", text: "Everyone sees a message once. Each phone looks for new ones every 15 minutes while the app is open." }),
    make("div", { className: "exports" }, fresh), writing,
    make("div", { className: "stack" }, ...(all.length ? all.map((one) => card(one, today, again)) : [make("p", { className: "hint", text: "There are no messages yet." })])),
  ];
}
