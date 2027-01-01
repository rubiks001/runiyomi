// When something happens in the app: the yearly event, and the surveys that are open or coming.
import { busy, call, choice, date, done, make } from "./admin-kit.js";

const DAY = 86400_000, MONTHS = Array.from({ length: 12 }, (_, i) => [String(i + 1).padStart(2, "0"), new Intl.DateTimeFormat("en-GB", { month: "long", timeZone: "UTC" }).format(Date.UTC(2027, i, 1))]);
const long = (day) => new Intl.DateTimeFormat("en-GB", { dateStyle: "long", timeZone: "UTC" }).format(Date.parse(day));
const away = (from, to) => Math.round((Date.parse(to) - Date.parse(from)) / DAY), days = (n) => `${n} ${n === 1 ? "day" : "days"}`;

/** A day of any year: its number, and its month. */
function yearly(label, value) {
  let [month, day] = value.split("-");
  const box = make("div", { className: "yearly" });
  const draw = () => {
    // In a year without a 29 February, so that it's there every year.
    const most = new Date(Date.UTC(2027, Number(month), 0)).getUTCDate();
    if (Number(day) > most) day = String(most);
    box.replaceChildren(choice(`${label} day`, Array.from({ length: most }, (_, i) => [String(i + 1).padStart(2, "0"), String(i + 1)]), day, (one) => { day = one; }), choice("Month", MONTHS, month, (one) => { month = one; draw(); box.querySelectorAll("select")[1].focus(); }));
  };
  draw();
  return { box, read: () => `${month}-${day}` };
}

export async function schedule({ me, again }) {
  const { today, event, surveys } = await call("GET", "/api/admin/schedule");
  const from = yearly("First", event.from), to = yearly("Last", event.to), on = make("input", { type: "checkbox", checked: event.on }), name = make("input", { type: "text", value: event.name, maxLength: 40, placeholder: "The name the app gives it" });
  const now = !event.on ? "It’s turned off, so the app doesn’t show it." : event.open ? `It’s open now, until ${long(event.ends)}. ${days(away(today, event.ends) + 1)} left.` : `It opens on ${long(event.starts)}, in ${days(away(today, event.starts))}, and ends on ${long(event.ends)}.`;
  const form = make("form", { className: "stack", onsubmit: (sent) => {
    sent.preventDefault();
    busy(async () => { await call("POST", "/api/admin/event", { on: on.checked, name: name.value, from: from.read(), to: to.read() }); await again(); done("The yearly event is saved."); });
  } }, make("label", { className: "tick" }, on, "Show it in the app every year"), make("div", { className: "filters" }, from.box, to.box), make("label", {}, "Name", make("small", { text: "Shown as you type it, in every language. Leave it empty for the name that the app has in each language." }), name),
  make("p", { className: "hint", text: "The app shows it from its first day to its last day. Days change at midnight UTC. This works from a version of the app that has the event." }), make("button", { className: "button", text: "Save" }));
  return [
    make("h3", { text: "Yearly event" }), make("p", { className: "message", text: now }), form,
    make("h3", { text: "Surveys that are open or coming" }),
    surveys.length ? make("ul", { className: "entries" }, ...surveys.map((one) => make("li", {}, make("span", {}, make("b", { text: one.question }), ` ${one.starts <= today ? "open now" : `starts in ${days(away(today, one.starts))}`}`), make("small", { text: `${date(one.starts)} to ${date(one.ends)}` })))) : make("p", { className: "hint", text: "None." }),
    ...(me.rights.includes("surveys") ? [make("p", {}, make("a", { href: "#surveys", text: "Go to the surveys" }))] : []),
  ];
}
