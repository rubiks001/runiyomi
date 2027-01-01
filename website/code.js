// Copies the code that an email opened this page with. It comes after the #, so it never reaches the server.
import { cube, words } from "./plain.js";

const [found, missing, shown, copy] = ["found", "missing", "code", "copy"].map((id) => document.getElementById(id));
const code = /^#(\d{6})$/.exec(location.hash)?.[1];
// Gone from the address and with it from the history.
if (location.hash) history.replaceState(null, "", location.pathname);
found.hidden = !code;
missing.hidden = Boolean(code);
shown.textContent = code ?? "";

const label = copy.textContent;
let later;
copy.onclick = async () => {
  try { await navigator.clipboard.writeText(code); } catch {
    // An old browser, or one inside a mail program: then the code is at least selected.
    getSelection().selectAllChildren(shown);
    if (!document.execCommand("copy")) return;
  }
  cube.hop();
  copy.textContent = words.copied;
  clearTimeout(later);
  later = setTimeout(() => { copy.textContent = label; }, 2500);
};
if (code) copy.focus({ preventScroll: true });
