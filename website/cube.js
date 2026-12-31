// The Runiyomi cube, drawn from its geometry so both layers can really turn.
// Characters: Zen Maru Gothic, SIL Open Font License (see fonts/OFL.txt).
const GLYPHS = [
  "M50.0 99.9Q42.9 99.6 37.5 97.0Q32.2 94.4 29.3 89.8Q26.4 85.2 26.8 79.1Q27.1 73.9 29.9 69.9Q32.6 66.0 37.4 63.9Q42.2 61.8 48.3 62.3Q57.9 63.0 62.1 68.2Q66.4 73.4 65.4 80.8Q68.6 78.6 70.0 75.2Q71.5 71.8 71.5 67.4Q71.5 63.8 69.2 60.4Q67.0 56.9 62.9 54.7Q58.8 52.4 53.2 52.4Q47.6 52.3 40.9 55.5Q34.2 58.8 26.8 66.4Q24.1 69.1 20.0 69.2Q15.9 69.3 13.4 66.3Q11.2 63.6 11.4 60.1Q11.5 56.6 14.3 54.5Q21.2 49.3 28.4 43.3Q35.5 37.3 42.0 31.5Q48.4 25.7 53.3 21.0Q55.1 19.2 54.5 17.7Q54.0 16.2 51.0 16.7Q46.9 17.3 42.7 17.8Q38.4 18.4 34.0 19.0Q30.6 19.5 27.7 17.3Q24.9 15.2 24.3 11.6Q23.9 8.2 26.0 5.3Q28.1 2.5 31.7 2.1Q34.6 1.6 38.7 1.3Q42.8 0.9 46.9 0.6Q51.1 0.2 54.0 0.1Q61.7 -0.5 66.6 2.3Q71.6 5.2 73.4 9.9Q75.3 14.6 73.8 20.0Q72.4 25.5 67.2 30.2Q65.7 31.7 63.1 34.0Q60.5 36.3 57.3 39.1Q65.7 38.8 72.8 42.1Q79.9 45.4 84.3 51.9Q88.6 58.4 88.6 68.0Q88.6 78.9 83.7 86.3Q78.7 93.6 70.0 97.0Q61.3 100.5 50.0 99.9ZM47.0 84.1Q48.5 84.2 51.3 84.1Q52.7 81.4 51.9 79.1Q51.1 76.9 48.1 76.4Q45.8 75.9 44.2 76.9Q42.5 77.8 42.3 79.5Q42.1 81.6 43.4 82.6Q44.7 83.7 47.0 84.1Z", // ru
  "M14.6 99.9Q10.9 100.5 7.7 98.3Q4.6 96.2 4.0 92.4Q2.7 86.0 2.2 77.6Q1.6 69.2 1.6 59.9Q1.5 50.6 2.0 41.0Q2.5 31.5 3.5 22.9Q4.6 14.2 6.1 7.3Q6.9 3.5 10.1 1.4Q13.4 -0.6 17.1 0.3Q20.8 1.1 22.9 4.3Q25.0 7.4 24.1 11.3Q22.3 19.9 21.1 30.1Q20.0 40.3 19.7 50.8Q19.4 61.3 20.0 71.2Q20.5 81.1 22.0 89.1Q22.6 92.9 20.5 96.0Q18.4 99.1 14.6 99.9ZM65.0 93.6Q48.8 93.6 40.7 87.9Q32.5 82.3 30.3 70.0Q29.7 66.1 31.8 63.0Q34.0 59.8 37.8 59.2Q41.5 58.6 44.6 60.7Q47.7 62.9 48.5 66.7Q49.3 70.9 52.9 73.2Q56.5 75.4 65.8 75.4Q70.5 75.4 75.6 74.7Q80.8 73.9 87.4 72.6Q91.1 71.7 94.2 73.8Q97.4 75.9 98.3 79.7Q99.0 83.4 96.9 86.5Q94.8 89.6 91.1 90.6Q84.2 92.2 77.4 92.9Q70.7 93.6 65.0 93.6ZM43.3 31.8Q39.6 32.4 36.4 30.3Q33.3 28.2 32.5 24.5Q31.8 20.8 33.9 17.6Q36.0 14.3 39.7 13.7Q47.2 12.2 55.7 11.8Q64.3 11.3 72.6 11.6Q80.8 12.0 87.5 13.1Q91.2 13.6 93.3 16.8Q95.4 20.0 94.8 23.7Q94.2 27.7 91.0 29.7Q87.9 31.8 84.2 31.2Q74.7 29.5 63.9 29.7Q53.2 29.8 43.3 31.8Z", // ni
  "M33.8 100.0Q23.0 100.0 16.8 94.5Q10.6 89.0 10.6 80.0Q10.6 71.3 17.0 65.9Q23.4 60.5 35.2 60.5Q36.5 60.5 38.0 60.5Q39.5 60.6 40.9 60.7Q40.6 54.6 40.1 47.4Q39.6 40.2 39.2 32.9Q38.8 25.6 38.5 19.3Q38.2 12.9 38.2 8.5Q38.2 4.9 40.6 2.4Q43.1 0.0 46.6 0.0Q50.1 0.0 52.6 2.4Q55.1 4.9 55.1 8.5Q55.1 11.3 55.3 15.5Q55.4 19.6 55.5 24.6Q58.7 24.0 62.4 23.3Q66.2 22.7 69.8 21.9Q73.4 21.2 76.0 20.6Q79.4 19.7 82.5 21.5Q85.6 23.2 86.3 26.6Q87.3 30.0 85.5 33.0Q83.7 36.0 80.3 36.9Q77.3 37.6 73.1 38.4Q68.9 39.2 64.6 39.8Q60.3 40.4 56.6 40.9Q56.9 47.1 57.3 53.1Q57.7 59.0 57.9 64.0Q65.6 66.1 72.9 69.4Q80.1 72.6 85.8 76.6Q88.7 78.5 89.3 81.9Q89.9 85.4 87.9 88.2Q86.0 91.1 82.6 91.7Q79.1 92.4 76.2 90.4Q68.6 84.8 58.4 81.0Q57.2 90.3 50.8 95.1Q44.3 100.0 33.8 100.0ZM33.9 83.6Q37.9 83.6 39.7 82.1Q41.6 80.6 41.7 76.6Q39.9 76.3 38.1 76.2Q36.3 76.1 34.5 76.1Q30.9 76.1 29.3 77.1Q27.7 78.1 27.7 80.0Q27.7 83.6 33.9 83.6Z", // yo
  "M48.1 95.2Q45.6 92.9 45.3 89.4Q45.0 85.8 47.5 83.3Q51.9 78.9 55.6 72.9Q59.3 66.8 62.2 60.3Q58.4 59.4 54.8 58.6Q51.2 57.9 47.7 57.4Q39.8 74.3 28.4 80.3Q23.8 82.7 18.9 83.1Q14.0 83.5 9.6 81.8Q5.3 80.1 2.7 76.3Q0.0 72.4 0.0 66.3Q0.0 59.4 3.9 53.9Q7.8 48.3 15.9 45.1Q23.9 41.8 36.4 41.5Q37.4 38.4 38.5 34.7Q39.5 31.1 40.4 26.9Q41.6 22.0 39.8 20.2Q37.9 18.4 32.9 19.2Q30.7 19.5 27.5 20.0Q24.3 20.4 22.0 20.7Q18.5 20.9 15.9 18.6Q13.3 16.4 13.0 12.8Q12.8 9.3 15.0 6.7Q17.2 4.0 20.8 3.8Q22.6 3.6 25.0 3.4Q27.5 3.2 29.8 3.0Q32.2 2.7 33.6 2.7Q47.4 1.8 53.3 7.7Q59.2 13.5 57.0 26.8Q56.2 31.0 55.3 35.0Q54.3 39.0 53.3 42.7Q56.7 43.1 60.2 43.8Q63.7 44.4 67.2 45.3Q68.0 42.0 68.4 38.8Q68.9 35.5 69.0 32.6Q69.2 29.1 71.4 26.6Q73.6 24.2 77.2 24.1Q80.8 24.1 83.3 26.5Q85.8 28.9 85.5 32.5Q85.2 40.6 82.9 49.7Q86.0 50.7 89.0 51.8Q91.9 52.9 94.7 54.0Q98.0 55.4 99.3 58.6Q100.6 61.9 99.4 65.1Q98.0 68.3 94.8 69.7Q91.6 71.2 88.3 69.7Q85.8 68.4 83.2 67.4Q80.6 66.3 77.9 65.3Q74.4 74.3 69.7 82.1Q65.0 89.9 60.0 94.6Q57.5 97.1 54.1 97.4Q50.7 97.6 48.1 95.2ZM21.4 66.2Q23.5 64.9 25.6 62.8Q27.7 60.6 29.7 57.1Q23.1 57.9 20.0 59.9Q16.8 61.9 16.7 64.3Q16.6 66.2 17.8 66.8Q19.1 67.5 21.4 66.2Z", // mi
];
const PALETTES = {
  light: { faces: [["#111111", "#ffffff"], ["#7c3aed", "#ffffff"]], gap: "#4c1d95" },
  dark: { faces: [["#ffffff", "#111111"], ["#7c3aed", "#ffffff"]], gap: "#4c1d95" },
  purple: { faces: [["#111111", "#ffffff"], ["#ffffff", "#7c3aed"]], gap: "#4c1d95" },
};
const HALVES = ["M7 3.5H93A3.5 3.5 0 0 1 96.5 7V48H3.5V7A3.5 3.5 0 0 1 7 3.5Z", "M3.5 52H96.5V93A3.5 3.5 0 0 1 93 96.5H7A3.5 3.5 0 0 1 3.5 93Z"];
const SVG = "http://www.w3.org/2000/svg", QUARTER = Math.PI / 2;
const SIGNS = {
  tick: "M20 52L42 74L82 28",
  bang: "M50 14V58M50 80V81",
  zed: "M28 24H72L28 76H72",
};
let count = 0;

