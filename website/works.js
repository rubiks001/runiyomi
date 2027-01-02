// What an author publishes: their manga, its chapters, and sending a new one. Pages are made smaller here, in the browser, before they're sent.
import { busy, call, lang, Refused, say, tell } from "./door.js";
import { make } from "./make.js";
import { showPages } from "./pages.js";
import { cube, words as page } from "./plain.js";
import { shrink } from "./shrink.js";
import { inOrder, isPicture, unzip } from "./zip.js";

const words = page.works, holder = document.getElementById("works");
/** How a page is made, and how it's made when the chapter is too large that way. */
const SIZES = [{ widest: 1440, quality: 0.85 }, { widest: 1080, quality: 0.7 }], AT_ONCE = 3, TRIES = 4;
const plain = new Intl.NumberFormat(lang, { useGrouping: false, maximumFractionDigits: 2, numberingSystem: "latn" }), megabytes = new Intl.NumberFormat(lang, { style: "unit", unit: "megabyte", maximumFractionDigits: 1, numberingSystem: "latn" });
const size = (bytes) => megabytes.format(bytes / 1e6), languages = new Intl.DisplayNames(lang, { type: "language" });
const named = (code) => { const name = languages.of(code); return name.charAt(0).toLocaleUpperCase(lang) + name.slice(1); };

const WRONG = { number: "e_wrong", closed: "closed", out: "out" };
const why = (error) => (error.message === "picture" ? say(words.e_picture, { name: error.of ?? "" }) : words[WRONG[error.message] ?? `e_${error.message}`]);
const act = (work) => busy(work, why);
const button = (text, onclick, kind = "plainly") => make("button", { type: "button", className: `button ${kind}`, text, onclick });
const field = (text, input, hint) => make("label", {}, text, ...(hint ? [make("small", { text: hint })] : []), input);
const choice = (name, options, value) => { const list = make("select", { name }, ...options.map(([id, text]) => make("option", { value: id, text }))); list.value = value; return list; };
const tick = (name, text, checked, hint) => make("label", { className: "tick" }, make("input", { type: "checkbox", name, checked }), make("span", {}, text, ...(hint ? [make("small", { text: hint })] : [])));
const refuse = (reason, more) => Object.assign(new Refused(reason), more);

/** What the server knows, and which manga is open: a number, "new" or nothing. */
let all, at;
async function load() { all = await call("GET", `/api/author/works?lang=${lang}`); }

/** @return whether there is anything to show. Without it the page says that uploading isn't open yet. */
export async function works() {
  await load();
  holder.hidden = !all.open && !all.series.length && !all.gone.length;
  if (!holder.hidden) draw();
  return !holder.hidden;
}

function go(to) { at = to; tell(); draw(); holder.scrollIntoView({ block: "start" }); }
async function again(text) { await load(); draw(); if (text) { tell(text); cube.hop(); } }

function draw() {
  const open = all.series.find((one) => one.id === at);
  if (at !== "new" && !open) at = null;
  holder.replaceChildren(...(at === "new" ? adding() : open ? inside(open) : overview()));
}

// ---- All manga ----

const covers = new Map();
function cover(one) {
  const picture = make("img", { className: "jacket", alt: "" }), key = `${one.id} ${one.cover}`;
  if (one.cover) {
    if (!covers.has(key)) covers.set(key, call("GET", `/api/author/cover?series=${one.id}`).then((file) => URL.createObjectURL(file)));
    covers.get(key).then((url) => { picture.src = url; }, () => covers.delete(key));
  }
  return picture;
}
const facts = (one) => [named(one.lang), words[one.status], one.adult && "18+"].filter(Boolean).join(" · ");
const room = () => make("div", { className: "room" }, make("span", { text: say(words.used, { used: size(all.used), most: size(all.most) }) }), make("progress", { max: all.most, value: all.used, ariaLabel: say(words.used, { used: size(all.used), most: size(all.most) }) }));

