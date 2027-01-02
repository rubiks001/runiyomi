// Accounts that someone deleted. They stay for thirty days, in case it was a mistake or someone else did it, and come back when
// their owner signs in again. Until then nobody is signed in to them, and readers don't see the manga of an author.
const DAY = 86400_000;
export const STAYS = 30 * DAY;

/** @return when what is behind this door is gone for good, or null for an account that nobody deleted. */
export async function goneAt(env, door) {
  const found = await env.ACCOUNTS.prepare("SELECT at FROM leaving WHERE door = ?").bind(door).first();
  return found ? found.at + STAYS : null;
}
export const leave = (env, door) => env.ACCOUNTS.prepare("INSERT OR IGNORE INTO leaving VALUES (?, ?)").bind(door, Date.now());
export const comeBack = (env, door) => env.ACCOUNTS.prepare("DELETE FROM leaving WHERE door = ?").bind(door);

/** The doors of everyone who left. */
export const LEFT = "(SELECT door FROM leaving)";
/** When an author is gone for good, for a list of them. */
export const GONE_AT = `(SELECT at + ${STAYS} FROM leaving WHERE leaving.door = a.door)`;

/** Once a day: takes away what nobody came back for, a few hundred at most. What authors published goes in works.js. */
export const cleanLeaving = (env) => forGood(env, `at <= ${Date.now() - STAYS}`);
/** Everything of whoever left and fits this, for good. */
export function forGood(env, which) {
  const over = `(SELECT door FROM leaving WHERE ${which} ORDER BY at, door LIMIT 300)`, accounts = `(SELECT id FROM accounts WHERE door IN ${over})`, authors = `(SELECT id FROM authors WHERE door IN ${over})`;
  return [
    `DELETE FROM codes WHERE door IN ${over}`, `DELETE FROM tickets WHERE door IN ${over}`, `DELETE FROM agreed WHERE door IN ${over}`,
    `DELETE FROM saves WHERE account IN ${accounts}`, `DELETE FROM sessions WHERE account IN ${accounts}`, `DELETE FROM accounts WHERE door IN ${over}`,
    `DELETE FROM author_sessions WHERE author IN ${authors}`, `UPDATE series SET state = 'gone' WHERE author IN ${authors}`,
    // Who was refused or shut out is still recognised, or deleting would be a way around that.
    `UPDATE authors SET email = NULL, pen = NULL, link = NULL, about = NULL, note = NULL WHERE door IN ${over} AND state IN ('no', 'out')`,
    `DELETE FROM authors WHERE door IN ${over} AND state NOT IN ('no', 'out')`,
    `DELETE FROM leaving WHERE door IN ${over}`,
  ].map((sql) => env.ACCOUNTS.prepare(sql));
}