function node(tag, attributes, parent) {
  const element = document.createElementNS(SVG, tag);
  for (const name in attributes) element.setAttribute(name, attributes[name]);
  parent?.append(element);
  return element;
}

/** A point on the turning circle, seen from above at the cube's angle. */
const corner = (angle, radius, y) => [100 + radius * Math.cos(angle), y + radius * 0.5774 * Math.sin(angle)];
const diamond = (turn, radius, y) => "M" + [0, 1, 2, 3].map((i) => corner(turn + i * QUARTER, radius, y).map((n) => n.toFixed(1)).join(" ")).join("L") + "Z";
export const ease = (t) => (t < 0.5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2);

export const calm = matchMedia("(prefers-reduced-motion: reduce)");

export class Cube {
  /** turns: quarter turns of the top and the bottom layer. */
  constructor(holder, palette = "light", turns = [0, 0]) {
    this.turns = [...turns];
    this.sway = 0;
    this.busy = false;
    this.lift = 0; // How far the top is off the bottom: 1 is half the cube's height.
    this.papers = []; // Heights of the sheets of paper between the halves.
    const id = `cube${count++}`;
    this.svg = node("svg", { viewBox: "14 2 172 196", "aria-hidden": "true" });
    const defs = node("defs", {}, this.svg);
    HALVES.forEach((d, i) => node("path", { d }, node("clipPath", { id: `${id}-${i}` }, defs)));
    this.body = node("g", {}, this.svg);
    this.layers = [1, 0].map((half) => {
      const group = node("g", {}, this.body);
      const faces = GLYPHS.map((glyph) => {
        const face = node("g", {}, group);
        const side = node("path", { d: HALVES[half] }, face);
        const text = node("path", { d: glyph, transform: "translate(13 13) scale(.74)" }, node("g", { "clip-path": `url(#${id}-${half})` }, face));
        return { face, side, text };
      });
      const cap = node("path", half ? {} : { "stroke-width": 4, "stroke-linejoin": "round", stroke: "#cdb8ff", fill: "#cdb8ff" }, group);
      return { half, faces, cap };
    });
    const [bottom, top] = this.layers.map(({ cap }) => cap.parentNode);
    this.top = top;
    this.paper = node("g", { fill: "#fff", stroke: "#4c1d95", "stroke-width": 1.5, "stroke-linejoin": "round" });
    bottom.after(this.paper);
    // Lies on the lid, seen at the cube's angle.
    this.mark = node("path", { transform: "matrix(.733 0 0 .423 63.35 32.84)", fill: "none", stroke: "#111", "stroke-width": 13, "stroke-linecap": "round", "stroke-linejoin": "round", pathLength: 1 }, top);
    this.use(palette);
    holder.replaceChildren(this.svg);
  }

