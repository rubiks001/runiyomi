// Finds the questions that fit what someone typed, in any language: whole words, their beginnings, other endings and small typing mistakes.

/** The same letters however they were typed. Japanese keeps its two small strokes, as they make another letter. */
export const plain = (text) => text.toLowerCase().normalize("NFKD").replace(/(?![\u3099\u309a])\p{M}/gu, "").replace(/ـ/g, "").replace(/ة/g, "ه").replace(/ى/g, "ي").normalize("NFC");

// Japanese and Chinese have no spaces between words.
const TOGETHER = /[\p{Script=Han}\p{Script=Hiragana}\p{Script=Katakana}]/u;
const SYLLABLES = /\p{Script=Hangul}/u;

/** Cuts a text into words. */
const cutter = (lang) => {
  const segmenter = globalThis.Intl?.Segmenter && new Intl.Segmenter(lang, { granularity: "word" });
  return (text) => plain(text).split(/[^\p{L}\p{N}\u3099\u309a]+/u).filter(Boolean)
    .flatMap((word) => segmenter && TOGETHER.test(word) ? [...segmenter.segment(word)].filter((part) => part.isWordLike).map((part) => part.segment) : [word]);
};

/** Whether one word becomes the other with one change, or two for a long word: a letter that is wrong, missing, too much or swapped. */
const near = (a, b) => {
  const most = Math.min(a.length, b.length) >= 8 ? 2 : 1;
  if (Math.abs(a.length - b.length) > most) return false;
  let before = [], row = Array.from({ length: b.length + 1 }, (_, i) => i);
  for (let i = 1; i <= a.length; i++) {
    const next = [i];
    for (let j = 1; j <= b.length; j++) {
      next[j] = Math.min(row[j] + 1, next[j - 1] + 1, row[j - 1] + (a[i - 1] !== b[j - 1]));
      if (i > 1 && j > 1 && a[i - 1] === b[j - 2] && a[i - 2] === b[j - 1]) next[j] = Math.min(next[j], before[j - 2] + 1);
    }
    [before, row] = [row, next];
  }
  return row[b.length] <= most;
};

/** How well a word that was typed fits one on the page, from 0 to 1. */
const fit = (typed, word) => {
  if (typed === word) return 1;
  const short = TOGETHER.test(typed) ? 2 : SYLLABLES.test(typed) ? 2 : 3;
  if (typed.length >= Math.min(short, 2) && word.startsWith(typed)) return 0.6 + 0.3 * typed.length / word.length;
  if (word.length >= (short === 3 ? 4 : 2) && typed.startsWith(word)) return 0.6 * word.length / typed.length + 0.2;
  if (typed.length >= short + (short === 3 ? 1 : 0) && word.includes(typed)) return 0.5;
  // The same beginning, another ending: “translate” and “translation”.
  if (short === 3) {
    let same = 0;
    while (same < typed.length && typed[same] === word[same]) same++;
    if (same >= 5 && same >= Math.max(typed.length, word.length) * 0.6) return 0.5;
    if (typed.length >= 5 && near(typed, word)) return 0.5;
  }
  return 0;
};

// In Japanese, endings and the small words between others.
const ENDING = /^\p{Script=Hiragana}+$/u;
const MOST = 12;
// A question says best what it is about, then the words that go with it.
const WEIGHTS = { q: 3, k: 2.5, a: 1 };

/**
 * @param items [{ id, q: the question, a: the answer, k: other words for it }]
 * @returns a function that gives the ids that fit a text, the best first
 */
export const finder = (items, lang) => {
  const cut = cutter(lang);
  const index = items.map((item) => ({ id: item.id, fields: Object.entries(WEIGHTS).map(([key, weight]) => [weight, [...new Set(cut(item[key]))]]) }));
  const known = new Map();
  /** How much a word says for each question, and how rare it is. */
  const look = (word) => {
    if (!known.has(word)) {
      const all = index.map(({ fields }) => fields.map(([weight, words]) => [weight, Math.max(0, ...words.map((one) => fit(word, one)))]));
      // Guesses only count for a word that isn’t there as it was typed.
      const least = all.some((fields) => fields.some(([, how]) => how === 1)) ? 0.6 : 0;
      const fits = all.map((fields) => Math.max(...fields.map(([weight, how]) => how > least ? weight * how : 0)));
      const many = fits.filter(Boolean).length;
      known.set(word, { fits, rare: Math.log((items.length + 1) / (many + 0.5)), many });
    }
    return known.get(word);
  };
  return (text) => {
    const typed = [...new Set(cut(text))], telling = typed.filter((word) => !ENDING.test(word));
    const words = (telling.length ? telling : typed).map(look);
    if (!words.some(({ many }) => many)) return [];
    // A word that is nowhere counts against an answer, but not as much as one that is.
    const total = words.reduce((sum, { rare, many }) => sum + (many ? rare : rare / 3), 0);
    const scored = index.map(({ id }, i) => {
      const there = words.filter(({ fits }) => fits[i]);
      return { id, score: there.reduce((sum, { fits, rare }) => sum + fits[i] * rare, 0), part: there.reduce((sum, { rare }) => sum + rare, 0) / total };
    }).filter(({ score, part }) => score && part >= 0.34).sort((a, b) => b.score - a.score);
    const least = (scored[0]?.score ?? 0) * 0.4;
    return scored.filter(({ score }) => score >= least).slice(0, MOST).map(({ id }) => id);
  };
};