function overview() {
  const list = make("ul", { className: "mangas" }, ...all.series.map((one) => make("li", {}, make("button", { type: "button", onclick: () => go(one.id) }, cover(one),
    make("span", {}, make("strong", { text: one.title }), make("small", { text: facts(one) }), make("small", { text: `${words.chapters}: ${plain.format(one.chapters.length)} · ${say(words.readers, { n: plain.format(one.chapters.reduce((sum, { reads }) => sum + reads, 0)) })}` }), ...(one.state === "out" ? [make("em", { className: "state is-no", text: words.state_no })] : []))))));
  return [
    make("h2", { text: words.title }), ...(all.open ? [] : [make("p", { className: "hint", text: words.closed })]),
    ...(all.series.length ? [list] : [make("p", { className: "hint", text: words.none })]),
    ...(all.open ? [make("p", { className: "actions" }, button(words.new, () => go("new"), ""))] : []), room(), ...bin(),
  ];
}
const day = (at) => new Intl.DateTimeFormat(lang === "en" ? "en-GB" : lang, { dateStyle: "long" }).format(at);
/** What was deleted, for as long as it can come back. */
const bin = () => (all.gone.length ? [make("section", { className: "bin" }, make("h3", { text: words.bin }), make("p", { className: "hint", text: words.bin_hint }),
  make("ul", { className: "chapters" }, ...all.gone.map(({ kind, id, until, ...one }) => make("li", {}, make("div", {}, make("strong", { text: kind === "series" ? one.title : `${one.title} · ${title(one)}` }), make("small", { text: say(words.bin_until, { date: day(until) }) })),
    make("p", { className: "actions" }, button(words.bin_back, () => act(async () => { await call("POST", "/api/author/back", { kind, id }); await again(words.bin_done); })))))))] : []);
const drop = async (path) => { const answer = await call("DELETE", path); return answer?.until ? say(words.deleted, { date: day(answer.until) }) : words.deleted_now; };
const back = () => make("button", { type: "button", className: "quiet return", text: words.back, onclick: () => go(null) });

// ---- What a manga is about ----

/** The form for a new manga, or to change one. */
function details(one, done) {
  const genres = make("fieldset", { className: "chips" }, make("legend", {}, words.genres, make("small", { text: words.genres_hint })),
    ...all.genres.map(({ id, name }) => make("label", {}, make("input", { type: "checkbox", name: "genre", value: id, checked: one?.genres.includes(id) ?? false }), make("span", { text: name }))));
  genres.onchange = () => { const marked = genres.querySelectorAll(":checked").length; for (const box of genres.querySelectorAll("input")) box.disabled = marked >= 6 && !box.checked; };
  const picture = make("input", { type: "file", name: "cover", accept: "image/*" }), preview = one ? cover(one) : make("img", { className: "jacket", alt: "" });
  picture.onchange = () => { if (picture.files[0]) preview.src = URL.createObjectURL(picture.files[0]); };
  const form = make("form", { noValidate: true, className: "details" },
    field(words.name, make("input", { name: "title", maxLength: 100, value: one?.title ?? "", dir: "auto" })), field(words.about, make("textarea", { name: "about", rows: 5, maxLength: 2000, value: one?.about ?? "", dir: "auto" })),
    make("div", { className: "two" }, field(words.language, choice("lang", all.langs.map((code) => [code, named(code)]).sort((a, b) => a[1].localeCompare(b[1], lang)), one?.lang ?? lang)),
      field(words.status, choice("status", ["ongoing", "complete", "paused"].map((id) => [id, words[id]]), one?.status ?? "ongoing"))),
    field(words.direction, choice("direction", ["rtl", "ltr", "strip"].map((id) => [id, words[id]]), one?.direction ?? "rtl")), genres,
    make("div", { className: "fronted" }, preview, field(one?.cover ? words.cover_change : words.cover, picture, words.cover_hint)),
    ...(all.adult || one?.adult ? [tick("adult", words.adult, one?.adult ?? false, words.adult_hint)] : []), tick("ai", words.ai, one?.ai ?? false),
    make("button", { className: "button", text: one ? words.save : words.create }));
  genres.onchange();
  if (one?.adult) form.elements.adult.disabled = true;
  form.onsubmit = (event) => {
    event.preventDefault();
    const { title, about, lang: written, status, direction, adult, ai } = form.elements;
    act(async () => {
      if (!title.value.trim() || !about.value.trim()) throw refuse("wrong");
      if (!picture.files[0] && !one?.cover) throw refuse("cover");
      const front = picture.files[0] && await shrink(picture.files[0], { widest: 800, whole: true }).catch(() => { throw refuse("picture", { of: picture.files[0].name }); });
      const sent = { title: title.value, about: about.value, lang: written.value, status: status.value, direction: direction.value, genres: [...genres.querySelectorAll(":checked")].map((box) => box.value), adult: adult?.checked ?? false, ai: ai.checked };
      const { id } = one ? (await call("PUT", "/api/author/series", { ...sent, id: one.id }), one) : await call("POST", "/api/author/series", sent);
      // From here on it's there, also when its cover doesn't arrive.
      at = id;
      try { if (front) await call("PUT", `/api/author/cover?series=${id}`, front[0]); } finally { await load(); }
      draw();
      done();
    });
  };
  return form;
}
const adding = () => [back(), make("h2", { text: words.new }), details(null, () => { tell(); cube.hop(); holder.scrollIntoView({ block: "start" }); })];

