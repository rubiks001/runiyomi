// The picture above a message, one for each look. The app draws the same in MessageLooks.kt, so a change here belongs there too.
import { calm, Cube } from "./cube.js";
import { make } from "./make.js";

const TAU = Math.PI * 2, GOLD = "#ffd166", PINK = "#ff8fab", LILAC = "#c4b5fd", MINT = "#7ce0c3", PURPLE = "#7c3aed";
/** Always the same number for the same i, from 0 to 1. */
const some = (i) => { const n = Math.sin(i * 12.9898 + 4.1) * 43758.5453; return n - Math.floor(n); };
const sky = (c, w, h, from, to) => { const fill = c.createLinearGradient(0, 0, 0, h); fill.addColorStop(0, from); fill.addColorStop(1, to); c.fillStyle = fill; c.fillRect(0, 0, w, h); };

const PAINT = {
  newyear(c, w, h, t) {
    sky(c, w, h, "#130a2a", "#4c1d95");
    c.fillStyle = "#fff";
    for (let i = 0; i < 34; i++) { c.globalAlpha = 0.25 + 0.6 * Math.abs(Math.sin(t * (0.6 + some(i)) + i)); c.beginPath(); c.arc(some(i + 50) * w, some(i + 90) * h, h * (0.004 + 0.006 * some(i + 7)), 0, TAU); c.fill(); }
    c.lineCap = "round";
    [[0.17, 0.36, GOLD], [0.83, 0.3, PINK], [0.33, 0.24, LILAC], [0.7, 0.58, MINT], [0.1, 0.72, PINK]].forEach(([x, y, color], i) => {
      const p = ((t + i * 0.72) % 3.6) / 2.4;
      if (p >= 1) return;
      c.strokeStyle = c.fillStyle = color;
      if (p < 0.25) { const up = p / 0.25, at = h + (y * h - h) * (1 - (1 - up) ** 2); c.globalAlpha = 0.8; c.lineWidth = h * 0.011; c.beginPath(); c.moveTo(x * w, at); c.lineTo(x * w, at + h * 0.09 * (1 - up)); c.stroke(); return; }
      const open = (p - 0.25) / 0.75, far = h * 0.27 * (1 - (1 - open) ** 3), fall = h * 0.07 * open * open;
      c.globalAlpha = Math.min(1, 2 * (1 - open)); c.lineWidth = h * 0.014 * (1 - 0.5 * open);
      for (let ray = 0; ray < 14; ray++) { const a = (ray / 14) * TAU + i, near = far * (0.55 + 0.35 * open); c.beginPath(); c.moveTo(x * w + near * Math.cos(a), y * h + near * Math.sin(a) + fall); c.lineTo(x * w + far * Math.cos(a), y * h + far * Math.sin(a) + fall); c.stroke(); }
    });
  },
  release(c, w, h, t) {
    sky(c, w, h, "#8b5cf6", "#5b21b6");
    const far = Math.hypot(w, h);
    c.fillStyle = "#fff";
    for (let ray = 0; ray < 12; ray++) { const a = (ray / 12) * TAU + t * 0.14; c.globalAlpha = 0.1; c.beginPath(); c.moveTo(w / 2, h * 0.55); c.lineTo(w / 2 + far * Math.cos(a), h * 0.55 + far * Math.sin(a)); c.lineTo(w / 2 + far * Math.cos(a + TAU / 24), h * 0.55 + far * Math.sin(a + TAU / 24)); c.fill(); }
    for (let ring = 0; ring < 3; ring++) { const p = (t * 0.32 + ring / 3) % 1; c.globalAlpha = 0.45 * (1 - p); c.strokeStyle = "#fff"; c.lineWidth = h * 0.012; c.beginPath(); c.arc(w / 2, h * 0.55, h * (0.28 + 0.75 * p), 0, TAU); c.stroke(); }
  },
  party(c, w, h, t) {
    sky(c, w, h, "#f1edfb", "#ddd0fb");
    for (let i = 0; i < 46; i++) {
      const p = (t * (0.1 + 0.09 * some(i)) + some(i + 30)) % 1, x = some(i + 60) * w + Math.sin(t * 1.4 + i) * h * 0.05, size = h * (0.03 + 0.025 * some(i + 9));
      c.save(); c.translate(x, (p * 1.2 - 0.1) * h); c.rotate(t * (1 + some(i + 3)) + i); c.fillStyle = [PURPLE, PINK, GOLD, MINT, LILAC][i % 5]; c.globalAlpha = 1; c.fillRect(-size / 2, (-size / 2) * Math.cos(t * 3 + i), size, size * Math.cos(t * 3 + i)); c.restore();
    }
  },
  thanks(c, w, h, t) {
    sky(c, w, h, "#fde4ec", "#eadffb");
    for (let i = 0; i < 16; i++) {
      const p = (t * (0.07 + 0.06 * some(i)) + some(i + 20)) % 1, s = h * (0.045 + 0.055 * some(i + 5)), x = ((i + 0.5) / 16) * w + Math.sin(t + i) * h * 0.05, y = (1.12 - p * 1.25) * h;
      c.globalAlpha = Math.min(1, 4 * p, 4 * (1 - p)) * 0.9; c.fillStyle = i % 3 ? PINK : PURPLE;
      c.beginPath(); c.moveTo(x, y + s); c.bezierCurveTo(x - s * 1.6, y - s * 0.1, x - s * 0.8, y - s * 1.1, x, y - s * 0.3); c.bezierCurveTo(x + s * 0.8, y - s * 1.1, x + s * 1.6, y - s * 0.1, x, y + s); c.fill();
    }
  },
  notice(c, w, h, t) {
    sky(c, w, h, "#fff4d6", "#ffe3a3");
    for (let ring = 0; ring < 4; ring++) { const p = (t * 0.25 + ring / 4) % 1; c.globalAlpha = 0.5 * (1 - p); c.strokeStyle = "#f59e0b"; c.lineWidth = h * 0.03; c.beginPath(); c.arc(w / 2, h * 0.55, h * (0.25 + 0.95 * p), 0, TAU); c.stroke(); }
  },
};

/** A moving picture of this look. It only moves while it can be seen, and stands still for people who want that. */
export function picture(look, withCube) {
  const canvas = make("canvas"), box = make("div", { className: "look-art" }, canvas), paint = PAINT[look];
  box.ariaHidden = "true";
  if (withCube) { const holder = make("span"); box.append(holder); new Cube(holder); }
  if (!paint) { canvas.remove(); return box; }
  const c = canvas.getContext("2d");
  let began, next;
  const frame = (now) => {
    if (!canvas.isConnected) return;
    const { clientWidth: w, clientHeight: h } = canvas, sharp = Math.min(2, devicePixelRatio);
    if (canvas.width !== Math.round(w * sharp)) { canvas.width = Math.round(w * sharp); canvas.height = Math.round(h * sharp); }
    c.setTransform(sharp, 0, 0, sharp, 0, 0);
    c.globalAlpha = 1;
    began ??= now;
    paint(c, w, h, calm.matches ? 1.9 : (now - began) / 1000 + 1.2);
    if (!calm.matches) next = requestAnimationFrame(frame);
  };
  new IntersectionObserver(([{ isIntersecting }]) => { cancelAnimationFrame(next); if (isIntersecting) next = requestAnimationFrame(frame); }).observe(canvas);
  return box;
}
