// The page for reporting a problem. The button that opens the app only makes sense on an Android phone.
import "./plain.js";

document.getElementById("open").hidden = !/android/i.test(navigator.userAgent);
