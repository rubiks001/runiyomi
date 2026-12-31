// The cube at the top of the home page is a small puzzle. It turns slowly by itself. It can be grabbed and thrown, its blocks
// give way under the pointer, and a tap bursts it: the blocks land in the wrong places, and then it solves itself.
import { calm, ease } from "./cube.js";

const SVG = "http://www.w3.org/2000/svg";
const SIDE = 112.67; // The cube's edge. From the angle of cube.js it's 79.67 across and 92 down.
const TILT = Math.asin(1 / Math.sqrt(3)); // How far we look down on it there.
const EDGE = Math.SQRT1_2;
const AXES = [[1, 0, 0], [0, 1, 0], [0, 0, 1]];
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
const wait = (ms) => new Promise((done) => setTimeout(done, ms));

/** Turns a direction around an axis (of length 1). */
function turned(p, axis, angle) {
  if (!angle) return p;
  const c = Math.cos(angle), s = Math.sin(angle), k = dot(p, axis) * (1 - c), [x, y, z] = p, [a, b, d] = axis;
  return [x * c + (b * z - d * y) * s + a * k, y * c + (d * x - a * z) * s + b * k, z * c + (a * y - b * x) * s + d * k];
}

/** A quarter of a face, in hundredths: the outer corner is round. x and y are 0 or 1, gap is the slit between the layers. */
function quarter(x, y, gap) {
  const over = 0.4; // Neighbours overlap a little, so no line shows between them.
  const [l, r] = x ? [50 - over, 96.5] : [3.5, 50 + over], [t, b] = y ? [50 + (gap || -over), 96.5] : [3.5, 50 - (gap || -over)], q = 3.5;
  const corner = (own, px, py, ax, ay, bx, by) => (own ? `L${ax} ${ay}Q${px} ${py} ${bx} ${by}` : `L${px} ${py}`);
  return `M${(l + r) / 2} ${t}${corner(x && !y, r, t, r - q, t, r, t + q)}${corner(x && y, r, b, r, b - q, r - q, b)}${corner(!x && y, l, b, l + q, b, l, b - q)}${corner(!x && !y, l, t, l, t + q, l + q, t)}Z`;
}

function node(tag, attributes, parent) {
  const element = document.createElementNS(SVG, tag);
  for (const name in attributes) element.setAttribute(name, attributes[name]);
  parent?.append(element);
  return element;
}

/** The eight blocks, drawn over the hidden cube. */
function makeBlocks(cube) {
  const holder = node("g", {}, cube.svg), defs = cube.svg.querySelector("defs");
  for (const x of [0, 1]) for (const y of [0, 1]) node("path", { d: quarter(x, y, 2) }, node("clipPath", { id: `quarter-${x}${y}` }, defs));
  cube.layers[0].faces.forEach(({ text }, i) => node("path", { id: `sound-${i}`, d: text.getAttribute("d"), transform: text.getAttribute("transform") }, defs));
  const blocks = [];
  for (const a of [-1, 1]) for (const b of [-1, 1]) for (const z of [-1, 1]) {
    const home = [a, b, z], group = node("g", {}, holder), n = blocks.length;
    const faces = FACES.map(({ normal, u, v }, i) => {
      const outer = dot(home, normal) > 0, x = dot(home, u) > 0 ? 1 : 0, y = dot(home, v) > 0 ? 1 : 0, wall = i < 4;
      const face = node("g", {}, group);
      node("path", { class: "under", d: `M${x * 50} ${y * 50}h50v50h-50Z` }, face);
      const plate = node("path", { d: quarter(x, y, wall ? 2 : 0) }, face);
      const sound = outer && wall ? node("use", { href: `#sound-${i}` }, node("g", { "clip-path": `url(#quarter-${x}${y})` }, face)) : null;
      // From the middle of the block to the corner where the whole face's picture starts.
      const start = [0, 1, 2].map((k) => (outer ? normal[k] * SIDE / 2 : 0) - (u[k] + v[k]) * SIDE / 2 - home[k] * SIDE / 4);
      return { face, plate, sound, normal, u, v, start, colour: i, outer };
    });
    // Each block leans its own way.
    const lean = AXES[n % 3].map((k, j) => k * 0.8 + home[(j + 1) % 3] * 0.35), long = Math.hypot(...lean);
    // turn: the three directions after the puzzle's moves. out and tip: how far it's away and leaning, each on a spring.
    blocks.push({ n, home, group, faces, axis: lean.map((k) => k / long), turn: AXES, out: 0, tip: 0, outSpeed: 0, tipSpeed: 0, x: 100, y: 100 });
  }
  return { holder, blocks };
}

