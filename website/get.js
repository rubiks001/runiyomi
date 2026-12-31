// What opens when someone wants the app: which file, and what to do with it. Nothing downloads before that.
import { Cube } from "./cube.js";

const CLOSE = "M5 5L19 19M19 5L5 19";

/**
 * The file's address with what's needed to count a download once: the kind of device, and a random mark that is new for
 * every version. See site/counts.js.
 */
function counted(url, version) {
  let mark = crypto.randomUUID?.();
  if (!mark) return url;
  try {
    const [of, kept] = localStorage.getItem("mark")?.split(" ") ?? [];
    if (of === version) mark = kept;
    else localStorage.setItem("mark", `${version} ${mark}`);
  } catch { /* Private windows may not keep anything. */ }
  const agent = navigator.userAgent, large = Math.min(screen.width, screen.height) >= 600;
  // Tablets, and phones asking for the computer version of a page, say they are a computer. Their touch screen gives them away.
  const hidden = navigator.maxTouchPoints > 1 && /Macintosh|X11; Linux/.test(agent);
  const on = hidden ? (large ? "tablet" : "phone") : /iPad|Tablet|Android(?!.*Mobile)/i.test(agent) ? "tablet" : /Mobi/i.test(agent) ? "phone" : "computer";
  return `${url}?${new URLSearchParams({ via: "website", on, mark })}`;
}

/** release() gives {version, files} once the list is there. Until then the links work as they are. */
export function setUpGet(words, say, release, onPhone) {
  if (!window.HTMLDialogElement) return;
  let dialog, body, cube;

  const make = (tag, className, text) => {
    const node = document.createElement(tag);
    if (className) node.className = className;
    if (text) node.textContent = text;
    return node;
  };

  function build() {
    dialog = make("dialog", "get");
    const holder = make("span", "get-cube"), close = make("button", "get-close");
    close.type = "button";
    close.setAttribute("aria-label", words.close);
    close.innerHTML = `<svg viewBox="0 0 24 24" aria-hidden="true"><path d="${CLOSE}"/></svg>`;
    close.addEventListener("click", () => dialog.close());
    body = make("div");
    dialog.append(close, holder, body);
    dialog.setAttribute("aria-labelledby", "get-title");
    dialog.addEventListener("click", (event) => { if (event.target === dialog) dialog.close(); });
    document.body.append(dialog);
    cube = new Cube(holder);
  }

  function title(text) {
    const head = make("h2", "", text);
    head.id = "get-title";
    head.tabIndex = -1;
    return head;
  }

  function leave(text) {
    const button = make("button", "quiet", text);
    button.type = "button";
    button.addEventListener("click", () => dialog.close());
    return button;
  }

  function choose({ version, files }) {
    // One file is chosen from the start: the one most phones need. The other is there for the few that can't use it.
    const list = make("div", "choices"), go = make("a", "button get-go", words.download);
    list.setAttribute("role", "radiogroup");
    list.setAttribute("aria-labelledby", "get-title");
    list.append(...files.map((file) => {
      const [name, size] = words[file.arch], choice = make("label", file.usual ? "choice" : "choice old"), input = make("input");
      Object.assign(input, { type: "radio", name: "file", checked: Boolean(file.usual) });
      input.addEventListener("change", () => { go.href = file.url; });
      if (input.checked) go.href = file.url;
      const about = make("span");
      about.append(make("b", "", name), make("small", "", say(size, file)));
      choice.append(input, about);
      return choice;
    }));
    go.addEventListener("click", () => {
      // Only for this click, so that a copied link doesn't carry the mark along.
      const { href } = go;
      go.href = counted(href, version);
      setTimeout(() => { go.href = href; started(); });
    });
    const parts = [title(say(words.title, { v: version })), make("p", "", words.text), list, go];
    if (!onPhone) {
      const scan = make("div", "scan"), code = new Image(148, 148);
      code.src = "/brand/scan.svg";
      code.alt = "";
      scan.append(code, make("p", "", words.scan));
      parts.push(scan);
    }
    body.replaceChildren(...parts, leave(words.no));
  }

  function started() {
    const steps = make("ol", "steps");
    steps.append(...words.steps.map((step) => make("li", "", step)));
    const head = title(words.started);
    body.replaceChildren(head, steps, leave(words.done));
    head.focus({ preventScroll: true });
    cube.download();
  }

  document.addEventListener("click", (event) => {
    const link = event.target.closest('a[href$=".apk"], a[data-get]'), known = release();
    if (!link || !known || link.closest(".get") || event.ctrlKey || event.metaKey || event.shiftKey) return;
    event.preventDefault();
    if (!dialog) build();
    cube.use(document.documentElement.dataset.theme === "dark" ? "dark" : "light");
    choose(known);
    dialog.showModal();
    body.querySelector("h2").focus({ preventScroll: true });
    cube.hop();
  });
}
