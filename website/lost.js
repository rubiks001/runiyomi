// Page not found: the cube is scrambled and the pages have left the book. Turning the halves until they match puts them back.
import { calm, Cube } from "./cube.js";

const [holder, title, text, hint, lines] = ["cube", "title", "text", "hint", "lines"].map((id) => document.getElementById(id));
const sweat = holder.querySelector(".sweat");
const cube = new Cube(holder, "purple", [2, 0]);
holder.append(sweat);

// Speed lines, drawn three times by a hand that is never quite the same.
for (let set = 0; set < 3; set++) {
  const group = document.createElementNS("http://www.w3.org/2000/svg", "g");
  for (let i = 0; i < 56; i++) {
    const angle = ((i + Math.random() * 0.7) / 56) * Math.PI * 2, width = 0.006 + Math.random() * 0.016, inner = 175 + Math.random() * 45;
    const at = (a, r) => `${(200 + Math.cos(a) * r).toFixed(1)} ${(200 + Math.sin(a) * r).toFixed(1)}`;
    const ray = document.createElementNS("http://www.w3.org/2000/svg", "path");
    ray.setAttribute("d", `M${at(angle, inner)}L${at(angle - width, 420)}L${at(angle + width, 420)}Z`);
    group.append(ray);
  }
  lines.append(group);
}

// Each page floats over the art, at these hundredths of its width and height, until the cube is solved.
const LOOSE = [[84, 74, 14], [21, 12, -16], [62, 80, 20], null, [6, 84, -9]];
const book = document.querySelector(".pages"), slots = [...book.children];
hint.hidden = false;
book.hidden = false;
function scatter() {
  const art = document.querySelector(".art").getBoundingClientRect();
  slots.forEach((slot, i) => {
    if (!LOOSE[i]) return;
    const [x, y, turn] = LOOSE[i], { left, top, width, height } = slot.getBoundingClientRect();
    slot.firstChild.style.setProperty("--away", `translate(${(art.left + (art.width - width) * x / 100 - left).toFixed()}px, ${(art.top + (art.height - height) * y / 100 - top).toFixed()}px) rotate(${turn}deg)`);
  });
}
scatter();
addEventListener("resize", scatter);
document.fonts.ready.then(scatter);
document.body.classList.add("scrambled");

async function check() {
  const solved = cube.solved;
  if (solved === document.body.classList.contains("solved")) return;
  document.body.classList.toggle("solved", solved);
  document.body.classList.toggle("scrambled", !solved);
  title.textContent = solved ? "Solved. Still no page." : "This page is out of order.";
  text.textContent = solved ? "The cube is fixed, but the link is old or has a typo." : "The link may be old, or the address has a typo.";
  hint.textContent = solved ? "Everything is back in place, except page 4." : "Drag the top or bottom half until both halves match.";
  if (!solved) return cube.sign(null);
  if (calm.matches) return cube.sign("tick");
  await cube.run(300, (t) => cube.sign("tick", t));
  await cube.hop();
}

async function turn(half) {
  if (cube.busy) return;
  cube.busy = true;
  await cube.turn(half);
  cube.busy = false;
  await check();
}
for (const [half, id] of ["top", "bottom"].entries()) {
  const button = document.getElementById(id);
  button.hidden = false;
  button.addEventListener("click", () => turn(half));
}

// The halves also turn by hand: a drag follows the finger and settles on the nearest side, a tap turns once.
let held = null;
holder.addEventListener("pointerdown", (event) => {
  if (cube.busy) return;
  const { top, height, width } = holder.getBoundingClientRect(), half = event.clientY - top < height * 0.58 ? 0 : 1;
  holder.setPointerCapture(event.pointerId);
  held = { half, width, x: event.clientX, from: cube.turns[half], moved: 0 };
});
holder.addEventListener("pointermove", (event) => {
  if (!held) return;
  held.moved = (held.x - event.clientX) / held.width * 2.1;
  cube.turns[held.half] = held.from + held.moved;
  cube.draw();
});
const release = async () => {
  if (!held) return;
  const { half, from, moved } = held;
  held = null;
  if (Math.abs(moved) < 0.04) { cube.turns[half] = from; return turn(half); }
  const start = cube.turns[half], end = Math.round(start);
  cube.busy = true;
  if (!calm.matches) await cube.run(180, (t) => { cube.turns[half] = start + (end - start) * t; cube.draw(); });
  cube.turns[half] = end;
  cube.draw();
  cube.busy = false;
  await check();
};
holder.addEventListener("pointerup", release);
holder.addEventListener("pointercancel", release);