export function setUpHero(holder, cube) {
  if (calm.matches) {
    holder.addEventListener("click", () => cube.turnBoth());
    return { begin() {}, draw() {}, land() {} };
  }
  const { holder: whole, blocks } = makeBlocks(cube), hover = matchMedia("(hover: hover)").matches;
  cube.body.style.display = "none";
  let yaw = 0, spin = 0, pitch = 0, height = 0, fall = 0; // The view, and a hop.
  let move = null, spread = 0, playing = false, begun = false;
  let pointer = null, held = null, seen = false, running = false, before = 0, order = "";

  const turnedBy = (turn, p) => [0, 1, 2].map((k) => p[0] * turn[0][k] + p[1] * turn[1][k] + p[2] * turn[2][k]);
  const inMove = (block) => move && dot(turnedBy(block.turn, block.home), AXES[move.axis]) * move.side > 0;

  function draw() {
    const c = Math.cos(yaw), s = Math.sin(yaw), down = Math.sin(TILT + pitch), up = Math.cos(TILT + pitch), k = SIDE / 100;
    // On the screen: across, down, and how near it is.
    const view = ([a, b, z]) => {
      const x = (a + b) * EDGE, y = (a - b) * EDGE, near = x * s + y * c;
      return [x * c - y * s, near * down - z * up, near * up + z * down];
    };
    const open = move || spread || blocks.some(({ out, tip }) => Math.abs(out) > 0.004 || Math.abs(tip) > 0.004);
    const side = move ? Math.sign(view(AXES[move.axis])[2]) * move.side : 0;
    for (const block of blocks) {
      const moves = inMove(block), place = (p) => (moves ? turned(p, AXES[move.axis], move.angle) : p);
      const middle = view(place(turnedBy(block.turn, block.home).map((q) => q * SIDE / 4 * (1 + block.out))));
      const own = (p) => view(place(turned(turnedBy(block.turn, p), block.axis, block.tip)));
      block.x = 100 + middle[0];
      block.y = 100 + middle[1] - height;
      // Two layers that turn against each other never cross, so the nearer layer goes on top.
      block.near = middle[2] + (move && !spread ? (moves ? side : -side) * 500 : 0);
      for (const { face, plate, sound, normal, u, v, start, colour, outer } of block.faces) {
        const visible = (outer || open) && own(normal)[2] > 0.01;
        face.style.display = visible ? "" : "none";
        if (!visible) continue;
        const [ux, uy] = own(u), [vx, vy] = own(v), [ox, oy] = own(start), wall = cube.palette.faces[colour % 2];
        face.setAttribute("transform", `matrix(${[ux * k, uy * k, vx * k, vy * k, block.x + ox, block.y + oy].map((number) => number.toFixed(3)).join(" ")})`);
        plate.setAttribute("fill", !outer ? cube.palette.gap : colour > 3 ? "#cdb8ff" : wall[0]);
        sound?.setAttribute("fill", wall[1]);
      }
    }
    // The nearest block is drawn last.
    const sorted = [...blocks].sort((one, other) => one.near - other.near), now = sorted.map(({ n }) => n).join("");
    if (now !== order) whole.append(...sorted.map(({ group }) => group));
    order = now;
  }

  function step(time) {
    // By itself it turns slowly, and slower while someone is looking for a block to push.
    const idle = pointer ? 0.15 : 0.45;
    if (!held) {
      spin += (idle * (spin < 0 ? -1 : 1) - spin) * Math.min(1, time * 1.4);
      yaw += spin * time;
      pitch += -pitch * Math.min(1, time * 2.2);
    }
    if (height > 0 || fall) {
      fall -= 900 * time;
      height += fall * time;
      if (height <= 0) { height = 0; fall = fall < -90 ? -fall * 0.35 : 0; }
    }
    if (move) {
      move.at = Math.min(1, move.at + time * 1000 / move.ms);
      move.angle = move.way * ease(move.at) * Math.PI / 2;
      if (move.at === 1) {
        const { axis, way, done } = move;
        for (const block of blocks.filter(inMove)) block.turn = block.turn.map((p) => turned(p, AXES[axis], way * Math.PI / 2).map(Math.round));
        move = null;
        done();
      }
    }
    for (const block of blocks) {
      const touch = pointer && !held ? Math.max(0, 1 - Math.hypot(pointer.x - block.x, pointer.y - block.y) / 52) : 0;
      const out = spread ? spread + (block.n * 5 % 8) * 0.035 : touch * 0.55, tip = spread ? 0.45 + (block.n * 3 % 8) * 0.06 : touch * 0.3;
      block.outSpeed += ((out - block.out) * 95 - block.outSpeed * 10.5) * time;
      block.tipSpeed += ((tip - block.tip) * 80 - block.tipSpeed * 9) * time;
      block.out = Math.max(-0.02, block.out + block.outSpeed * time);
      block.tip += block.tipSpeed * time;
    }
  }

  function frame(now) {
    if (!seen) { running = false; return; }
    requestAnimationFrame(frame);
    // On phones the slow turning needs only half the frames, which saves battery.
    const busy = held || move || spread || height || blocks.some(({ outSpeed }) => Math.abs(outSpeed) > 0.02) || Math.abs(spin) > 0.6;
    if (!hover && !busy && now - before < 30) return;
    step(Math.min(0.04, Math.max(0, now - before) / 1000));
    before = now;
    draw();
  }
  function run() {
    if (running || !seen || !begun) return;
    running = true;
    before = performance.now();
    requestAnimationFrame(frame);
  }

  /** One turn of the puzzle: a layer (axis and side) goes a quarter one way (1 or -1). */
  const layer = (axis, side, way, ms) => new Promise((done) => { move = { axis, side, way, ms, at: 0, angle: 0, done }; });

  async function burst({ x, y } = { x: 100, y: 100 }) {
    // Every tap kicks the blocks, the nearest the hardest.
    for (const block of blocks) {
      const close = Math.max(0, 1 - Math.hypot(x - block.x, y - block.y) / 110);
      block.outSpeed += 3 + 6 * close;
      block.tipSpeed += (Math.random() - 0.5) * 16;
    }
    spin += spin < 0 ? -1.6 : 1.6;
    if (playing) return;
    playing = true;
    spread = 0.62;
    await wait(420);
    const moves = [];
    for (let i = 0; i < 3; i++) {
      const last = moves.at(-1)?.[0], axis = (last === undefined ? Math.floor(Math.random() * 3) : last + 1 + Math.floor(Math.random() * 2)) % 3;
      moves.push([axis, Math.random() < 0.5 ? 1 : -1, Math.random() < 0.5 ? 1 : -1]);
      await layer(...moves[i], 240);
    }
    spread = 0;
    await wait(650);
    for (const [axis, side, way] of moves.reverse()) { await layer(axis, side, -way, 330); await wait(60); }
    fall = 170;
    playing = false;
  }

  /** The cube's own move: the top turns, the name breaks, the bottom follows and it reads again. */
  async function fidget() {
    playing = true;
    await layer(2, 1, 1, 480);
    await wait(120);
    await layer(2, -1, 1, 480);
    playing = false;
  }

  const at = (event) => {
    const box = cube.svg.getBoundingClientRect(), scale = 172 / box.width;
    return { x: 14 + (event.clientX - box.left) * scale, y: 2 + (event.clientY - box.top) * scale };
  };
  holder.addEventListener("pointermove", (event) => {
    if (event.pointerType !== "touch") pointer = at(event);
    if (!held || held.id !== event.pointerId) return;
    const now = performance.now(), x = event.clientX - held.x, y = event.clientY - held.y, time = Math.max(8, now - held.at) / 1000;
    held.way += Math.hypot(x, y);
    if (held.way < 6) return;
    yaw -= x * 0.011;
    spin = Math.max(-9, Math.min(9, spin * 0.6 - x * 0.011 / time * 0.4));
    if (event.pointerType !== "touch") pitch = Math.max(-0.5, Math.min(0.75, pitch + y * 0.006));
    Object.assign(held, { x: event.clientX, y: event.clientY, at: now });
  });
  let dragged = false;
  holder.addEventListener("pointerdown", (event) => {
    held = { id: event.pointerId, x: event.clientX, y: event.clientY, at: performance.now(), way: 0 };
    dragged = false;
  });
  const release = (event) => {
    if (held?.id !== event.pointerId) return;
    dragged = held.way >= 6;
    if (performance.now() - held.at > 90) spin *= 0.2; // It was held still before letting go.
    held = null;
  };
  addEventListener("pointerup", release);
  addEventListener("pointercancel", release);
  holder.addEventListener("pointerdown", (event) => { if (event.pointerType !== "touch") holder.setPointerCapture(event.pointerId); });
  holder.addEventListener("pointerleave", () => { pointer = null; });
  holder.addEventListener("click", (event) => {
    if (dragged && event.detail) return;
    touched = performance.now();
    burst(event.detail ? at(event) : undefined);
  });
  holder.addEventListener("keydown", (event) => {
    const way = { ArrowLeft: 1, ArrowRight: -1 }[event.key];
    if (!way) return;
    event.preventDefault();
    spin = way * 5;
  });

  // Left alone, it shows what it can do now and then. It rests while nobody can see it.
  let touched = 0, turns = 0;
  setInterval(() => {
    if (!begun || !running || playing || held || pointer || document.hidden || performance.now() - touched < 5000) return;
    ++turns % 3 === 1 ? burst() : fidget();
  }, 6000);
  new IntersectionObserver(([entry]) => { seen = entry.isIntersecting; run(); }).observe(holder);
  draw();

  return {
    draw,
    begin() { begun = true; run(); },
    land() { begun = true; run(); fall = 190; },
  };
}
