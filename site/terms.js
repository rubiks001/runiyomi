// The terms: which ones count now, and who accepted them. Everyone accepts them once, and again after TERMS has changed.
import { Refusal } from "./accounts.js";

/** The day the terms last changed in a way that matters. build.py puts it on the page and in the scripts. A smaller correction leaves it as it is. */
export const TERMS = "2027-01-01";

/** A statement that keeps which terms this door accepted, and when. What was sent has to be what counts now, as the page can be an old one. */
export function agree(env, door, terms) {
  if (terms !== TERMS) throw new Refusal(409, "terms");
  return env.ACCOUNTS.prepare("INSERT INTO agreed VALUES (?, ?, ?) ON CONFLICT DO UPDATE SET terms = excluded.terms, at = excluded.at WHERE terms <> excluded.terms").bind(door, terms, Date.now());
}
export const agreed = async (env, door) => (await env.ACCOUNTS.prepare("SELECT terms FROM agreed WHERE door = ?").bind(door).first())?.terms === TERMS;
