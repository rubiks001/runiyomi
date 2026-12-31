// Arriving at the site: the intro on a first visit, the loading page on a refresh.
// Both end by being cut into manga panels that fly apart. A tap or a key makes them hurry, and so does a scroll during the intro.
import { Cube, ease } from "./cube.js";

const root = document.documentElement;
const NAME = [
  "M11 130V86A24 24 0 0 1 35 62H46M65 51V95A24 24 0 0 0 113 95V51",
  "M143 130V86A24 24 0 0 1 191 86V130M221 51V130M221 14V36",
  "M251 51V95A24 24 0 0 0 299 95M299 51V170M329 86A24 24 0 0 1 377 86V95A24 24 0 0 1 329 95Z",
  "M407 130V84A22 22 0 0 1 451 84V130M451 84A22 22 0 0 1 495 84V130M525 51V130M525 14V36",
];
// The five panels in hundredths of the screen, and where each one flies.
const PANELS = [
  ["0,0 41.7,0 38.3,46 0,50.5", -65, -45, -9],
  ["41.7,0 100,0 100,38.7 38.3,46", 25, -90, 9],
  ["0,50.5 28.9,47.1 24.2,100 0,100", -65, 45, -9],
  ["28.9,47.1 67.9,42.5 75.3,100 24.2,100", -6, 95, 9],
  ["67.9,42.5 100,38.7 100,100 75.3,100", 75, 35, -9],
];
// "Basa", the sound of a cut. Letters: Dela Gothic One, SIL Open Font License (see fonts/OFL.txt).
const SOUND = [
  ["translate(0 0) rotate(-10 50 50) scale(2)", "M88.4 26.9Q86.9 20.2 82.9 12.0L90.6 9.6Q94.1 16.7 96.2 24.4ZM80.9 29.3Q87.2 44.6 91.3 54.9Q95.3 65.3 100.0 79.4L74.8 90.0Q72.6 82.6 72.3 81.7Q66.6 62.6 62.4 50.1Q58.2 37.6 51.3 21.5L75.2 20.6Q74.8 19.2 72.8 15.2L80.5 12.8Q84.4 20.4 86.1 27.6ZM21.9 22.8L47.7 21.7Q46.7 42.9 41.2 59.0Q35.7 75.0 24.4 90.4Q17.9 85.4 12.7 82.1Q7.4 78.8 0.0 75.9Q11.3 65.7 16.5 52.9Q21.7 40.2 21.9 22.8Z"],
  ["translate(210 40) rotate(6 50 50) scale(1.9)", "M100.0 17.6L100.0 40.7L90.2 40.7Q89.7 58.1 81.1 68.6Q72.5 79.2 58.8 84.3Q45.2 89.4 26.3 91.8Q22.4 84.1 18.3 77.9Q14.1 71.7 8.2 66.2Q26.8 65.8 38.2 63.3Q49.6 60.7 55.3 55.2Q61.1 49.8 62.1 40.7L39.1 40.7L39.1 58.6L11.1 58.6L11.1 40.7L0.0 40.7L0.0 17.6L11.1 17.6L11.1 8.2L39.1 8.2L39.1 17.6L60.0 17.6Q59.5 14.8 57.9 8.2L85.8 8.2L87.7 17.6Z"],
  ["translate(405 100) rotate(-6 50 50) scale(1.2)", "M100.0 20.8Q97.4 36.1 90.9 47.3Q84.3 58.4 74.2 66.5Q64.7 74.0 52.2 78.9Q39.8 83.9 24.0 87.3Q19.5 78.9 15.7 72.8Q11.8 66.7 6.0 61.1Q22.9 58.9 33.2 56.3Q43.5 53.7 50.6 49.6Q55.9 46.6 60.0 42.2L42.1 45.3Q40.1 40.8 37.2 33.5Q32.3 21.1 29.6 15.3L55.1 12.7Q55.7 14.1 59.2 22.6Q62.7 31.1 64.3 36.2Q69.2 27.9 71.7 14.3ZM14.2 51.6L9.6 41.3Q8.2 38.0 5.8 32.8Q3.5 27.7 0.0 19.4L25.3 15.5Q31.6 32.6 37.3 46.8Z"],
];

const part = (t, from, to) => ease(Math.min(1, Math.max(0, (t - from) / (to - from))));
const svg = (box, inside, className) => `<svg class="${className}" viewBox="${box}" aria-hidden="true">${inside}</svg>`;

/** Runs step(seconds) on every frame until it returns true. */
function play(step) {
  return new Promise((done) => {
    const start = performance.now();
    const frame = (now) => (step(Math.max(0, now - start) / 1000) ? done() : requestAnimationFrame(frame));
    requestAnimationFrame(frame);
  });
}