// ---- One manga ----

function inside(one) {
  const sure = (text, work) => { const box = make("div", { className: "sure", role: "alertdialog" }, make("p", { text }), make("p", { className: "actions" }, button(words.delete, work, "danger"), make("button", { type: "button", className: "quiet", text: words.cancel, onclick: () => box.remove() }))); return box; };
  const fixed = one.state === "out", chapters = one.chapters.map((chapter) => row(one, chapter, sure)), remove = button(`${words.delete}: ${one.title}`, () => { remove.parentNode.after(sure(say(words.sure_series, { title: one.title }), () => act(async () => { const text = await drop(`/api/author/series?id=${one.id}`); at = null; await again(text); }))); });
  return [
    back(), make("div", { className: "fronted" }, cover(one), make("div", {}, make("h2", { text: one.title }), make("p", { className: "hint", text: facts(one) }))),
    ...(fixed ? [make("p", { text: words.out }), ...(one.note ? [make("blockquote", {}, make("strong", { text: page.note }), make("span", { text: one.note }))] : [])] : []),
    make("h3", { text: words.chapters }), ...(chapters.length ? [make("ul", { className: "chapters" }, ...chapters)] : [make("p", { className: "hint", text: `${words.no_chapters} ${words.first}` })]),
    ...(all.open && !fixed ? [make("details", { open: !chapters.length }, make("summary", { text: words.add }), sending(one)), make("details", {}, make("summary", { text: words.edit }), details(one, () => tell(words.saved)))] : []),
    make("p", { className: "actions" }, remove),
  ];
}

