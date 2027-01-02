// The home page shows its features and layouts one at a time. Without this script, or on paper, they're all there as a list.
import { calm } from "./cube.js";

const between = (low, n, high) => Math.min(high, Math.max(low, n));

/**
 * Calls step() every few seconds while the area is on the screen, and waits while it's used with the keyboard or the mouse is on "resting".
 * passed hears how much of the time is over, from 0 to 1. Returns a way to end it, which can also start the time again: stop.again(extra seconds).
 */
function byItself(area, seconds, step, { resting = area, passed = () => {} } = {}) {
  if (calm.matches) return Object.assign(() => {}, { again() {} });
  let seen = false, held = false, waited = 0;
  const watch = new IntersectionObserver(([entry]) => { seen = entry.isIntersecting; }, { threshold: 0.4 });
  watch.observe(area);
  resting.addEventListener("pointerenter", (event) => { held = event.pointerType === "mouse"; });
  resting.addEventListener("pointerleave", () => { held = false; });
  area.addEventListener("focusin", () => { held = area.querySelector(":focus-visible") !== null; });
  area.addEventListener("focusout", () => { held = false; });
  const clock = setInterval(() => {
    if (!seen || held || document.hidden || document.querySelector("dialog[open]")) return;
    waited += 0.25;
    if (waited >= seconds) { waited = 0; step(); }
    passed(Math.max(0, waited / seconds));
  }, 250);
  return Object.assign(() => { clearInterval(clock); watch.disconnect(); }, { again(extra = 0) { waited = -extra; passed(0); } });
}

/** Lets the thing act once. */
function act(thing) {
  clearTimeout(thing.acting);
  thing.acting = setTimeout(() => {
    thing.classList.add("play");
    thing.acting = setTimeout(() => thing.classList.remove("play"), 1700);
  }, 350);
}

function choices(names, choose) {
  const list = document.createElement("div");
  list.className = "choices";
  const buttons = names.map((name, index) => {
    const button = document.createElement("button");
    button.type = "button";
    button.append(...[name].flat());
    button.addEventListener("click", () => choose(index));
    return button;
  });
  list.append(...buttons);
  return { list, mark: (current) => buttons.forEach((button, index) => button.setAttribute("aria-pressed", index === current)) };
}

export function setUpFeatures() {
  const area = document.querySelector(".acts"), items = [...area.querySelectorAll("article")];
  let current = -1;
  const show = (index) => {
    if (index === current) return;
    current = index;
    items.forEach((item, i) => item.classList.toggle("on", i === index));
    mark(index);
    act(items[index]);
  };
  const { list, mark } = choices(items.map((item) => {
    const name = document.createElement("span"), title = item.querySelector("h3").cloneNode(true);
    title.querySelector(".beta")?.remove();
    name.textContent = title.textContent.trim();
    return [item.querySelector("svg").cloneNode(true), name];
  }), (index) => { show(index); clock.again(3); });
  [...list.children].forEach((button, i) => { button.className = items[i].className; button.title = button.textContent; });
  const scene = document.createElement("div");
  scene.className = "scene";
  scene.append(...items);
  area.replaceChildren(scene, list);
  area.classList.replace("grid", "staged");
  show(0);
  // Whoever picks one gets a little longer for it, and then it goes on from there.
  const clock = byItself(area, 5, () => show((current + 1) % items.length), { resting: scene, passed: (part) => list.style.setProperty("--passed", part) });
}