function intro(cube, name) {
  // Two halves land out of order. Each turn puts the next character in front, and its letters appear.
  const fall = (t, from) => (1 - Math.min(1, Math.max(0, (t - from) / 0.32))) ** 2;
  const turn = (i) => 1.12 + i * 0.4;
  return (t) => {
    const quarters = NAME.reduce((sum, _, i) => sum + part(t, turn(i), turn(i) + 0.32), 0);
    cube.turns = [quarters - 1 + part(t, 0.78, 1.08), quarters];
    cube.lift = 9 * fall(t, 0.38);
    cube.draw();
    cube.place(0, 330 * fall(t, 0.05), t > 0.7 && t < 0.88 ? 0.07 * Math.sin(((t - 0.7) / 0.18) * Math.PI) : 0);
    name.forEach((letters, i) => {
      const shown = Math.min(1, Math.max(0, (t - turn(i) + 0.05) / 0.25)), left = (1 - shown) ** 3;
      letters.setAttribute("opacity", shown);
      letters.setAttribute("transform", `translate(${-26 * left} 0)`);
    });
    return t > 3;
  };
}

function loading(cube, name, cover) {
  // The cube turns once for each part of the name. It waits before the last one until the page is ready.
  const number = cover.querySelector(".percent"), tone = cover.querySelector(".tone i");
  let ready = document.readyState === "complete", progress = 0, before = 0;
  addEventListener("load", () => { ready = true; }, { once: true });
  return (t) => {
    progress = Math.min(ready || t > 3 ? 1 : 0.75, progress + (t - before) / 1.3);
    before = t;
    const at = progress * 4, turns = [0, 0];
    for (let i = 0; i < 4; i++) { turns[0] += part(at, i, i + 0.6); turns[1] += part(at, i + 0.4, i + 1); }
    cube.turns = turns;
    cube.draw();
    name.forEach((letters, i) => letters.setAttribute("opacity", at > i + 0.5 ? 1 : 0.15));
    number.textContent = `${Math.round(progress * 100)}%`;
    tone.style.transform = `translateY(${100 - progress * 86}%)`;
    return progress === 1;
  };
}

async function cut(scene, cover, speed) {
  const copies = PANELS.map((_, i) => (i ? cover.cloneNode(true) : cover));
  const panes = PANELS.map(([shape], i) => {
    const pane = document.createElement("div"), inside = document.createElement("div");
    pane.className = "pane";
    inside.style.clipPath = `polygon(${shape.split(" ").map((point) => point.split(",").map((n) => `${n}%`).join(" ")).join(",")})`;
    inside.append(copies[i]);
    pane.append(inside);
    pane.insertAdjacentHTML("beforeend", `<svg viewBox="0 0 100 100" preserveAspectRatio="none"><polygon points="${shape}"/></svg>`);
    return pane;
  });
  scene.replaceChildren(...panes);
  scene.insertAdjacentHTML("beforeend", svg("-30 -30 590 290", SOUND.map(([place, d]) => `<path transform="${place}" d="${d}"/>`).join(""), "basa"));
  scene.classList.add("cut");
  const flights = panes.map((pane, i) => {
    const [, x, y, turn] = PANELS[i], still = "translate(0,0) scale(.97)";
    return pane.animate(
      [{ transform: "none" }, { transform: still, offset: 0.12 }, { transform: still, offset: 0.3 }, { transform: `translate(${x}vw,${y}vh) rotate(${turn}deg) scale(.97)`, visibility: "hidden" }],
      { duration: 950 + i * 45, easing: "cubic-bezier(.6,0,.9,.5)", fill: "forwards" },
    );
  });
  for (const flight of flights) flight.playbackRate = speed;
  await Promise.all(flights.map((flight) => flight.finished));
}

/** Shows the scene that theme.js asked for, then calls landed as the page comes into view. */
export async function arrive(landed) {
  const kind = root.dataset.arrive;
  if (!kind) return;
  const scene = document.createElement("div");
  scene.className = "arrive";
  scene.setAttribute("aria-hidden", "true");
  scene.innerHTML = `<div class="cover ${kind}"><div class="tone"><i></i></div><div class="stage"><div class="turning"></div>${svg("-2 2 540 180", NAME.map((d) => `<path d="${d}" opacity="0"/>`).join(""), "letters")}</div><b class="percent"></b></div>`;
  const cover = scene.firstChild, name = [...cover.querySelectorAll(".letters path")];
  const palette = kind === "intro" ? "purple" : root.dataset.theme;
  const cube = new Cube(cover.querySelector(".turning"), palette);
  const step = kind === "intro" ? intro(cube, name) : loading(cube, name, cover);
  step(0);
  document.body.append(scene);
  delete root.dataset.arrive;

  // Hurrying runs the rest seven times as fast, so the number always gets to 100%. A refresh is too short to be hurried by a
  // scroll, which may still be gliding on from before, or by the keys that refreshed the page.
  const skip = new AbortController();
  let hurry = false, time = 0, before = 0;
  const onInput = (event) => { if (!event.repeat && !event.metaKey && !event.ctrlKey && event.key !== "F5") hurry = true; };
  for (const type of ["pointerdown", "keydown", ...(kind === "intro" ? ["wheel"] : [])]) addEventListener(type, onInput, { passive: true, signal: skip.signal });
  try {
    await play((t) => {
      time += (t - before) * (hurry ? 7 : 1);
      before = t;
      return step(time);
    });
    skip.abort();
    const speed = hurry ? 2 : 1, gone = cut(scene, cover, speed);
    setTimeout(landed, 500 / speed);
    await gone;
  } finally {
    skip.abort();
    scene.remove();
  }
}
