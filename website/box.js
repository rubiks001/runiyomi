// The day and night switch. The ink starts at the box, falls in drips and turns what it passes dark.
import { calm } from "./cube.js";

const root = document.documentElement, SVG = "http://www.w3.org/2000/svg";

function save(theme) {
  try { localStorage.setItem("theme", theme); } catch { /* It then lasts until the page closes. */ }
}

/** The dark area at progress t (0 to 1): a wavy edge that starts under the box and is ahead there. */
function inkPath(t, box, drips) {
  const width = innerWidth, height = innerHeight, step = width / (drips.length - 1);
  const reach = Math.max(box.x, width - box.x);
  const points = drips.map((drip, i) => {
    const x = i * step, late = (Math.abs(x - box.x) / reach) * 0.38 + drip * 0.16;
    return [x, Math.max(-20, box.y + ((t * 1.62 - late) / 1.06) * (height + 40 - box.y) - box.y * (1 - Math.min(1, t * 8)))];
  });
  let path = `M-20 -20L-20 ${points[0][1].toFixed(1)}L0 ${points[0][1].toFixed(1)}`;
  for (let i = 1; i < points.length; i++) {
    const [ax, ay] = points[i - 1], [bx, by] = points[i], middle = ((ax + bx) / 2).toFixed(1);
    path += `C${middle} ${ay.toFixed(1)} ${middle} ${by.toFixed(1)} ${bx.toFixed(1)} ${by.toFixed(1)}`;
  }
  return `${path}L${width + 20} ${points.at(-1)[1].toFixed(1)}L${width + 20} -20Z`;
}

export function setUpBox(button, onChange) {
  let busy = false;
  const label = () => {
    const dark = root.dataset.theme === "dark";
    button.setAttribute("aria-label", dark ? "Switch to light mode" : "Switch to dark mode");
  };
  label();
  button.hidden = false;
  onChange(root.dataset.theme);

  button.addEventListener("click", async () => {
    if (busy) return;
    const next = root.dataset.theme === "dark" ? "light" : "dark";
    const apply = () => { root.dataset.theme = next; label(); onChange(next); };
    save(next);
    if (calm.matches || !document.startViewTransition) return apply();

    busy = true;
    const { left, top, width, height } = button.getBoundingClientRect(), box = { x: left + width / 2, y: top + height / 2 };
    const drips = Array.from({ length: Math.max(9, Math.round(innerWidth / 55)) }, (_, i) => (i % 2 ? 0.55 : 0) + Math.random() * 0.45);
    const ink = document.createElementNS(SVG, "svg"), line = document.createElementNS(SVG, "path");
    ink.setAttribute("class", "ink"); ink.append(line);
    const draw = (t) => {
      const path = inkPath(t, box, drips);
      line.setAttribute("d", path);
      root.style.setProperty("--ink", `path("${path}")`);
    };
    const falls = next === "dark", length = falls ? 1300 : 1000;
    root.dataset.ink = falls ? "falls" : "rises";
    button.classList.add("open");
    draw(falls ? 0 : 1);
    try {
      const change = document.startViewTransition(() => { document.body.append(ink); apply(); });
      await change.ready;
      const start = performance.now();
      await new Promise((done) => {
        const frame = (now) => {
          const t = Math.min(1, Math.max(0, (now - start) / length));
          draw(falls ? t : 1 - t);
          t < 1 ? requestAnimationFrame(frame) : done();
        };
        requestAnimationFrame(frame);
      });
      change.skipTransition();
    } catch { /* The colours have changed all the same. */ }
    ink.remove();
    button.classList.remove("open");
    delete root.dataset.ink;
    root.style.removeProperty("--ink");
    busy = false;
  });
}