  use(palette) {
    this.palette = PALETTES[palette];
    this.draw();
  }

  draw() {
    const open = this.lift > 0.01 || Math.abs(this.turns[0] - this.turns[1]) % 1 > 0.001;
    for (const { half, faces, cap } of this.layers) {
      const turn = this.turns[half] * QUARTER + this.sway;
      faces.forEach(({ face, side, text }, index) => {
        const from = corner(Math.PI - index * QUARTER + turn, 79.67, 54), to = corner(Math.PI - (index + 1) * QUARTER + turn, 79.67, 54);
        const visible = to[0] - from[0] > 0.5;
        face.style.display = visible ? "" : "none";
        if (!visible) return;
        face.setAttribute("transform", `matrix(${(to[0] - from[0]) / 100} ${(to[1] - from[1]) / 100} 0 .92 ${from[0]} ${from[1]})`);
        const [back, front] = this.palette.faces[index % 2];
        side.setAttribute("fill", back);
        text.setAttribute("fill", front);
      });
      cap.setAttribute("d", half ? (open ? diamond(turn, 74.1, 101.4) : "") : diamond(turn, 71.7, 54));
      if (half) cap.setAttribute("fill", this.palette.gap);
    }
    this.top.setAttribute("transform", `translate(0 ${-46 * this.lift})`);
    while (this.paper.childElementCount < this.papers.length) node("path", {}, this.paper);
    [...this.paper.children].forEach((sheet, i) => sheet.setAttribute("d", i < this.papers.length ? diamond(this.turns[1] * QUARTER, 59, 100 - 46 * this.papers[i]) : ""));
  }

