// The cube at the top of the home page comes apart into eight blocks, which float for a moment and snap back into place.
import { calm, ease } from "./cube.js";

const SVG = "http://www.w3.org/2000/svg";
const SIDE = 112.67; // The cube's edge. Seen from the angle of cube.js, that is 79.67 across and 92 down.
const DOWN = 0.5774, UP = 0.8165; // How much of a step towards us, and of a step up, is seen.
const EDGE = Math.SQRT1_2;
// Directions are [along the left side, along the right side, up]. Each face: which way it looks, and how its picture runs.
const FACES = [
  { normal: [0, -1, 0], u: [1, 0, 0], v: [0, 0, -1] },
  { normal: [1, 0, 0], u: [0, 1, 0], v: [0, 0, -1] },
  { normal: [0, 1, 0], u: [-1, 0, 0], v: [0, 0, -1] },
  { normal: [-1, 0, 0], u: [0, -1, 0], v: [0, 0, -1] },
  { normal: [0, 0, 1], u: [1, 0, 0], v: [0, 1, 0] },
  { normal: [0, 0, -1], u: [1, 0, 0], v: [0, 1, 0] },
];
const dot = (a, b) => a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
const part = (p, from, to) => Math.min(1, Math.max(0, (p - from) / (to - from)));
/** Goes a little too far and comes back. */
const spring = (t) => 1 + 2.2 * (t - 1) ** 3 + 1.2 * (t - 1) ** 2;

/** Turns a direction around an axis (of length 1). */
function turned(p, axis, angle) {
  const c = Math.cos(angle), s = Math.sin(angle), k = dot(p, axis) * (1 - c), [x, y, z] = p, [a, b, d] = axis;
  return [x * c + (b * z - d * y) * s + a * k, y * c + (d * x - a * z) * s + b * k, z * c + (a * y - b * x) * s + d * k];
}

/** A quarter of a face, in hundredths: the outer corner is round. x and y are 0 or 1, gap is the slit between the layers. */
function quarter(x, y, gap) {
  const [l, r] = x ? [50, 96.5] : [3.5, 50], [t, b] = y ? [50 + gap, 96.5] : [3.5, 50 - gap], q = 3.5;
  const corner = (own, px, py, ax, ay, bx, by) => (own ? `L${ax} ${ay}Q${px} ${py} ${bx} ${by}` : `L${px} ${py}`);
  return `M${(l + r) / 2} ${t}${corner(x && !y, r, t, r - q, t, r, t + q)}${corner(x && y, r, b, r, b - q, r - q, b)}${corner(!x && y, l, b, l + q, b, l, b - q)}${corner(!x && !y, l, t, l, t + q, l + q, t)}Z`;
}

function node(tag, attributes, parent) {
  const element = document.createElementNS(SVG, tag);
  for (const name in attributes) element.setAttribute(name, attributes[name]);
  parent?.append(element);
  return element;
}

