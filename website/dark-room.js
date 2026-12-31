// The page without internet: the cube sleeps in a dark room, and the pointer is a torch.
import { calm, Cube } from "./cube.js";

const [room, lamp, far, near, title, text, again] = ["room", "lamp", "far", "near", "title", "text", "again"].map((id) => document.getElementById(id));
// This page stands in for any address, so its language comes from that address, then from the menu's choice, then the browser.
const all = JSON.parse(document.getElementById("words").textContent);
const lang = [location.pathname.split("/")[1], /(?:^|; )lang=(\w+)/.exec(document.cookie)?.[1], ...navigator.languages.map((name) => name.split("-")[0]), "en"].find((name) => name in all);
const words = all[lang];
document.documentElement.lang = words.code;
document.documentElement.dir = lang === "ar" ? "rtl" : "ltr";
document.title = words.title;
for (const [id, name] of Object.entries({ title: "h1", text: "text", again: "again", torch: "torch" })) document.getElementById(id).textContent = words[name];

const snores = [...document.getElementById("snores").children];
const cube = new Cube(document.getElementById("cube"), "purple", [0.16, 0]);
for (const [name, value] of Object.entries({ x: 565, y: 348, width: 245, height: 279 })) cube.svg.setAttribute(name, value);

// Where the torch looks by itself: the cube, the shelf, the unplugged router and the window.
const LOOK = [[688, 490], [1165, 330], [1230, 540], [240, 250]];
let spot = [688, 480], aim = null, light = false;

const hole = (r) => `M0 0H1488V720H0ZM${(spot[0] - r).toFixed(0)} ${spot[1].toFixed(0)}a${r} ${r} 0 1 0 ${2 * r} 0a${r} ${r} 0 1 0 -${2 * r} 0Z`;

function draw(seconds) {
  for (const night of [far, near]) night.style.display = light ? "none" : "";
  lamp.setAttribute("fill", light ? "#fff" : "#cdb8ff");
  cube.turns[0] = light ? 0 : 0.16;
  cube.draw();
  cube.sign(light ? "bang" : "zed");
  cube.place(0, 0, light ? 0 : 0.05 + 0.03 * Math.sin(seconds * 1.9));
  far.setAttribute("d", hole(238));
  near.setAttribute("d", hole(188));
  snores.forEach((letter, i) => {
    const part = (seconds * 0.33 + i / 3) % 1;
    letter.setAttribute("transform", `translate(${770 + 70 * part + 10 * Math.sin(part * 9)} ${385 - 150 * part}) scale(${0.6 + 0.8 * part})`);
    letter.setAttribute("opacity", light ? 0 : Math.min(1, 4 * part, 3 * (1 - part)));
  });
}

function frame(now) {
  const seconds = now / 1000, held = aim && now - aim.at < 5000, wide = room.clientWidth > room.clientHeight * 1.4;
  // A narrow screen only shows the middle of the room, so the torch stays there.
  const [x, y] = held ? aim.to : LOOK[wide ? Math.floor(seconds / 3.4) % LOOK.length : 0], speed = held ? 0.3 : 0.07;
  spot = [spot[0] + (x - spot[0]) * speed, spot[1] + (y - spot[1]) * speed];
  draw(seconds);
  requestAnimationFrame(frame);
}

function point(event) {
  const { x, y } = new DOMPoint(event.clientX, event.clientY).matrixTransform(room.getScreenCTM().inverse());
  aim = { to: [x, Math.min(660, y)], at: performance.now() };
  if (calm.matches) { spot = aim.to; draw(0); }
}
addEventListener("pointermove", point);
addEventListener("pointerdown", point);

const wait = (ms) => new Promise((done) => setTimeout(done, ms));
async function reachable() {
  try { return (await fetch("/releases.json", { method: "HEAD", cache: "no-store" })).ok; } catch { return false; }
}

let trying = false;
async function look() {
  if (trying) return;
  trying = true;
  // The lamp tries twice, then stays on only if the site answers.
  const answer = reachable();
  if (!calm.matches) for (const [on, ms] of [[true, 160], [false, 560], [true, 160]]) { light = on; await wait(ms); }
  light = await answer;
  if (calm.matches) draw(0);
  title.textContent = light ? words.on_h1 : words.still_h1;
  text.textContent = light ? words.on_text : words.still_text;
  trying = false;
  if (!light) return;
  await wait(900);
  // The address in the bar is the page that was asked for.
  location.reload();
}

again.addEventListener("click", look);
addEventListener("online", look);
if (calm.matches) draw(0); else requestAnimationFrame(frame);
