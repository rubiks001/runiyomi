import { calm } from "./cube.js";

const icon = (path) => `<svg viewBox="0 0 24 24" aria-hidden="true"><path d="${path}"/></svg>`;

/**
 * Opens the pictures of the layouts large, one next to the other. Without this script they're plain links to the files.
 * On a phone, where nothing can be pointed at, each one shows its animation once when it comes into view.
 */
export function setUpViewer(words) {
  const shots = [...document.querySelectorAll(".shot")];
  if (!shots.length || !window.HTMLDialogElement) return;
  const isRtl = document.documentElement.dir === "rtl";
  let dialog, strip, slides, count, back, on, current = 0;

  function build() {
    dialog = document.createElement("dialog");
    dialog.className = "viewer";
    dialog.setAttribute("aria-label", words.title);
    dialog.innerHTML = `<div class="strip" tabindex="-1"></div><p class="count" aria-live="polite"></p>
      <button type="button" class="close">${icon("M5 5L19 19M19 5L5 19")}</button>
      <button type="button" class="step back">${icon("M15 4L7 12L15 20")}</button>
      <button type="button" class="step on">${icon("M9 4L17 12L9 20")}</button>`;
    strip = dialog.querySelector(".strip");
    count = dialog.querySelector(".count");
    [back, on] = dialog.querySelectorAll(".step");
    dialog.querySelector(".close").setAttribute("aria-label", words.close);
    back.setAttribute("aria-label", words.previous);
    on.setAttribute("aria-label", words.next);

    slides = shots.map((shot) => {
      const small = shot.querySelector("img"), slide = document.createElement("figure"), picture = new Image(540, 1140);
      picture.src = shot.href;
      picture.alt = "";
      const caption = document.createElement("figcaption"), name = document.createElement("b");
      name.textContent = shot.parentNode.querySelector("figcaption").textContent;
      caption.append(name, small.alt);
      slide.append(picture, caption);
      return slide;
    });
    strip.append(...slides);
    document.body.append(dialog);

    back.addEventListener("click", () => go(current - 1));
    on.addEventListener("click", () => go(current + 1));
    dialog.querySelector(".close").addEventListener("click", () => dialog.close());
    // Next to the picture
    dialog.addEventListener("click", (event) => { if (!event.target.closest("img, figcaption, button")) dialog.close(); });
    dialog.addEventListener("keydown", (event) => {
      const step = { ArrowRight: isRtl ? -1 : 1, ArrowLeft: isRtl ? 1 : -1 }[event.key];
      if (!step) return;
      event.preventDefault();
      go(current + step);
    });
    dialog.addEventListener("close", () => {
      shots[current].scrollIntoView({ block: "nearest", inline: "center", behavior: "instant" });
      shots[current].focus({ preventScroll: true });
    });
    const seen = new IntersectionObserver((entries) => {
      for (const entry of entries) if (entry.isIntersecting) show(slides.indexOf(entry.target));
    }, { root: strip, threshold: 0.6 });
    slides.forEach((slide) => seen.observe(slide));
  }

  function show(index) {
    current = index;
    count.textContent = `${index + 1} / ${slides.length}`;
    back.disabled = index === 0;
    on.disabled = index === slides.length - 1;
  }

  function go(index, behavior = calm.matches ? "instant" : "smooth") {
    if (!slides[index]) return;
    slides[index].scrollIntoView({ block: "nearest", inline: "center", behavior });
    if (behavior === "instant") show(index);
  }

  function open(index) {
    if (!dialog) build();
    const from = shots[index].querySelector("img").getBoundingClientRect();
    dialog.showModal();
    strip.focus({ preventScroll: true });
    go(index, "instant");
    if (calm.matches) return;
    // It grows out of the small one
    const picture = slides[index].firstChild, to = picture.getBoundingClientRect();
    if (!to.width) return;
    const x = from.left + from.width / 2 - to.left - to.width / 2, y = from.top + from.height / 2 - to.top - to.height / 2;
    picture.animate([{ transform: `translate(${x}px, ${y}px) scale(${from.width / to.width})` }, { transform: "none" }],
      { duration: 380, easing: "cubic-bezier(.2, 1.1, .4, 1)" });
  }

  shots.forEach((shot, index) => shot.addEventListener("click", (event) => {
    // The usual ways to open a link in a new tab keep working
    if (event.ctrlKey || event.metaKey || event.shiftKey) return;
    event.preventDefault();
    open(index);
  }));

  if (calm.matches || matchMedia("(hover: hover)").matches) return;
  const passing = new IntersectionObserver((entries) => {
    for (const { isIntersecting, target } of entries) {
      if (!isIntersecting) continue;
      passing.unobserve(target);
      setTimeout(() => target.classList.add("play"), 250);
      setTimeout(() => target.classList.remove("play"), 1450);
    }
  }, { threshold: 0.95 });
  shots.forEach((shot) => passing.observe(shot));
}