/** The eight blocks. draw(open, time) puts them open (0 to about 1) apart. */
function makeBlocks(cube) {
  const holder = node("g", {}, cube.svg), defs = cube.svg.querySelector("defs");
  holder.style.display = "none";
  for (const x of [0, 1]) for (const y of [0, 1]) node("path", { d: quarter(x, y, 2) }, node("clipPath", { id: `quarter-${x}${y}` }, defs));
  cube.layers[0].faces.forEach(({ text }, i) => node("path", { id: `sound-${i}`, d: text.getAttribute("d"), transform: text.getAttribute("transform") }, defs));

  const blocks = [];
  for (const a of [-1, 1]) for (const b of [-1, 1]) for (const z of [-1, 1]) {
    const at = [a, b, z], group = node("g", {}, holder), n = blocks.length;
    const faces = FACES.map(({ normal, u, v }, i) => {
      const outer = dot(at, normal) > 0, x = dot(at, u) > 0 ? 1 : 0, y = dot(at, v) > 0 ? 1 : 0, wall = i < 4;
      const face = node("g", {}, group);
      node("path", { class: "under", d: `M${x * 50} ${y * 50}h50v50h-50Z` }, face);
      const plate = node("path", { d: quarter(x, y, wall ? 2 : 0) }, face);
      const sound = outer && wall ? node("use", { href: `#sound-${i}` }, node("g", { "clip-path": `url(#quarter-${x}${y})` }, face)) : null;
      // From the middle of the block to the corner where the whole face's picture starts.
      const start = [0, 1, 2].map((k) => (outer ? normal[k] * SIDE / 2 : 0) - (u[k] + v[k]) * SIDE / 2 - at[k] * SIDE / 4);
      return { face, plate, sound, normal, u, v, start, colour: i, outer };
    });
    // Each block leans its own way.
    const lean = [[1, 0, 0], [0, 1, 0], [0, 0, 1]][n % 3].map((k, j) => k * 0.8 + at[(j + 1) % 3] * 0.35), long = Math.hypot(...lean);
    blocks.push({ at, group, faces, axis: lean.map((k) => k / long), n });
  }

  return {
    show(yes) {
      holder.style.display = yes ? "" : "none";
      cube.body.style.display = yes ? "none" : "";
    },
    draw(open, time) {
      const yaw = Math.sin(time * 0.9) * 0.22 * Math.min(1, open), c = Math.cos(yaw), s = Math.sin(yaw);
      // On the screen: across, down, and how near it is.
      const seen = ([a, b, z]) => {
        const x = (a + b) * EDGE, y = (a - b) * EDGE, across = x * c - y * s, near = x * s + y * c;
        return [across, near * DOWN - z * UP, near * UP + z * DOWN];
      };
      for (const block of blocks) {
        const own = spring(part(open, block.n * 0.035, 0.75 + block.n * 0.035)), away = SIDE / 4 * (1 + 0.72 * own);
        const angle = own * (0.42 + 0.12 * Math.sin(time * 1.3 + block.n * 1.7));
        const middle = seen(block.at.map((k) => k * away)), float = own * 3 * Math.sin(time * 1.6 + block.n * 2.1);
        block.near = middle[2];
        for (const { face, plate, sound, normal, u, v, start, colour, outer } of block.faces) {
          const visible = seen(turned(normal, block.axis, angle))[2] > 0.01;
          face.style.display = visible ? "" : "none";
          if (!visible) continue;
          const [ux, uy] = seen(turned(u, block.axis, angle)), [vx, vy] = seen(turned(v, block.axis, angle)), [ox, oy] = seen(turned(start, block.axis, angle)), k = SIDE / 100;
          face.setAttribute("transform", `matrix(${[ux * k, uy * k, vx * k, vy * k, 100 + middle[0] + ox, 100 + middle[1] + oy + float].map((number) => number.toFixed(4)).join(" ")})`);
          const wall = cube.palette.faces[colour % 2];
          plate.setAttribute("fill", !outer ? cube.palette.gap : colour === 4 ? "#cdb8ff" : colour === 5 ? cube.palette.gap : wall[0]);
          sound?.setAttribute("fill", wall[1]);
        }
      }
      // The nearest block is drawn last.
      holder.append(...[...blocks].sort((one, other) => one.near - other.near).map(({ group }) => group));
    },
  };
}

export function setUpHero(holder, cube) {
  if (calm.matches) {
    holder.addEventListener("click", () => cube.turnBoth());
    return () => {};
  }
  let blocks, open = 0, target = 0, moving = false, wanted = false, seen = false, timer;
  const wait = (ms) => new Promise((done) => setTimeout(done, ms));

  /** Takes the cube apart (1) or puts it together (0). It can change its mind halfway, and floats for as long as it's apart. */
  async function go(to) {
    target = to;
    if (moving) return;
    moving = true;
    while (cube.busy) await wait(40);
    if (!target) { moving = false; return; }
    cube.busy = true;
    blocks ??= makeBlocks(cube);
    const start = performance.now();
    let before = start;
    await new Promise((done) => {
      const frame = (now) => {
        const step = Math.max(0, now - before) / (target ? 900 : 480);
        before = now;
        open = target ? Math.min(1, open + step) : Math.max(0, open - step);
        blocks.draw(target ? open : ease(open), (now - start) / 1000);
        blocks.show(open > 0);
        open || target ? requestAnimationFrame(frame) : done();
      };
      requestAnimationFrame(frame);
    });
    cube.draw();
    await cube.run(220, (t) => cube.place(0, 0, 0.08 * Math.sin(t * Math.PI)));
    cube.body.removeAttribute("transform");
    cube.busy = moving = false;
    if (target) go(target);
  }

  // By itself it comes apart now and then, and turns in between. It rests while nobody can see it.
  let turns = false;
  const next = (ms) => {
    clearTimeout(timer);
    timer = setTimeout(async () => {
      if (!seen || document.hidden) return next(2000);
      if (!wanted && !moving && !cube.busy) {
        turns = !turns;
        if (!turns) await cube.turnBoth();
        else { go(1); await wait(2400); if (!wanted) go(0); }
      }
      next(6000);
    }, ms);
  };
  new IntersectionObserver(([entry]) => {
    seen = entry.isIntersecting;
    if (!seen && target) { wanted = false; go(0); }
  }).observe(holder);

  const hover = matchMedia("(hover: hover)").matches;
  if (hover) {
    holder.addEventListener("pointerenter", () => { wanted = true; go(1); });
    holder.addEventListener("pointerleave", () => { wanted = false; go(0); });
  }
  holder.addEventListener("click", async () => {
    next(8000);
    if (!hover) {
      if (target) return go(0);
      go(1);
      await wait(3000);
      return go(0);
    }
    // Together, a turn, and apart again.
    go(0);
    while (moving) await wait(40);
    await cube.turnBoth();
    if (wanted) go(1);
  });
  return () => next(900);
}
