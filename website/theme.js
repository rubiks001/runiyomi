// Runs before the page is drawn, so a saved choice never flashes the other mode.
(() => {
  let saved = null;
  try { saved = localStorage.getItem("theme"); } catch { /* Storage can be blocked. */ }
  const dark = saved ? saved === "dark" : matchMedia("(prefers-color-scheme: dark)").matches;
  document.documentElement.dataset.theme = dark ? "dark" : "light";
})();
