// The menus at the top and the year at the bottom, on every page.
// The menus close when something in them is chosen, or with a tap next to them or Escape.
const menus = [...document.querySelectorAll("details.menu, details.more")];
document.addEventListener("click", (event) => {
  for (const menu of menus) if (!menu.contains(event.target) || event.target.closest(".drop a")) menu.open = false;
});
document.addEventListener("keydown", (event) => {
  const open = menus.find((menu) => menu.open);
  if (event.key !== "Escape" || !open) return;
  open.open = false;
  open.querySelector("summary").focus();
});

// Who is signed in on the website finds the account behind the same link. Only this tab knows.
export function nameAccount() {
  let inside;
  try { inside = sessionStorage.getItem("account"); } catch { /* Then it keeps its first name. */ }
  for (const link of document.querySelectorAll("[data-in]")) {
    link.dataset.out ??= link.textContent;
    link.textContent = inside ? link.dataset.in : link.dataset.out;
  }
}
nameAccount();

// The year moves on by itself. The one in the page is for browsers without scripts.
const rights = document.querySelector(".rights");
rights.textContent = rights.textContent.replace(/\d{4}/, (written) => Math.max(written, new Date().getFullYear()));