const title = ({ number, name }) => [plain.format(number), name].filter(Boolean).join(": ");
function row(one, chapter, sure) {
  const line = make("li", {}), { id, number, name, state, note, pages } = chapter;
  const change = () => {
    const at = make("input", { name: "number", type: "number", min: 0, step: "any", value: number, dir: "ltr" }), called = make("input", { name: "name", maxLength: 80, value: name, dir: "auto" });
    line.querySelector("form")?.remove();
    line.append(make("form", { noValidate: true, onsubmit: (event) => { event.preventDefault(); act(async () => { await call("PUT", "/api/author/chapter", { id, number: at.value === "" ? null : at.valueAsNumber, name: called.value }); await again(words.saved); }); } },
      make("div", { className: "two" }, field(words.number, at), field(words.chapter_name, called)), make("button", { className: "button", text: words.save })));
  };
  const link = (text, onclick) => make("button", { type: "button", className: "quiet", text, onclick });
  line.append(make("div", {}, make("strong", { text: title(chapter) }), make("em", { className: `state is-${state}`, text: words[`state_${state}`] }), make("small", { text: `${say(words.pages, { n: plain.format(pages) })} · ${size(chapter.size)}${chapter.opened ? ` · ${say(words.readers, { n: plain.format(chapter.reads) })}` : ""}` })),
    ...(note ? [make("blockquote", {}, make("strong", { text: page.note }), make("span", { text: note }))] : []),
    make("p", { className: "does" }, ...(state === "up" ? [] : [link(words.view, () => showPages(`${one.title} · ${title(chapter)}`, pages, async (n) => URL.createObjectURL(await call("GET", `/api/author/page?chapter=${id}&n=${n}`)), { close: page.close, direction: one.direction }))]),
      ...(all.open && state !== "up" ? [link(words.change, change)] : []),
      link(words.delete, () => { line.querySelector(".sure")?.remove(); line.append(sure(say(state === "up" ? words.sure_up : words.sure_chapter, { number: plain.format(number) }), () => act(async () => { await again(await drop(`/api/author/chapter?id=${id}`)); }))); })));
  return line;
}

// ---- Sending a chapter ----

/** The pictures that someone chose, in order. One CBZ or ZIP counts as all the pictures in it. */
async function chosen(files) {
  const pictures = files.filter((file) => isPicture(file.name) || file.type.startsWith("image/"));
  if (pictures.length) return pictures.sort((a, b) => inOrder(a.name, b.name)).map((file) => ({ name: file.name, open: async () => file }));
  if (files.length !== 1) throw refuse("zip");
  return unzip(files[0]).catch(() => { throw refuse("zip"); });
}

/** Every page, small enough. In a second round all of them get smaller, if they don't fit otherwise. */
async function prepare(files, tellHow) {
  const { limits } = all;
  if (files.length > limits.pages) throw refuse("pages");
  for (const how of SIZES) {
    const made = [];
    for (const [n, file] of files.entries()) {
      tellHow(n, files.length);
      const data = await file.open().catch(() => { throw refuse("zip"); });
      made.push(...await shrink(data, how).catch(() => { throw refuse("picture", { of: file.name }); }));
      if (made.length > limits.pages) throw refuse("pages");
    }
    if (made.every((one) => one.size <= limits.page) && weight(made) <= limits.chapter) return made;
  }
  throw refuse("large");
}
const weight = (pages) => pages.reduce((sum, one) => sum + one.size, 0), pause = (ms) => new Promise((done) => { setTimeout(done, ms); });

/** Sends one page, and tries again when the connection is bad. What the server refuses stays refused. */
async function put(path, data) {
  for (let n = 1; ; n++) {
    try { return await call("PUT", path, data); } catch (error) {
      if (error instanceof Refused && !["broken", "quick"].includes(error.message)) throw error;
      if (n === TRIES) throw refuse("stopped");
      await pause(1500 * n ** 2);
    }
  }
}

const leaving = (event) => event.preventDefault();

