// To publish a build, add { "label", "arch", "url" } to that platform's "files" in releases.json.
// "usual": true marks the one to offer when the device doesn't say which it needs.
function detectPlatform() {
  const ua = navigator.userAgent;
  if (/android/i.test(ua)) return "android";
  if (/iphone|ipad|ipod/i.test(ua)) return "ios";
  // iPads report themselves as Macs, but Macs have no touch screen.
  if (/macintosh/i.test(ua)) return navigator.maxTouchPoints > 1 ? "ios" : "mac";
  if (/windows/i.test(ua)) return "windows";
  if (/linux|x11/i.test(ua) && !/cros/i.test(ua)) return "linux";
  return null;
}

async function detectArch() {
  try {
    const info = await navigator.userAgentData.getHighEntropyValues(["architecture", "bitness"]);
    return info.architecture ? `${info.architecture}${info.bitness}` : null;
  } catch {
    return null; // Safari and Firefox don't share this.
  }
}

function make(tag, className, text) {
  const node = document.createElement(tag);
  if (className) node.className = className;
  if (text) node.textContent = text;
  return node;
}

function link(text, href, className) {
  const node = make("a", className, text);
  node.href = href;
  return node;
}

function showPrimary(platform, arch) {
  const box = document.getElementById("primary");
  const { name, files } = platform;
  if (!files.length) {
    box.replaceChildren(make("p", "status", `Runiyomi for ${name} is in development`), link("See all platforms", "#downloads", "button"));
    return;
  }
  const match = files.length === 1
    ? files[0]
    : files.find((file) => file.arch === arch) ?? files.find((file) => file.usual);
  // With several builds and no certain match, let the visitor choose instead of guessing.
  box.replaceChildren(link(`Download for ${name}`, match ? match.url : "#downloads", "button"));
}

function showAll(platforms, current) {
  const ordered = [...platforms].sort((a, b) => (b.id === current) - (a.id === current));
  document.getElementById("platforms").replaceChildren(...ordered.map((platform) => {
    const row = make("li", platform.id === current ? "current" : "");
    const about = make("div");
    about.append(make("h3", "", platform.name), make("p", "note", platform.note));
    const files = make("div", "files");
    files.append(...(platform.files.length
      ? platform.files.map((file) => link(file.label, file.url))
      : [make("span", "note", "In development")]));
    row.append(about, files);
    return row;
  }));
}

async function start() {
  const response = await fetch("releases.json");
  if (!response.ok) throw new Error(`releases.json returned ${response.status}`);
  const { version, platforms } = await response.json();
  const id = detectPlatform();
  const current = platforms.find((platform) => platform.id === id);
  if (version) document.getElementById("version").textContent = `Latest version: ${version}`;
  showAll(platforms, id);
  if (current) showPrimary(current, await detectArch());
}

start().catch((error) => {
  console.error(error);
  document.getElementById("version").textContent = "The download list couldn't be loaded. Refresh the page to try again.";
});
