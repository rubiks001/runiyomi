import { arrive } from "./arrive.js";
import { calm, Cube } from "./cube.js";
import { setUpBox } from "./box.js";
import { setUpGet } from "./get.js";
import { setUpHero } from "./hero.js";
import { setUpSignal } from "./signal.js";
import { setUpViewer } from "./viewer.js";

// The page's language, written into it by site/build.py, which also writes releases.json.
const words = JSON.parse(document.getElementById("words").textContent);
const say = (text, values) => text.replace(/\{(\w+)\}/g, (_, key) => values[key]);
const nameOf = ({ id, name }) => words.names[id] ?? name;

function detectPlatform() {
  const ua = navigator.userAgent;
  if (/android/i.test(ua)) return "android";
  if (/iphone|ipad|ipod/i.test(ua)) return "ios";
  // iPads report themselves as Macs, but Macs have no touch screen.
  if (/macintosh/i.test(ua)) return navigator.maxTouchPoints > 1 ? "ios" : "mac";
  if (/windows/i.test(ua)) return "windows";
  if (/linux|x11/i.test(ua) && !/cros/i.test(ua)) return "linux";
  return null;
}

async function detectArch() {
  try {
    const info = await navigator.userAgentData.getHighEntropyValues(["architecture", "bitness"]);
    return info.architecture ? `${info.architecture}${info.bitness}` : null;
  } catch {
    return null; // Safari and Firefox don't share this.
  }
}

function make(tag, className, text) {
  const node = document.createElement(tag);
  if (className) node.className = className;
  if (text) node.textContent = text;
  return node;
}

function link(text, href, className) {
  const node = make("a", className, text);
  node.href = href;
  if (className === "button") node.dataset.get = ""; // Opens the choice of files, see get.js.
  return node;
}

function showPrimary(platform, android, arch) {
  const { files } = platform;
  if (!files.length) {
    // There is one app so far, so say what it's for and that this device's version is planned.
    const parts = android?.files.length ? [link(say(words.download_for, { p: nameOf(android) }), "#downloads", "button")] : [];
    document.getElementById("primary").replaceChildren(...parts, make("p", "note", say(words.planned_for, { p: nameOf(platform) })));
    return;
  }
  // "usual" marks the file to offer when the device doesn't say which it needs.
  const match = files.length === 1
    ? files[0]
    : files.find((file) => file.arch === arch) ?? files.find((file) => file.usual);
  // With several builds and no certain match, let the visitor choose instead of guessing.
  document.getElementById("primary").replaceChildren(link(words.download, match ? match.url : "#downloads", "button"));
}

function showAll(platforms, current) {
  const ordered = [...platforms].sort((a, b) => (b.id === current) - (a.id === current));
  document.getElementById("platforms").replaceChildren(...ordered.map((platform) => {
    const row = make("li", platform.id === current ? "current" : "");
    const about = make("div");
    about.append(make("h3", "", nameOf(platform)), make("p", "note", words.notes[platform.id]));
    const files = make("div", "files");
    files.append(...(platform.files.length
      ? [link(words.download, (platform.files.find((file) => file.usual) ?? platform.files[0]).url, "button")]
      : [make("span", "note", words.planned)]));
    row.append(about, files);
    return row;
  }));
}

let android = null;

async function start() {
  const response = await fetch("/releases.json");
  if (!response.ok) throw new Error(`releases.json returned ${response.status}`);
  const { version, platforms } = await response.json();
  const id = detectPlatform();
  const offered = platforms.find((platform) => platform.id === "android");
  if (offered?.files.length) android = { version, files: offered.files };
  const current = platforms.find((platform) => platform.id === id);
  if (version) {
    document.getElementById("version").textContent = say(words.latest, { v: version });
    document.getElementById("early").textContent = say(words.version, { v: version });
  }
  showAll(platforms, id);
  if (current) showPrimary(current, offered, await detectArch());
}

start().catch((error) => {
  console.error(error);
  document.getElementById("version").textContent = words.error;
});

function setUpCube() {
  const holder = document.getElementById("cube"), cube = new Cube(holder), hero = setUpHero(holder, cube);
  setUpBox(document.getElementById("box"), (theme) => { cube.use(theme); hero.draw(); }, words);
  arrive(hero.land).catch(console.error).finally(hero.begin);
}

setUpCube();

// The menus close when something in them is chosen, or with a tap next to them or Escape.
const menus = [...document.querySelectorAll("details.menu, details.more")];
document.addEventListener("click", (event) => {
  for (const menu of menus) if (!menu.contains(event.target) || event.target.closest(".drop a")) menu.open = false;
});
document.addEventListener("keydown", (event) => {
  const open = menus.find((menu) => menu.open);
  if (event.key !== "Escape" || !open) return;
  open.open = false;
  open.querySelector("summary").focus();
});

setUpSignal(words.signal);
setUpViewer(words.viewer);
setUpGet(words.get, say, () => android, /^(android|ios)$/.test(detectPlatform()));

// Where nothing can be pointed at, what moves under a pointer moves once as it comes into view.
if (!calm.matches && !matchMedia("(hover: hover)").matches) {
  const passing = new IntersectionObserver((entries) => {
    for (const { isIntersecting, target } of entries) {
      if (!isIntersecting) continue;
      passing.unobserve(target);
      setTimeout(() => target.classList.add("play"), 250);
      setTimeout(() => target.classList.remove("play"), 1450);
    }
  }, { threshold: 0.95 });
  document.querySelectorAll(".shot, .acts article").forEach((item) => passing.observe(item));
}

// Browsers that don't keep one question open at a time by themselves.
if (!("name" in HTMLDetailsElement.prototype)) {
  const asks = [...document.querySelectorAll(".ask")];
  asks.forEach((ask) => ask.addEventListener("toggle", () => { if (ask.open) asks.forEach((other) => { if (other !== ask) other.open = false; }); }));
}

// The year in the footer moves on by itself. The one in the page is for browsers without scripts.
const rights = document.querySelector(".rights");
rights.textContent = rights.textContent.replace(/\d{4}/, (written) => Math.max(written, new Date().getFullYear()));

// Shows our own page when someone comes back without internet. See sw.js.
navigator.serviceWorker?.register("/sw.js").catch(console.error);