function sending(one) {
  // One that was cut off is most likely sent again
  const next = Math.floor(Math.max(0, ...one.chapters.filter(({ state }) => state !== "up").map(({ number }) => number))) + 1;
  const number = make("input", { name: "number", type: "number", min: 0, step: "any", value: next, dir: "ltr" }), name = make("input", { name: "name", maxLength: 80, dir: "auto" }), files = make("input", { type: "file", multiple: true, accept: "image/*,.cbz,.zip,application/zip,application/vnd.comicbook+zip" });
  const status = make("p", { className: "hint", role: "status" }), bar = make("progress", { hidden: true }), sheets = make("ol", { className: "ready" }), send = make("button", { className: "button", text: words.send, disabled: true });
  /** The chapter on the server while it's being sent, and which pages are there. It can go on from there after a bad connection. */
  let pages = [], begun = null, urls = [];
  const step = (text, done, most) => { status.textContent = text; bar.hidden = !most; if (most) { bar.max = most; bar.value = done; } };
  const show = () => {
    for (const url of urls) URL.revokeObjectURL(url);
    urls = pages.map((one) => URL.createObjectURL(one));
    sheets.replaceChildren(...pages.map((one, n) => make("li", {}, make("img", { src: urls[n], alt: plain.format(n + 1), loading: "lazy" }), make("button", { type: "button", className: "quiet", text: "×", ariaLabel: `${words.delete}: ${n + 1}`, onclick: () => { pages = pages.filter((other) => other !== one); drop(); show(); } }))));
    step(pages.length ? `${say(words.pages, { n: plain.format(pages.length) })} · ${size(weight(pages))}` : "");
    send.disabled = !pages.length;
    send.textContent = words.send;
  };
  /** Something else is going to be sent, so what is there already is of no use. */
  const drop = () => { const old = begun; begun = null; if (old) call("DELETE", `/api/author/chapter?id=${old.id}`).catch(() => {}); };
  files.onchange = () => act(async () => {
    if (!files.files.length) return;
    drop();
    pages = [];
    show();
    try { pages = await prepare(await chosen([...files.files]), (n, count) => step(say(words.preparing, { n: plain.format(n + 1), all: plain.format(count) }), n, count)); } finally { files.value = ""; show(); }
  });
  number.onchange = name.onchange = drop;
  const form = make("form", { noValidate: true }, make("div", { className: "two" }, field(words.number, number), field(words.chapter_name, name)), make("label", { className: "pick" }, make("span", { text: words.files }), make("small", { text: words.files_hint }), make("span", { className: "button plainly", text: words.choose }), files), sheets, status, bar, send);
  form.onsubmit = (event) => {
    event.preventDefault();
    act(async () => {
      if (!pages.length || number.value === "") throw refuse("wrong");
      if (!one.cover) throw refuse("cover");
      addEventListener("beforeunload", leaving);
      try {
        if (!begun) {
          // One that was broken off earlier makes room for this one.
          const left = one.chapters.find((chapter) => chapter.state === "up" && chapter.number === number.valueAsNumber);
          if (left) await call("DELETE", `/api/author/chapter?id=${left.id}`);
          const { id } = await call("POST", "/api/author/chapter", { series: one.id, number: number.valueAsNumber, name: name.value, sizes: pages.map((data) => data.size) });
          begun = { id, left: pages.map((data, n) => ({ n: n + 1, data })) };
        }
        const { id, left } = begun, tellHow = () => step(`${say(words.sending, { n: plain.format(Math.min(pages.length, pages.length - left.length + 1)), all: plain.format(pages.length) })} ${words.keep_open}`, pages.length - left.length, pages.length);
        tellHow();
        const worker = async () => {
          for (let next; (next = left.find((page) => !page.busy));) {
            next.busy = true;
            try { await put(`/api/author/page?chapter=${id}&n=${next.n}`, next.data); } catch (error) { next.busy = false; throw error; }
            left.splice(left.indexOf(next), 1);
            tellHow();
          }
        };
        const done = await Promise.allSettled(Array.from({ length: AT_ONCE }, worker)), failed = done.find((one) => one.reason);
        if (failed) throw failed.reason;
        const { state } = await call("POST", "/api/author/done", { id }).catch((error) => { throw error instanceof Refused ? error : refuse("stopped"); });
        begun = null;
        await again(say(state === "open" ? words.sent_open : words.sent_waiting, { number: plain.format(number.valueAsNumber) }));
      } catch (error) {
        if (["missing", "changed", "unknown"].includes(error.message)) { begun = null; error.message = "stopped"; }
        show();
        if (begun) send.textContent = words.retry;
        throw error;
      } finally { removeEventListener("beforeunload", leaving); }
    });
  };
  return form;
}
