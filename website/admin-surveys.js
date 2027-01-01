// Questions that the app asks once: writing them, and what people answered.
import { bars, columns, counts } from "./admin-charts.js";
import { button, busy, call, choice, date, done, make, number, paper, print, save } from "./admin-kit.js";
import { csv, steps } from "./report.js";
import { READY } from "./survey-words.js";

const LANGUAGES = ["ar", "de", "es", "fr", "id", "ja", "ko", "pt", "ru", "zh"], languages = new Intl.DisplayNames("en", { type: "language" });
const KINDS = [["choice", "One of several answers"], ["cubes", "1 to 5 cubes"]];
const later = (day, days) => new Date(Date.parse(day) + days * 86400_000).toISOString().slice(0, 10);
const lines = (text) => text.split("\n").map((one) => one.trim()).filter(Boolean);
const field = (label, input, hint) => make("label", {}, label, ...(hint ? [make("small", { text: hint })] : []), input);

/** One language of a survey: the question, and the answers below each other. */
function wording(lang, { question = "", answers = [] } = {}, locked) {
  const title = make("input", { type: "text", value: question, maxLength: 200, disabled: locked, lang, dir: "auto" }), list = make("textarea", { rows: 5, value: answers.join("\n"), disabled: locked, lang, dir: "auto" });
  const answerField = field("Answers", list, "One on each line, 2 to 6 of them");
  return { lang, title, list, parts: [field("Question", title), answerField], kind: (kind) => { answerField.hidden = kind === "cubes"; }, read: () => ({ question: title.value.trim(), answers: lines(list.value) }) };
}

/** @param old the survey to change, or nothing for a new one. Once it has started, only its last day can change. */
function form(today, old, close, again) {
  const locked = Boolean(old && old.starts <= today), box = make("form", { className: "survey stack", noValidate: true });
  let words = old?.words ?? {}, kind = old?.kind ?? "choice", all = [];
  const from = make("input", { type: "date", value: old?.starts ?? today, min: locked ? "" : today, disabled: locked }), to = make("input", { type: "date", value: old?.ends ?? later(today, 14), min: today });
  const draw = () => {
    all = ["en", ...LANGUAGES].map((lang) => wording(lang, words[lang], locked));
    const [english, ...others] = all, filled = others.filter(({ title }) => title.value).length;
    for (const one of all) one.kind(kind);
    const kinds = choice("Kind", KINDS, kind, (value) => { kind = value; for (const one of all) one.kind(kind); });
    kinds.querySelector("select").disabled = locked;
    box.replaceChildren(make("h3", { text: old ? "Change the survey" : "New survey" }),
      ...(old ? [] : [choice("Start from", [["", "My own question"], ...READY.map(({ name }, i) => [String(i), name])], "", (i) => { const ready = READY[i]; words = ready?.words ?? {}; kind = ready?.kind ?? "choice"; draw(); box.querySelector("select").value = i; })]),
      kinds, ...english.parts,
      make("details", {}, make("summary", { text: `Other languages (${filled} of ${others.length} filled in)` }), make("p", { className: "hint", text: "People see English where a language is empty." }),
        ...others.map((one) => make("fieldset", {}, make("legend", { text: languages.of(one.lang) }), ...one.parts))),
      make("div", { className: "filters" }, field("First day", from), field("Last day", to)),
      ...(locked ? [make("p", { className: "hint", text: "This survey has started, so only its last day can change. Otherwise the answers wouldn’t fit the question any more." })] : []),
      make("p", { className: "actions" }, make("button", { className: "button", text: old ? "Save the change" : "Save the survey" }), button("Cancel", close)));
  };
  box.onsubmit = (event) => {
    event.preventDefault();
    busy(async () => {
      const now = Object.fromEntries(all.map((one) => [one.lang, one.read()]).filter(([lang, { question, answers }]) => lang === "en" || question || (kind === "choice" && answers.length)).map(([lang, { question, answers }]) => [lang, kind === "cubes" ? { question } : { question, answers }]));
      // Says which language it is about, as most of them are folded away.
      const wrong = Object.entries(now).find(([, one]) => !one.question || (kind === "choice" && (one.answers.length < 2 || one.answers.length > 6 || one.answers.length !== now.en.answers.length || one.answers.some((text) => text.length > 80))));
      if (wrong) {
        const one = all.find(({ lang }) => lang === wrong[0]), folded = one.title.closest("details");
        if (folded) folded.open = true;
        (wrong[1].question ? one.list : one.title).focus();
        throw new Error(wrong[0] === "en" ? "survey" : "survey-language");
      }
      await call("POST", "/api/admin/survey", { ...(old && { id: old.id }), kind, words: now, starts: from.value, ends: to.value });
      await again();
      done(old ? "The change is saved." : from.value <= today ? "The survey is open. The app asks it from now on." : `The survey starts on ${date(from.value)}.`);
    });
  };
  draw();
  return box;
}

