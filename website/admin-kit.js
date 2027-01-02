// What every section of the admin page uses.
import { make } from "./make.js";
import { cube } from "./plain.js";

export { make };

const holder = document.getElementById("admin"), message = document.getElementById("message");
const REASONS = {
  code: "This code isn’t right or is too old.", email: "That doesn’t look like an email address.", off: "Signing in isn’t set up yet.", changed: "This was changed in the meantime. Here is how it is now.",
  wrong: "Please write a message to the author first.", quick: "Too many tries. Wait a minute.", place: "Too many tries today.", there: "This address is an admin already.", most: "There is no room for more admins. Remove one first.", super: "You can’t do that.",
  terms: "The terms have just changed. Load the page again.",
  right: "You can’t do this any more.",
  survey: "Write the question in English, and two to six answers.", "survey-language": "This language needs a question and as many answers as the English one. Or leave it empty.", dates: "Please check the days. The last one can’t be before the first, and a survey can’t start in the past or take longer than a year.",
  begun: "This survey has started, so its question can’t change any more.", open: "End the survey first.", surveys: "There are 50 surveys already. Remove an old one first.", name: "This name is too long.", look: "Choose a design first.",
  message: "Write a title and a text in English.", "message-language": "This language needs a title and a text. Or leave both empty.", "message-open": "Stop the message first.", messages: "There is no room for another message. At most five can be open or coming, and 50 in all. Stop or remove one first.",
  "way-link": "This link doesn’t fit the service. Open your page there, and copy its address from the browser.", "way-words": "Write your own words, at most 40 letters.", "way-name": "Write the name of the website, at most 40 letters.", "donation-note": "The message can have at most 300 letters.",
  problem: "This text is too long.",
  link: "This link doesn’t work. It has to start with https://",
  none: "This Google account isn’t on the admin list. Choose another one, or use a code by email.", failed: "Signing in with Google didn’t work. Try again.", later: "Too many tries. Try again later.",
};
export const RIGHTS = { authors: "Authors", analytics: "Analytics", surveys: "Surveys", messages: "Messages", schedule: "Schedule", settings: "Settings", activity: "Activity", works: "Manga" };
/** What admin.js does when someone is signed out, and when what is shown is old. */
export const on = { signedOut: async () => {}, changed: async () => {} };

export function tell(text, wrong) {
  message.textContent = text ?? "";
  message.hidden = !text;
  message.classList.toggle("wrong", Boolean(wrong));
}
export function done(text) { cube.hop(); tell(text); }

export async function call(method, path, body) {
  const res = await fetch(path, { method, headers: body && { "Content-Type": "application/json" }, body: body && JSON.stringify(body) });
  if (res.ok) return res.status === 204 ? null : res.json();
  throw new Error((await res.json().catch(() => ({}))).error ?? "broken");
}
export const working = () => holder.ariaBusy === "true";
/** One thing at a time, and always a word about what went wrong. */
export async function busy(work) {
  if (working()) return;
  holder.ariaBusy = "true";
  tell();
  try { await work(); } catch (error) {
    if (error.message === "signed-out") await on.signedOut();
    else tell(REASONS[error.message] ?? "Something went wrong. Try again later.", true);
    if (["changed", "right", "terms"].includes(error.message)) await on.changed().catch(() => {});
  } finally { holder.ariaBusy = "false"; }
}

export function draw(tag, attributes = {}, ...inner) {
  const one = document.createElementNS("http://www.w3.org/2000/svg", tag);
  for (const [name, value] of Object.entries(attributes)) one.setAttribute(name, value);
  one.append(...inner);
  return one;
}
/** A list to choose from: pairs of a value and its name. */
export function choice(label, options, value, onchange) {
  const list = make("select", { onchange: () => onchange(list.value) }, ...options.map(([id, text]) => make("option", { value: id, text })));
  list.value = value;
  return make("label", {}, label, list);
}
export const button = (text, onclick, kind = "plainly") => make("button", { type: "button", className: `button ${kind}`, text, onclick });

export const when = (at) => new Intl.DateTimeFormat("en-GB", { dateStyle: "medium", timeStyle: "short" }).format(at);
export const date = (day) => new Intl.DateTimeFormat("en-GB", { dateStyle: "medium", timeZone: "UTC" }).format(Date.parse(day));
/** What a text can be written in besides English. */
export const LANGUAGES = ["ar", "de", "es", "fr", "id", "ja", "ko", "pt", "ru", "zh"], languages = new Intl.DisplayNames("en", { type: "language" });
export const later = (day, days) => new Date(Date.parse(day) + days * 86400_000).toISOString().slice(0, 10);
export const field = (label, input, hint) => make("label", {}, label, ...(hint ? [make("small", { text: hint })] : []), input);
export const number = (value) => value.toLocaleString("en");

/** Hands over a file that was made here. */
export function save(name, text) {
  const link = make("a", { href: URL.createObjectURL(new Blob([text], { type: "text/csv;charset=utf-8" })), download: name });
  link.click();
  setTimeout(() => URL.revokeObjectURL(link.href), 60_000);
}
/** The top of a report on paper. On the screen it isn't shown. */
export const paper = (title, about) => make("div", { className: "paper" }, make("img", { src: "/icon.svg", alt: "" }), make("div", {}, make("strong", { text: `Runiyomi: ${title}` }), make("span", { text: about }), make("span", { text: `Made on ${when(Date.now())}` })));
/** Browsers print into a PDF, and take its name from the title of the page. */
export function print(name) {
  const title = document.title;
  document.title = name;
  // On paper nobody can unfold anything.
  for (const one of document.querySelectorAll("details.author")) one.open = true;
  addEventListener("afterprint", () => { document.title = title; }, { once: true });
  window.print();
}