/** A box with a layout on each side. It turns by itself, by dragging, or to the name that's chosen. */
export function setUpLayouts() {
  const area = document.querySelector(".shots"), all = [...area.querySelectorAll("figure")];
  const shot = (figure) => figure.querySelector(".shot"), own = (figure) => !shot(figure).matches(".history, .page");
  const sides = all.filter(own), others = all.filter((figure) => !own(figure)), count = sides.length;
  const way = document.documentElement.dir === "rtl" ? -1 : 1;
  // A manga's page is the one of Poster.
  const home = (figure) => Math.max(0, sides.findIndex((side) => side === figure || shot(figure).classList.contains([...shot(side).classList][1]) || (shot(figure).matches(".page") && shot(side).matches(".poster"))));

  const view = document.createElement("div"), box = document.createElement("div"), lid = document.createElement("i"), about = document.createElement("div"), texts = document.createElement("div");
  view.className = "view3d"; box.className = "turnbox"; lid.className = "top"; about.className = "about"; texts.className = "texts";
  box.append(lid, ...sides);
  view.append(box);
  const store = document.createElement("div");
  store.className = "kept";
  store.append(...others);

  const names = sides.map((side) => side.querySelector("figcaption").textContent);
  sides.forEach((side, index) => {
    const text = document.createElement("div"), head = document.createElement("h3"), line = document.createElement("p");
    head.textContent = names[index];
    const said = side.querySelector("img").alt.split(/[:：]/).slice(1).join(":").trim();
    line.textContent = said.charAt(0).toLocaleUpperCase(document.documentElement.lang) + said.slice(1);
    text.append(head, line);
    const more = others.filter((figure) => home(figure) === index);
    if (more.length) {
      const row = document.createElement("p");
      row.className = "also";
      for (const figure of more) {
        const button = document.createElement("button");
        button.type = "button";
        button.textContent = figure.querySelector("figcaption").textContent;
        button.addEventListener("click", () => { clock.again(3); shot(figure).click(); });
        row.append(button);
      }
      text.append(row);
    }
    texts.append(text);
  });
  const { list, mark } = choices(names, (index) => { clock.again(3); turn(near(index)); });
  about.append(texts, list);
  area.replaceChildren(view, about, store);
  area.classList.add("turning-shots");

  // at counts quarter turns without end: after the last comes the first side again. Sides away from the eye are hidden, so any number fits on four.
  let at = 0, to = 0, frame = 0, current = -1;
  const near = (index) => { const round = Math.round((to - index) / count) * count + index; return round; };
  function draw() {
    box.style.transform = `rotateX(-11deg) rotateY(${way * (-24 - at * 90)}deg)`;
    sides.forEach((side, index) => {
      const place = Math.round((at - index) / count) * count + index, off = place - at;
      side.style.transform = `rotateY(${way * place * 90}deg) translateZ(calc(var(--wide) / 2))`;
      side.style.visibility = off > -1.3 && off < 1.9 ? "visible" : "hidden";
      side.style.setProperty("--shade", between(0, Math.abs(off - 0.1) * 0.5, 0.5).toFixed(3));
    });
    const front = ((Math.round(at) % count) + count) % count;
    if (front === current) return;
    current = front;
    mark(front);
    [...texts.children].forEach((text, index) => text.classList.toggle("on", index === front));
    sides.forEach((side, index) => { shot(side).tabIndex = index === front ? 0 : -1; side.setAttribute("aria-hidden", index !== front); });
  }
  function turn(target) {
    cancelAnimationFrame(frame);
    to = target;
    if (calm.matches) { at = to; draw(); return; }
    const from = at, start = performance.now(), time = 700 + Math.min(500, Math.abs(to - from) * 90);
    const go = (now) => {
      const t = between(0, (now - start) / time, 1), eased = 1 - (1 - t) ** 3 * (1 + 3 * t * 0.35);
      at = from + (to - from) * eased;
      if (t === 1) at = to;
      draw();
      if (t < 1) frame = requestAnimationFrame(go); else act(shot(sides[current]));
    };
    frame = requestAnimationFrame(go);
  }

  let held = null, moved = false;
  view.addEventListener("dragstart", (event) => event.preventDefault());
  view.addEventListener("pointerdown", (event) => {
    if (event.button) return;
    held = { x: event.clientX, at, last: event.clientX, when: event.timeStamp, speed: 0 };
    moved = false;
  });
  view.addEventListener("pointermove", (event) => {
    if (!held) return;
    const far = event.clientX - held.x;
    if (!moved && Math.abs(far) < 7) return;
    if (!moved) { moved = true; clock.again(3); cancelAnimationFrame(frame); view.setPointerCapture(event.pointerId); }
    const time = Math.max(1, event.timeStamp - held.when);
    held.speed = (event.clientX - held.last) / time;
    held.last = event.clientX; held.when = event.timeStamp;
    at = held.at - (way * far) / (box.offsetWidth * 1.2);
    draw();
  });
  const release = () => {
    if (!held) return;
    const { at: from, speed } = held;
    held = null;
    clock.again(3);
    if (moved) turn(between(Math.floor(from) - 2, Math.round(at - way * speed * 0.45), Math.ceil(from) + 2));
  };
  view.addEventListener("pointerup", release);
  view.addEventListener("pointercancel", release);
  // After a drag nothing opens, and a side that isn't in front comes to the front first.
  view.addEventListener("click", (event) => {
    const side = event.target.closest("figure");
    if (!moved && (!side || side === sides[current])) return;
    event.preventDefault();
    event.stopPropagation();
    if (!moved) { clock.again(3); turn(near(sides.indexOf(side))); }
    moved = false;
  }, true);
  view.addEventListener("keydown", (event) => {
    const step = { ArrowRight: way, ArrowLeft: -way }[event.key];
    if (!step) return;
    event.preventDefault();
    clock.again(3);
    turn(to + step);
    shot(sides[((to % count) + count) % count]).focus({ preventScroll: true });
  });
  // The picture that was open last in the viewer is the one in front afterwards.
  area.addEventListener("seen", (event) => { clock.again(3); at = to = near(home(event.target.closest("figure"))); draw(); shot(sides[current]).focus({ preventScroll: true }); });

  // Whoever turns it gets a little longer for that side, and then it goes on from there.
  const clock = byItself(area, 4.5, () => { if (!held) turn(to + 1); }, { resting: view });
  draw();
}
