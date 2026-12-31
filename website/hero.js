// The cube at the top of the home page is a box of manga: it opens, pages spring out, and it shuts again.
import { calm, ease } from "./cube.js";

const SVG = "http://www.w3.org/2000/svg";
// Four small manga pages of 44 by 62, each with its own panels: k is black, p purple, l lilac, w white.
const PAGES = [
  [["k", "M4 4H40V19L4 24Z"], ["w", "M4 27.500L20 25.300V58H4Z"], ["p", "M22.500 25L40 22.500V39L22.500 41.500Z"], ["w", "M22.500 45L40 42.500V58H22.500Z"], ["w", "M11 13a6 4.500 0 1 0 12 0a6 4.500 0 1 0-12 0M20 16L25 19L22 14"]],
  [["p", "M4 4H26L22 30H4Z"], ["w", "M29 4H40V30H25Z"], ["l", "M4 33H40V58H4Z"], ["k", "M22 36L24.500 42L31 40L27 45L32 50L25.500 49L22 56L18.500 49L12 50L17 45L13 40L19.500 42Z"]],
  [["w", "M4 4H40V16H4Z"], ["l", "M4 19H18V40H4Z"], ["k", "M21 19H40V40H21Z"], ["p", "M4 43H40V58H4Z"], ["w", "M24.500 29.500a6 6 0 1 0 12 0a6 6 0 1 0-12 0"]],
  [["l", "M4 4H20V26L4 30Z"], ["w", "M23 4H40V21.500L23 25.500Z"], ["k", "M4 33.500L40 25V44L4 52Z"], ["w", "M4 55.500L40 47.500V58H4Z"]],
];
// Where each page ends up, from the middle of the box, and how far it's tilted.
const PLACES = [[-88, 6, -26], [-94, -72, -10], [94, -72, 10], [88, 6, 26]];
const part = (p, from, to) => Math.min(1, Math.max(0, (p - from) / (to - from)));
/** Goes a little too far and comes back. */
const spring = (t) => 1 + 2.4 * (t - 1) ** 3 + 1.4 * (t - 1) ** 2;

export function setUpHero(holder, cube) {
  if (calm.matches) {
    holder.addEventListener("click", () => cube.turnBoth());
    return () => {};
  }
  // The pages stand in the box: in front of its dark inside and behind its walls.
  const bottom = cube.layers[0], group = document.createElementNS(SVG, "g");
  const pages = PAGES.map((panels) => {
    const page = document.createElementNS(SVG, "g");
    page.innerHTML = `<rect class="w" width="44" height="62" rx="2"/>${panels.map(([colour, d]) => `<path class="${colour}" d="${d}"/>`).join("")}`;
    page.style.display = "none";
    group.append(page);
    return page;
  });
  group.setAttribute("class", "sheets");
  bottom.cap.parentNode.prepend(bottom.cap, group);

  let at = 0, target = 0, moving = false, wanted = false, seen = false, timer;
  const wait = (ms) => new Promise((done) => setTimeout(done, ms));

  function draw() {
    cube.lift = 0.95 * spring(part(at, 0, 0.5));
    if (at === 0) cube.lift = 0;
    pages.forEach((page, i) => {
      const [x, y, tilt] = PLACES[i], from = 0.16 + (i % 2 ? 0 : 0.1) + i * 0.03, t = part(at, from, from + 0.62), out = spring(t);
      page.style.display = t ? "" : "none";
      if (!t) return;
      const up = ease(Math.min(1, t * 1.6)), size = 0.5 + 0.5 * up;
      page.setAttribute("transform", `translate(${(100 + x * out).toFixed(1)} ${(134 + (y - 34) * up).toFixed(1)}) rotate(${(tilt * out).toFixed(1)}) scale(${size.toFixed(3)}) translate(-22 -31)`);
    });
    cube.draw();
  }

  /** Opens (1) or shuts (0) the box. It can change its mind halfway. */
  async function go(to) {
    target = to;
    if (moving) return;
    moving = true;
    while (cube.busy) await wait(40);
    cube.busy = true;
    let before = performance.now();
    await new Promise((done) => {
      const frame = (now) => {
        const step = Math.max(0, now - before) / (target ? 850 : 520);
        before = now;
        at = target ? Math.min(1, at + step) : Math.max(0, at - step);
        draw();
        at === target ? done() : requestAnimationFrame(frame);
      };
      requestAnimationFrame(frame);
    });
    if (!at) {
      await cube.run(200, (t) => cube.place(0, 0, 0.06 * Math.sin(t * Math.PI)));
      cube.body.removeAttribute("transform");
    }
    cube.busy = moving = false;
    if (at !== target) go(target);
  }

  async function show(ms) {
    await go(1);
    await wait(ms);
    if (!wanted) await go(0);
  }

  // By itself it opens now and then, and turns in between. It rests while nobody can see it.
  let turns = false;
  const next = (ms) => {
    clearTimeout(timer);
    timer = setTimeout(async () => {
      if (!seen || document.hidden) return next(2000);
      if (!wanted && !moving && !cube.busy) await ((turns = !turns) ? show(1800) : cube.turnBoth());
      next(6000);
    }, ms);
  };
  new IntersectionObserver(([entry]) => { seen = entry.isIntersecting; }).observe(holder);

  const hover = matchMedia("(hover: hover)").matches;
  if (hover) {
    holder.addEventListener("pointerenter", () => { wanted = true; go(1); });
    holder.addEventListener("pointerleave", () => { wanted = false; go(0); });
  }
  holder.addEventListener("click", async () => {
    next(8000);
    if (!hover) return at ? go(0) : show(2600);
    // Shut, turn, and out come the pages again.
    await go(0);
    while (moving) await wait(40);
    await cube.turnBoth();
    if (wanted) go(1);
  });
  return () => next(900);
}
