// A page with little more than text.
import "./bar.js";
import { setUpBox } from "./box.js";
import { Cube } from "./cube.js";

export const words = JSON.parse(document.getElementById("words").textContent);
// The logo on the card for signing in. The privacy page has none.
const mark = document.getElementById("mark");
export const cube = mark && new Cube(mark);
setUpBox(document.getElementById("box"), (theme) => cube?.use(theme), words);

const { lang } = document.documentElement;
export const date = (when) => new Intl.DateTimeFormat(lang === "en" ? "en-GB" : lang, { dateStyle: "long" }).format(when);
for (const time of document.querySelectorAll("time")) time.textContent = date(new Date(`${time.dateTime}T12:00`));
