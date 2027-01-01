// Who is an admin, and what each of them may do. Only super admins get here.
import { button, busy, call, done, make, RIGHTS, tell, when } from "./admin-kit.js";

/** @param ready the sections that are there. What an admin may do in others stays as it is. */
function person({ id, email, added, by, rights }, ready, again) {
  const row = make("li"), head = make("div"), ask = make("button", { type: "button", className: "quiet", text: "Remove", onclick: () => { head.replaceChildren(make("span", { text: `Remove ${email}?` }), yes, no); no.focus(); } });
  // Asks once more before someone loses access.
  const yes = make("button", { type: "button", className: "quiet", text: "Yes, remove", onclick: () => busy(async () => { await call("POST", "/api/admin/remove", { id }); await again(); tell(`${email} isn’t an admin any more.`); }) });
  const no = make("button", { type: "button", className: "quiet", text: "Cancel", onclick: () => { head.replaceChildren(...first); ask.focus(); } });
  const first = [make("span", {}, email, make("small", { text: `Admin · added ${when(added)} by ${by}` })), ask];
  head.append(...first);
  const ticks = ready.map((right) => {
    const tick = make("input", { type: "checkbox", checked: rights.includes(right) });
    tick.onchange = () => busy(async () => {
      const wanted = new Set(rights);
      wanted[tick.checked ? "add" : "delete"](right);
      // Shown again in any case, so that a tick never says something that isn't so.
      try { await call("POST", "/api/admin/rights", { id, rights: [...wanted] }); } finally { await again(); }
      done(`${email} can ${tick.checked ? "now" : "no longer"} use ${RIGHTS[right]}.`);
    });
    return make("label", { className: "tick" }, tick, RIGHTS[right]);
  });
  const box = make("fieldset", {}, make("legend", { text: `What ${email} can use` }), ...ticks);
  row.append(head, box);
  return row;
}

export async function team({ me, ready, again }) {
  const { supers, admins } = await call("GET", "/api/admin/team");
  const email = make("input", { name: "email", type: "email", autocomplete: "off", maxLength: 254, placeholder: "name@example.com", required: true });
  const add = make("form", { id: "add", onsubmit: (event) => {
    event.preventDefault();
    busy(async () => {
      const to = email.value.trim(), { mailed } = await call("POST", "/api/admin/add", { email: to });
      await again();
      done(mailed ? `${to} is an admin now, and gets an email about it.` : `${to} is an admin now, but the email couldn’t be sent. Please tell them yourself.`);
    });
  } }, make("label", {}, "Add an admin", email), make("button", { className: "button", text: "Add and send an email" }));
  return [
    make("p", { className: "hint", text: "Super admins can do everything. A new admin can only decide about authors, until you tick more. A change works at once." }), add,
    make("ul", { className: "people" }, ...admins.map((one) => person(one, ready, again)), ...supers.map((one) => make("li", {}, make("div", {}, make("span", {}, one, make("small", { text: one === me.email ? "Super admin · you" : "Super admin" })))))),
  ];
}
