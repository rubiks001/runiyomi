// Runs before the page is drawn, so a saved choice never flashes the other mode and the intro starts at once.
(() => {
  const root = document.documentElement;
  let saved = null, seen = true;
  try {
    saved = localStorage.getItem("theme");
    seen = sessionStorage.getItem("seen") !== null;
    sessionStorage.setItem("seen", "1");
  } catch { /* Storage can be blocked. */ }
  const dark = saved ? saved === "dark" : matchMedia("(prefers-color-scheme: dark)").matches;
  root.dataset.theme = dark ? "dark" : "light";

  // The home page has an intro for a first visit and a loading page for a refresh. See arrive.js.
  if (!document.currentScript.hasAttribute("data-arrive") || matchMedia("(prefers-reduced-motion: reduce)").matches) return;
  const how = performance.getEntriesByType("navigation")[0]?.type;
  if (how === "reload") root.dataset.arrive = "load";
  else if (how === "navigate" && !seen && !location.hash) root.dataset.arrive = "intro";
})();