const state = (one, today) => (one.stopped !== null ? `Ended early on ${date(new Date(one.stopped).toISOString().slice(0, 10))}` : one.ends < today ? "Ended" : one.open ? "Open now" : "Not started yet");
/** The answers of cubes are how many there were. */
const answers = (one) => (one.kind === "cubes" ? one.results.answers.map((n, i) => [`${i + 1} ${i ? "cubes" : "cube"}`, n]) : one.words.en.answers.map((text, i) => [text, one.results.answers[i]]));

function card(one, today, change, again) {
  const { results: { n, average, days, languages: spoken } } = one, question = one.words.en.question, share = (part) => (n ? ` (${Math.round((part / n) * 100)}%)` : "");
  const row = make("p", { className: "actions" }), act = (path, said) => () => busy(async () => { await call("POST", `/api/admin/survey/${path}`, { id: one.id }); await again(); done(said); });
  // Asks once more before something can't be undone.
  const sure = (text, yes, work) => button(text, () => { const no = button("Cancel", () => row.replaceChildren(...first)); row.replaceChildren(button(yes, work, "danger"), no); no.focus(); });
  const first = [...(one.stopped === null && one.ends >= today ? [button("Change", change)] : []),
    one.open ? sure("End now", "Yes, end it now", act("end", "The survey has ended. Its answers stay here.")) : sure("Remove", n ? `Yes, remove it with ${number(n)} ${n === 1 ? "answer" : "answers"}` : "Yes, remove it", act("remove", "The survey is removed."))];
  row.append(...first);
  const last = one.stopped === null ? one.ends : new Date(one.stopped).toISOString().slice(0, 10), until = last < today ? last : today;
  return make("article", { className: "author" }, make("h3", { text: question }),
    make("p", { className: "hint", text: `${state(one, today)} · ${date(one.starts)} to ${date(one.ends)} · in ${Object.keys(one.words).length} of ${LANGUAGES.length + 1} languages · by ${one.by}` }),
    ...(one.starts > today ? [] : [bars(`${number(n)} ${n === 1 ? "answer" : "answers"}${average === null ? "" : `, ${average.toFixed(1)} of 5 on average`}`, answers(one).map(([label, part]) => [label, n ? part / n : 0, `${number(part)}${share(part)}`]))]),
    ...(n ? [make("details", {}, make("summary", { text: "More about the answers" }), columns("Answers over time", steps(days, { from: one.starts, to: until, by: Date.parse(until) - Date.parse(one.starts) > 92 * 86400_000 ? "month" : "day" }), "answers"),
      counts("Language of the app", spoken.map(({ lang, n: part }) => [lang, part]), (lang) => (lang ? languages.of(lang) : "Another one")))] : []), row);
}

export async function surveys({ again }) {
  const { today, surveys: all } = await call("GET", "/api/admin/surveys"), writing = make("div"), fresh = button("New survey", () => write(null), "");
  const close = () => { writing.replaceChildren(); fresh.hidden = false; };
  const write = (old) => { fresh.hidden = true; writing.replaceChildren(form(today, old, close, again)); writing.scrollIntoView({ block: "start" }); writing.querySelector("select:enabled, input:enabled").focus({ preventScroll: true }); };
  const file = `runiyomi-surveys-${today}`;
  const table = () => csv([["Question", "First day", "Last day", "State", "Answer", "Number"], ...all.flatMap((one) => answers(one).map(([label, n]) => [one.words.en.question, one.starts, one.ends, state(one, today), label, n]))]);
  return [
    paper("Surveys", `${all.length} ${all.length === 1 ? "survey" : "surveys"}`),
    make("p", { className: "hint", text: "The app asks each question once on each phone. People can skip it, and nobody can see who answered. This works from version 0.17.0 of the app." }),
    make("div", { className: "exports" }, fresh, ...(all.length ? [button("Save as PDF", () => print(file)), button("Save as table (CSV)", () => save(`${file}.csv`, table()))] : [])),
    writing,
    make("div", { className: "stack" }, ...(all.length ? all.map((one) => card(one, today, () => write(one), again)) : [make("p", { className: "hint", text: "There are no surveys yet. Start with a ready-made question, they are in all 11 languages." })])),
  ];
}
