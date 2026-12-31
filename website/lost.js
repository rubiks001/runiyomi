import { Cube } from "./cube.js";

const cube = new Cube(document.getElementById("cube"), "purple", [2, 0]);
const hint = document.getElementById("hint"), buttons = [document.getElementById("top"), document.getElementById("bottom")];

const lines = document.getElementById("lines");
for (let i = 0; i < 56; i++) {
  const angle = ((i + Math.random() * 0.7) / 56) * Math.PI * 2, width = 0.006 + Math.random() * 0.016, inner = 175 + Math.random() * 45;
  const at = (a, r) => `${(200 + Math.cos(a) * r).toFixed(1)} ${(200 + Math.sin(a) * r).toFixed(1)}`;
  const ray = document.createElementNS("http://www.w3.org/2000/svg", "path");
  ray.setAttribute("d", `M${at(angle, inner)}L${at(angle - width, 420)}L${at(angle + width, 420)}Z`);
  lines.append(ray);
}

hint.hidden = false;
buttons.forEach((button, half) => {
  button.hidden = false;
  button.addEventListener("click", async () => {
    if (cube.busy) return;
    cube.busy = true;
    await cube.turn(half);
    cube.busy = false;
    hint.textContent = cube.solved ? "It reads again. The page is still missing, though." : "Not yet. Turn the halves until they match.";
  });
});
