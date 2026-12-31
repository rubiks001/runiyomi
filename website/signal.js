// The note at the bottom of the screen: no internet, back online, and a download that has started.
import { Cube } from "./cube.js";

const CLOSE = "M5 5L19 19M19 5L5 19";
let box = null, cube, text, timer, words, asleep = false;

function build() {
  box = document.createElement("div");
  box.className = "signal";
  box.setAttribute("role", "status");
  const holder = document.createElement("span");
  text = document.createElement("p");
  const close = document.createElement("button");
  close.type = "button";
  close.setAttribute("aria-label", words.close);
  close.innerHTML = `<svg viewBox="0 0 24 24" aria-hidden="true"><path d="${CLOSE}"/></svg>`;
  close.addEventListener("click", hide);
  box.append(holder, text, close);
  document.body.append(box);
  cube = new Cube(holder, "purple");
}

function hide() {
  clearTimeout(timer);
  box.classList.remove("shown");
}

function show(message, seconds) {
  if (!box) build();
  clearTimeout(timer);
  // A status is read out when its text changes after it is on the page.
  requestAnimationFrame(() => { text.textContent = message; box.classList.add("shown"); });
  if (seconds) timer = setTimeout(hide, seconds * 1000);
}

function sleep() {
  asleep = true;
  cube.turns = [0.16, 0];
  cube.draw();
  cube.sign("zed");
  box.classList.add("asleep");
}

async function wake() {
  asleep = false;
  box.classList.remove("asleep");
  cube.sign(null);
  cube.turns = [0, 0];
  cube.draw();
  await cube.hop();
  if (!asleep) cube.sign("tick");
}

export function setUpSignal(texts) {
  words = texts;
  addEventListener("offline", () => { show(words.offline); sleep(); });
  addEventListener("online", () => { if (asleep) { show(words.online, 4); wake(); } });
  if (!navigator.onLine) { show(words.offline); sleep(); }
  document.addEventListener("click", (event) => {
    if (!event.target.closest('a[href$=".apk"]') || !navigator.onLine) return;
    show(words.started, 9);
    cube.sign(null);
    cube.download();
  });
}
