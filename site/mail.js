// The emails about signing in: the code, the welcome, and who signed in when, where and on what.
import { AUTHOR_WORDS } from "./author-words.js";
import { ADMIN_WORDS, MAIL_WORDS } from "./mail-words.js";

const FROM = "Runiyomi <runiyomi@rubiks.website>", SITE = "https://runiyomi.rubiks.website", MAKER = "https://rubiks.website";
export const BACK = {
  en: "Back to Runiyomi", es: "Volver a Runiyomi", pt: "Voltar ao Runiyomi", fr: "Revenir à Runiyomi", de: "Zurück zu Runiyomi", id: "Kembali ke Runiyomi",
  ru: "Вернуться в Runiyomi", ar: "العودة إلى Runiyomi", ja: "Runiyomiに戻る", ko: "Runiyomi로 돌아가기", zh: "返回 Runiyomi",
};

/** Admins read English. Everyone else gets their own language. */
const wordsFor = (lang, who) => (who === "admin" ? ADMIN_WORDS : (who === "author" ? AUTHOR_WORDS : MAIL_WORDS)[lang]);
const PAGE = { reader: "account", admin: "admin", author: "authors" };
export const known = (lang) => Object.hasOwn(MAIL_WORDS, String(lang));
const safe = (text) => String(text).replace(/[&<>"']/g, (sign) => `&#${sign.charCodeAt(0)};`);
/** The first of a browser's languages that there are words in. */
export const languageOf = (request) => (request.headers.get("Accept-Language") ?? "").toLowerCase().split(",").map((one) => one.trim().slice(0, 2)).find(known) ?? "en";

// ---- What an email looks like ----
// Mail programs know little of the web: tables hold it together, and every style is written where it is used. The classes are
// for the dark mode of those that know more.

const FONT = "font-family:Archivo,-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,Arial,sans-serif";
const STYLE = `:root{color-scheme:light dark;supported-color-schemes:light dark}
@media (prefers-color-scheme:dark){.page{background:#111!important}.card{background:#1b1523!important;border-color:#3b3346!important}.text{color:#fff!important}.quiet{color:#b9b0c8!important}.raised{background:#2a2236!important}.link{color:#a47bff!important}.line{border-color:#3b3346!important}.day{display:none!important}.night{display:inline-block!important}}
@media (max-width:480px){.in{padding-left:22px!important;padding-right:22px!important}.code{font-size:34px!important;letter-spacing:5px!important}}`;

const paragraph = (text, more = "") => `<p class="text" style="margin:0 0 16px;${FONT};font-size:16px;line-height:1.55;color:#111;${more}">${text}</p>`;
const quiet = (text, more = "") => `<p class="quiet" style="margin:0;${FONT};font-size:14px;line-height:1.55;color:#57505f;${more}">${text}</p>`;
const button = (url, text) => `<table role="presentation" cellpadding="0" cellspacing="0" border="0" style="margin:0 auto"><tr><td align="center" bgcolor="#7c3aed" style="border-radius:12px;background:#7c3aed"><a href="${url}" target="_blank" style="display:inline-block;padding:14px 30px;${FONT};font-size:16px;font-weight:700;line-height:1.25;color:#fff;text-decoration:none">${text}</a></td></tr></table>`;
const box = (content, more = "") => `<table role="presentation" width="100%" cellpadding="0" cellspacing="0" border="0" style="margin:8px 0 20px"><tr><td class="raised" bgcolor="#f1edfb" style="border-radius:12px;background:#f1edfb;${more}">${content}</td></tr></table>`;

function letter(lang, words, { title, first, body }) {
  const at = `${SITE}${lang === "en" ? "" : `/${lang}`}`, side = lang === "ar" ? "right" : "left";
  const link = (url, text) => `<a class="link" href="${url}" target="_blank" style="color:#7c3aed;text-decoration:underline">${text}</a>`;
  return `<!DOCTYPE html>
<html lang="${lang}" dir="${lang === "ar" ? "rtl" : "ltr"}"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><meta name="color-scheme" content="light dark"><meta name="supported-color-schemes" content="light dark"><title>${title}</title><style>${STYLE}</style></head>
<body class="page" style="margin:0;padding:0;background:#f1edfb">
<div style="display:none;max-height:0;overflow:hidden;opacity:0">${first}${"&#8199;&#847; ".repeat(40)}</div>
<table class="page" role="presentation" width="100%" cellpadding="0" cellspacing="0" border="0" bgcolor="#f1edfb" style="background:#f1edfb"><tr><td align="center" style="padding:28px 12px">
<table class="card" role="presentation" width="100%" cellpadding="0" cellspacing="0" border="0" bgcolor="#ffffff" style="max-width:560px;border:1px solid #ddd3f2;border-radius:18px;border-collapse:separate;overflow:hidden;background:#fff">
<tr><td class="in" align="${side}" bgcolor="#7c3aed" style="padding:22px 36px;background:#7c3aed"><a href="${at}/" target="_blank" style="text-decoration:none"><img src="${SITE}/brand/mail-logo.png" width="175" height="48" alt="Runiyomi" style="display:block;border:0;${FONT};font-size:24px;font-weight:800;color:#fff"></a></td></tr>
<tr><td class="in" align="${side}" style="padding:34px 36px 30px"><h1 class="text" style="margin:0 0 12px;${FONT};font-size:27px;font-weight:800;line-height:1.2;color:#111">${title}</h1>
${body}</td></tr>
<tr><td class="in line" align="center" style="padding:22px 36px 26px;border-top:1px solid #ddd3f2">
${quiet(words.why, "font-size:13px;margin-bottom:10px")}
${quiet([link(`${at}/`, "runiyomi.rubiks.website"), link(`${at}/privacy/`, words.privacy), link(`${MAKER}/contact?app=runiyomi`, words.report)].join(" &nbsp;·&nbsp; "), "font-size:13px")}
<table role="presentation" cellpadding="0" cellspacing="0" border="0" style="margin:20px auto 0"><tr><td align="center"><a href="${MAKER}" target="_blank" style="text-decoration:none"><img class="day" src="${SITE}/brand/rubiks.png" width="44" height="34" alt="" style="display:inline-block;border:0"><img class="night" src="${SITE}/brand/rubiks-light.png" width="44" height="34" alt="" style="display:none;border:0"><br><span class="quiet" dir="ltr" style="font-family:'JetBrains Mono',Menlo,Consolas,monospace;font-size:11px;letter-spacing:2px;color:#57505f">MADE BY RUBIKS</span></a></td></tr></table>
</td></tr></table>
</td></tr></table></body></html>`;
}

/** @return whether the mail service took it. */
async function send(env, to, subject, text, html) {
  try {
    const res = await fetch("https://api.resend.com/emails", {
      method: "POST", headers: { Authorization: `Bearer ${env.MAIL_KEY}`, "Content-Type": "application/json" },
      body: JSON.stringify({ from: FROM, to: [to], subject, text, html }),
    });
    // Never the address: it isn't kept anywhere, so not in the log either.
    if (!res.ok) console.error("The mail service said no:", res.status);
    return res.ok;
  } catch (error) {
    console.error("The mail service didn't answer:", error);
    return false;
  }
}

const foot = (words) => `\n\n--\n${words.why}\n${SITE}\nMade by Rubiks: ${MAKER}`;

/** @param kind in, up, have or none, see mail-words.js. */
export function codeMail(env, to, code, asked, kind, who = "reader") {
  const lang = known(asked) ? asked : "en", words = wordsFor(lang, who), [subject, title, text] = words[kind];
  // A mail program runs no scripts, so the button opens a page that copies. What is after the # never reaches a server.
  const copy = `${SITE}${lang === "en" ? "" : `/${lang}`}/code/#${code}`;
  const body = paragraph(text)
    + box(`<div class="code text" dir="ltr" style="font-family:'JetBrains Mono',Menlo,Consolas,monospace;font-size:42px;font-weight:700;letter-spacing:8px;line-height:1.2;color:#111;-webkit-user-select:all;user-select:all">${code}</div>`, "padding:22px 12px;text-align:center")
    + button(copy, words.copy) + paragraph(words.life, "margin-top:24px;margin-bottom:10px;font-size:15px") + quiet(words.ignore);
  return send(env, to, subject.replace("{code}", code), `${title}\n\n${text}\n\n${code}\n\n${words.life}\n${words.ignore}${foot(words)}`, letter(lang, words, { title, first: `${code}. ${text}`, body }));
}

const BROWSERS = [["Edge", /Edg(A|iOS)?\//], ["Opera", /OPR\//], ["Samsung Internet", /SamsungBrowser\//], ["Firefox", /Firefox\/|FxiOS\//], ["Chrome", /Chrome\/|CriOS\//], ["Safari", /Safari\//]];
const SYSTEMS = [["iPhone", /iPhone/], ["iPad", /iPad/], ["Android", /Android/], ["Windows", /Windows/], ["Chromebook", /CrOS/], ["Mac", /Mac OS X/], ["Linux", /Linux/]];
/** What the app says about its phone, or what a browser says about itself. */
function deviceOf(said, agent) {
  const plain = typeof said === "string" ? said.replace(/[^\p{L}\p{N} ().,_+-]/gu, "").trim().slice(0, 60) : "";
  if (plain) return plain;
  const [browser, system] = [BROWSERS, SYSTEMS].map((all) => all.find(([, sign]) => sign.test(agent ?? ""))?.[0]);
  return browser && system ? `${browser} (${system})` : browser ?? system;
}

function placeOf({ city, country } = {}, lang) {
  let name;
  try { name = country && new Intl.DisplayNames([lang], { type: "region" }).of(country); } catch { /* Not a country, such as T1 for Tor. */ }
  const place = [city, name].filter(Boolean).join(lang === "ar" ? "، " : lang === "ja" || lang === "zh" ? "、" : ", ");
  // The name of a city is often in Latin letters. The sign in front keeps the line in the direction of Arabic.
  return place && lang === "ar" ? `\u200f${place}` : place;
}

function timeOf(lang, zone) {
  const write = (timeZone) => {
    const tag = lang === "en" ? "en-GB" : lang, now = Date.now();
    const offset = new Intl.DateTimeFormat("en", { timeZone, timeZoneName: "shortOffset" }).formatToParts(now).find((part) => part.type === "timeZoneName").value;
    return `${new Intl.DateTimeFormat(tag, { dateStyle: "long", timeStyle: "short", timeZone }).format(now)} (${offset})`;
  };
  try { return write(zone ?? "UTC"); } catch { return write("UTC"); }
}

const longDate = (lang, at) => new Intl.DateTimeFormat(lang === "en" ? "en-GB" : lang, { dateStyle: "long" }).format(at);

/** Tells someone that they, or someone else, signed in. None of it is kept. */
export const signedInMail = (env, to, asked, { made, ...more }) => happened(env, to, asked, made ? "welcome" : "alert", "not_text", more);
/** Tells someone that their account was deleted, and until when they can have it back. */
export const leavingMail = (env, to, asked, { until, ...more }) => happened(env, to, asked, "gone", "gone_not", more, until);

function happened(env, to, asked, kind, not, { device, request, who = "reader" }, until) {
  const lang = known(asked) ? asked : "en", words = wordsFor(lang, who), home = `${SITE}${lang === "en" ? "" : `/${lang}`}/${PAGE[who]}/`, [subject, title, text] = words[kind].map((one) => one.replace("{date}", () => longDate(lang, until)));
  const rows = [
    [words.when, timeOf(lang, request.cf?.timezone)], [words.where, placeOf(request.cf, lang) || words.unknown],
    [words.device, deviceOf(device, request.headers.get("User-Agent")) || words.unknown],
  ];
  const side = lang === "ar" ? "right" : "left", table = rows.map(([name, value]) => `<tr><td class="quiet" align="${side}" valign="top" style="padding:6px 0;padding-inline-end:18px;${FONT};font-size:14px;line-height:1.5;color:#57505f;white-space:nowrap">${name}</td><td class="text" align="${side}" valign="top" width="100%" style="padding:6px 0;${FONT};font-size:15px;font-weight:700;line-height:1.5;color:#111"><bdi>${safe(value)}</bdi></td></tr>`).join("");
  const body = paragraph(text) + box(`<table role="presentation" width="100%" cellpadding="0" cellspacing="0" border="0">${table}</table>`, "padding:14px 20px")
    + quiet(words.near, "margin-bottom:22px;font-size:13px") + paragraph(`<strong>${words.not}</strong> ${words[not]}`, "font-size:15px;margin-bottom:22px")
    + button(home, words.account);
  return send(env, to, subject, `${title}\n\n${text}\n\n${rows.map((row) => row.join(": ")).join("\n")}\n${words.near}\n\n${words.not} ${words[not]}\n${home}${foot(words)}`, letter(lang, words, { title, first: `${rows.map((row) => safe(row[1])).join(" · ")}. ${text}`, body }));
}

const lines = (text) => safe(text).replace(/\n/g, "<br>");

/** Tells an author what an admin decided: yes, more, no or out, see author-words.js. */
export function decisionMail(env, to, lang, state, note) {
  const words = wordsFor(lang, "author"), [subject, title, text] = words[state], home = `${SITE}${lang === "en" ? "" : `/${lang}`}/authors/`;
  const said = note && box(quiet(words.note, "margin-bottom:6px;font-size:13px") + paragraph(lines(note), "margin-bottom:0"), "padding:16px 20px");
  return send(env, to, subject, `${title}\n\n${text}\n${note && `\n${words.note}:\n${note}\n`}\n${home}${foot(words)}`, letter(lang, words, { title, first: text, body: paragraph(text) + said + button(home, words.account) }));
}

/** What an admin decided about a chapter or a series: work_yes, work_no, work_out or work_back, see author-words.js. */
export function workMail(env, to, lang, kind, { title: name, number, note }) {
  const words = wordsFor(lang, "author"), home = `${SITE}${lang === "en" ? "" : `/${lang}`}/authors/`;
  const [subject, title, text] = words[kind].map((one) => one.replace("{title}", () => name).replace("{number}", () => new Intl.NumberFormat(lang === "ar" ? "ar-u-nu-latn" : lang, { useGrouping: false }).format(number ?? 0)));
  const said = note ? box(quiet(words.note, "margin-bottom:6px;font-size:13px") + paragraph(lines(note), "margin-bottom:0"), "padding:16px 20px") : "";
  return send(env, to, subject, `${title}\n\n${text}\n${note ? `\n${words.note}:\n${note}\n` : ""}\n${home}${foot(words)}`, letter(lang, words, { title: safe(title), first: safe(text), body: paragraph(safe(text)) + said + button(home, words.account) }));
}

/** Tells an author that a series was deleted, and until when it can come back. */
export function binMail(env, to, asked, { title: name, until }) {
  const lang = known(asked) ? asked : "en", words = wordsFor(lang, "author"), home = `${SITE}${lang === "en" ? "" : `/${lang}`}/authors/`;
  const [subject, title, text] = words.work_gone.map((one) => one.replace("{date}", () => longDate(lang, until)).replace("{title}", () => name));
  return send(env, to, subject, `${title}\n\n${text}\n\n${words.work_gone_not}\n${home}${foot(words)}`, letter(lang, words, { title, first: safe(text), body: paragraph(safe(text)) + paragraph(words.work_gone_not, "font-size:15px;margin-bottom:22px") + button(home, words.account) }));
}

/** To the first admin on the list, in English. */
function adminMail(env, to, subject, title, text, more = "") {
  const words = ADMIN_WORDS, home = `${SITE}/admin/`;
  const body = paragraph(safe(text)) + (more && box(paragraph(lines(more), "margin-bottom:0"), "padding:16px 20px")) + button(home, words.account);
  return send(env, to, subject, `${title}\n\n${text}\n${more && `\n${more}\n`}\n${home}${foot(words)}`, letter("en", words, { title, first: safe(text), body }));
}
export const waitingMail = (env, to, { title, pen, number }) => adminMail(env, to, `${title}: a chapter is waiting`, "A chapter is waiting", `${pen} sent chapter ${number} of “${title}”. Readers can’t see it before an admin has accepted it.`);
export const reportMail = (env, to, { title, pen, reason, note }) => adminMail(env, to, `${title} was reported`, "A reader reported a manga", `“${title}” by ${pen} was reported: ${reason}.`, note);

/** Tells the first admin on the list that an author is waiting. */
export function requestMail(env, to, { pen, link, about }) {
  const words = ADMIN_WORDS, home = `${SITE}/admin/`, title = "An author asks to publish", text = `${pen} would like to publish on Runiyomi.`;
  const body = paragraph(safe(text)) + box(quiet("About the manga", "margin-bottom:6px;font-size:13px") + paragraph(lines(about)) + quiet(safe(link), "word-break:break-all"), "padding:16px 20px") + button(home, words.account);
  return send(env, to, `${pen} asks to publish on Runiyomi`, `${title}\n\n${text}\n\n${about}\n\n${link}\n\n${home}${foot(words)}`, letter("en", words, { title, first: safe(text), body }));
}

/** Tells someone that a super admin made them an admin. */
export function invitationMail(env, to, by) {
  const words = { ...ADMIN_WORDS, why: "You get this email because an admin of Runiyomi entered this address." }, home = `${SITE}/admin/`;
  const title = "You’re now an admin", text = `${by} added you as an admin of Runiyomi, the free manga reader for Android.`;
  const can = ["Read the requests of authors who want to publish", "Accept or decline them, or ask them something", "Shut out an author who breaks the rules"];
  const how = "To sign in, open the admin page and enter this email address. You get a code by email each time, so there is no password. In the app, from version 0.18.0: open More, then Account, and choose Admin at the bottom.";
  const seen = "What you do here is recorded, and Runiyomi’s team can see it.";
  const not = "You don’t know what this is about? Then you can ignore this email.";
  const body = paragraph(safe(text)) + box(quiet("What you can do", "margin-bottom:6px;font-size:13px") + can.map((one) => paragraph(`• ${one}`, "margin-bottom:4px")).join(""), "padding:16px 20px")
    + paragraph(`${how} ${seen}`, "margin-bottom:22px") + button(home, words.account) + quiet(not, "margin-top:22px");
  return send(env, to, "You’ve been added as a Runiyomi admin", `${title}\n\n${text}\n\n${can.map((one) => `- ${one}`).join("\n")}\n\n${how} ${seen}\n${home}\n\n${not}${foot(words)}`, letter("en", words, { title, first: safe(text), body }));
}