  /** Draws a sign on the lid. part: how much of the line is there, from 0 to 1. */
  sign(name, part = 1) {
    this.mark.setAttribute("d", name && part > 0.02 ? SIGNS[name] : "");
    this.mark.setAttribute("stroke-dasharray", `${part} 2`);
  }

  /** Moves the whole cube by x and y and presses it onto the ground, by 0 to 1. */
  place(x, y, press = 0) {
    this.body.setAttribute("transform", `translate(${100 + x} ${192 + y}) scale(${1 + press * 0.6} ${1 - press}) translate(-100 -192)`);
  }

  /** Turns one layer a quarter: slow, fast, slow, then a small squash as it lands. */
  async turn(half) {
    if (calm.matches) {
      this.turns[half] = Math.round(this.turns[half] + 1);
      return this.draw();
    }
    const start = this.turns[half];
    await this.run(600, (t) => { this.turns[half] = start + ease(t); this.draw(); });
    this.turns[half] = Math.round(start + 1);
    this.draw();
    await this.run(220, (t) => this.place(0, 0, 0.06 * Math.sin(t * Math.PI)));
    this.body.removeAttribute("transform");
  }

  /** The top turns, the name breaks, the bottom follows and it reads again. */
  async turnBoth() {
    if (this.busy) return;
    this.busy = true;
    await this.turn(0);
    await this.turn(1);
    this.busy = false;
  }

  /** A small jump for joy. */
  async hop() {
    if (calm.matches || this.busy) return;
    this.busy = true;
    await this.run(420, (t) => this.place(0, -14 * Math.sin(t * Math.PI)));
    await this.run(220, (t) => this.place(0, 0, 0.07 * Math.sin(t * Math.PI)));
    this.body.removeAttribute("transform");
    this.busy = false;
  }

  /** The lid lifts, sheets of paper drop in, and it shuts. */
  async download() {
    if (calm.matches || this.busy) return;
    this.busy = true;
    await this.run(2300, (t) => {
      const at = t * 2.3, part = (from, to) => ease(Math.min(1, Math.max(0, (at - from) / (to - from))));
      this.lift = 0.95 * (part(0, 0.45) - part(1.75, 2.05));
      this.papers = at < 2.05 ? [0.4, 0.75, 1.1].filter((from) => at > from).map((from, i) => 1.75 - (1.72 - i * 0.05) * Math.min(1, (at - from) / 0.4) ** 2) : [];
      this.draw();
      this.place(0, 0, at > 2.05 ? 0.05 * Math.sin(((at - 2.05) / 0.25) * Math.PI) : 0);
    });
    this.lift = 0;
    this.papers = [];
    this.draw();
    this.body.removeAttribute("transform");
    this.busy = false;
  }

  get solved() {
    return (this.turns[0] - this.turns[1]) % 4 === 0;
  }

  run(length, step) {
    return new Promise((done) => {
      const start = performance.now();
      const frame = (now) => {
        const t = Math.min(1, Math.max(0, (now - start) / length));
        step(t);
        t < 1 ? requestAnimationFrame(frame) : done();
      };
      requestAnimationFrame(frame);
    });
  }
}
