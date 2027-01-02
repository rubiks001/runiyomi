// Shows the pages of a chapter under each other, for authors and admins. Each is only loaded when it's nearly in sight.
import { make } from "./make.js";

/** @param load gives the address of a page, counted from 1. */
export function showPages(title, count, load, { close, direction }) {
  const urls = [], box = make("dialog", { className: "leaves" }), shut = make("button", { type: "button", className: "quiet", text: close, onclick: () => box.close() });
  const list = make("div", { className: direction === "strip" ? "long" : "sheets" });
  const seen = new IntersectionObserver((entries) => {
    for (const { target, isIntersecting } of entries) if (isIntersecting) {
      seen.unobserve(target);
      load(Number(target.dataset.n)).then((url) => { urls.push(url); target.src = url; target.onload = () => target.classList.add("here"); }, () => target.classList.add("lost"));
    }
  }, { root: box, rootMargin: "1200px" });
  for (let n = 1; n <= count; n++) { const page = make("img", { alt: `${n} / ${count}` }); page.dataset.n = n; list.append(page); seen.observe(page); }
  box.append(make("div", { className: "topline" }, make("strong", { text: title }), shut), list);
  box.onclose = () => { seen.disconnect(); box.remove(); for (const url of urls) if (url.startsWith("blob:")) URL.revokeObjectURL(url); };
  document.body.append(box);
  box.showModal();
}
