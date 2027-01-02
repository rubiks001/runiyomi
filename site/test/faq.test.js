// The search on the page with questions and answers, with its real texts.
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { test } from "node:test";
import { finder } from "../../website/faq-find.js";

const read = (file) => JSON.parse(read.text(file));
read.text = (file) => readFileSync(new URL(`../${file}`, import.meta.url), "utf8");
const order = read("faq/order.json"), english = read("faq/en.json");
const LANGUAGES = ["en", "es", "pt", "fr", "de", "id", "ru", "ar", "ja", "ko", "zh"];

const FOLDERS = { en: ["base"], pt: ["pt-rBR", "pt"], id: ["in"], zh: ["zh-rCN"] };
/** The names of the buttons in the app. */
const names = (lang) => {
  // What the app has in no other language is English in the app too.
  const files = [...FOLDERS[lang] ?? [lang], "base"].map((folder) => read.text(`../android/i18n/src/commonMain/moko-resources/${folder}/strings.xml`));
  return (_, name) => files.map((xml) => new RegExp(`<string name="${order.names[name]}"[^>]*>([^]*?)</string>`).exec(xml)?.[1]).find(Boolean)?.replace(/\\(["'])/g, (_, mark) => mark === "'" ? "’" : mark).replace(/&amp;/g, "&") ?? assert.fail(`The app has no ${name}`);
};

/** As build.py puts them on the page. */
const items = (lang) => {
  const texts = read(`faq/${lang}.json`), pair = (one, from, id) => order.home.includes(id) ? [...read(`words/${one}.json`).questions[order.home.indexOf(id)], from.more[id]] : from[id];
  return order.groups.flatMap(([, ids]) => ids).map((id) => {
    const [q, a, k] = pair(lang, texts, id), other = pair("en", english, id);
    return { id, q, a: a.replace(/\{(\w+)\}/g, names(lang)), k: lang === "en" ? k : `${k} ${other[0]} ${other[2]}` };
  });
};
const all = Object.fromEntries(LANGUAGES.map((lang) => [lang, finder(items(lang), lang)]));
/** What someone types, and what must be among the first three. */
const found = (lang, asked) => {
  for (const [text, id] of Object.entries(asked)) {
    const ids = all[lang](text);
    assert.ok(ids.slice(0, 3).includes(id), `${lang}: “${text}” gives ${ids.slice(0, 5)}, not ${id}`);
  }
};

test("One word is enough", () => found("en", {
  backup: "backup", language: "languages", dark: "dark", subtitles: "subtitles", categories: "categories", location: "folder", crash: "crash",
  donate: "donate", fingerprint: "lock", incognito: "incognito", cbz: "cbz", messages: "messages", notification: "late", spam: "code", virus: "warning", iphone: "phones",
}));

test("Whole questions work, whatever small words are in them", () => found("en", {
  "how do I change the folder where things are saved": "folder", "where are my downloads?": "where", "how can i turn off the messages": "messages",
  "my library is empty": "empty", "i want to read from right to left": "direction", "the app keeps crashing": "crash", "move to a new phone": "newphone",
  "translate manga to spanish": "translate", "add my own api key": "aikey", "how do i delete my account": "delete", "watch videos on my phone": "videos",
}));

test("Beginnings of words, other endings and typing mistakes are fine", () => found("en", {
  backu: "backup", downlod: "download", categorys: "categories", translatoin: "translate", downloading: "download", subtitels: "subtitles", "extention store": "stores", LAYOUTS: "layout",
}));

test("Every language finds its own words, with or without accents", () => {
  found("de", { sicherung: "backup", "bibliothek leer": "empty", "sprache ändern": "languages", "sprache andern": "languages", nachrichten: "messages", leserichtung: "direction", papierkorb: "trash" });
  found("es", { "copia de seguridad": "backup", "modo oscuro": "dark", subtitulos: "subtitles", "¿cómo descargo?": "download", mensajes: "messages" });
  found("fr", { sauvegarde: "backup", "mode sombre": "dark", "sous-titres": "subtitles", telecharger: "download", messages: "messages" });
  found("pt", { backup: "backup", legendas: "subtitles", "modo escuro": "dark", mensagens: "messages" });
  found("id", { cadangan: "backup", "mode gelap": "dark", unduh: "download", pesan: "messages" });
  found("ru", { "резервная копия": "backup", "тёмная тема": "dark", "темная тема": "dark", скачать: "download", сообщения: "messages" });
  found("ar", { "نسخة احتياطية": "backup", "الوضع الداكن": "dark", اللغة: "languages", الرسائل: "messages" });
  found("ja", { バックアップ: "backup", ダークモード: "dark", "漫画を削除したい": "remove", 字幕: "subtitles", お知らせ: "messages", "新しい端末に移したい": "newphone" });
  found("ko", { 백업: "backup", "다크 모드": "dark", 자막을: "subtitles", "언어 변경": "languages", 메시지: "messages" });
  found("zh", { 备份: "backup", 深色模式: "dark", 字幕: "subtitles", 怎么更改语言: "languages", 关闭消息: "messages", 扩展商店: "stores" });
});

test("English words work in every language", () => LANGUAGES.forEach((lang) => found(lang, { backup: "backup", subtitles: "subtitles" })));

test("Nothing is found for what isn't there, and nothing is asked for an empty box", () => {
  for (const lang of LANGUAGES) for (const text of ["", "  ", "?!", "qxzvwk"]) assert.deepEqual(all[lang](text), [], `${lang} ${text}`);
});

test("Few words give few answers", () => {
  assert.ok(all.en("subtitles").length <= 4);
  for (const text of ["how do i", "app", "the"]) assert.ok(all.en(text).length <= 12, text);
});

const page = (lang) => read.text(`../website/${lang === "en" ? "" : `${lang}/`}faq/index.html`);
const text = (html) => html.replace(/<[^>]+>/g, "").replace(/&lt;/g, "<").replace(/&gt;/g, ">").replace(/&quot;/g, '"').replace(/&amp;/g, "&").trim();

test("The pages have every question, in every language, with the names of the app", () => {
  for (const lang of LANGUAGES) {
    const html = page(lang), { k } = JSON.parse(/id="words">([^]*?)<\/script>/.exec(html)[1]);
    const there = Object.fromEntries([...html.matchAll(/<details class="ask" id="(\w+)"[^>]*>[^]*?<h3>([^]*?)<\/h3>[^]*?<p>([^]*?)<\/p>/g)].map(([, id, q, a]) => [id, [text(q), text(a)]]));
    const wanted = items(lang);
    assert.deepEqual(Object.keys(there), wanted.map(({ id }) => id));
    for (const one of wanted) {
      assert.equal(there[one.id][0], one.q);
      assert.equal(there[one.id][1].replaceAll("←", "→").replace(/\s/g, ""), one.a.replaceAll("←", "→").replace(/\s/g, ""), `${lang}: ${one.id}`);
      assert.equal(k[one.id], one.k);
    }
    assert.doesNotMatch(html, /<p>[^<]*\{\w+\}/);
  }
});

test("A question leads on to the page it is about", () => {
  for (const lang of LANGUAGES) {
    const home = lang === "en" ? "/" : `/${lang}/`;
    for (const [id, to] of Object.entries(order.links)) assert.match(page(lang), new RegExp(`id="${id}"[^]*?href="${to.startsWith("https:") ? to : home + to}"[^]*?</details>`), `${lang}: ${id}`);
  }
});

test("The home page has a few of the questions and leads to all of them", () => {
  for (const lang of LANGUAGES) {
    const home = lang === "en" ? "/" : `/${lang}/`, html = read.text(`../website${home}index.html`);
    assert.equal([...html.matchAll(/class="ask"/g)].length, order.first.length);
    assert.match(html, new RegExp(`<a class="button[^"]*" href="${home}faq/"`));
  }
});
