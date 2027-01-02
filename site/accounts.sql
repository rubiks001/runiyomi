-- Accounts of readers and the library each of them keeps. A database of its own, so nothing here can touch the download numbers.
-- A door is how someone gets in: Google's number or the email address, scrambled with a key that isn't in the database.
CREATE TABLE IF NOT EXISTS accounts (id INTEGER PRIMARY KEY AUTOINCREMENT, door TEXT NOT NULL UNIQUE, created INTEGER NOT NULL, seen INTEGER NOT NULL);
-- Only what a token hashes to. Those of the website end after an hour and aren't made longer.
CREATE TABLE IF NOT EXISTS sessions (token TEXT PRIMARY KEY, account INTEGER NOT NULL, expires INTEGER NOT NULL, web INTEGER NOT NULL) WITHOUT ROWID;
CREATE INDEX IF NOT EXISTS sessions_account ON sessions (account);
-- The code that was last sent to an address, and how many were today.
CREATE TABLE IF NOT EXISTS codes (door TEXT PRIMARY KEY, code TEXT NOT NULL, tries INTEGER NOT NULL, sent INTEGER NOT NULL, day TEXT NOT NULL, n INTEGER NOT NULL) WITHOUT ROWID;
-- Takes someone from Google back to the app. Only works with the secret that the app kept.
CREATE TABLE IF NOT EXISTS tickets (ticket TEXT PRIMARY KEY, door TEXT NOT NULL, challenge TEXT NOT NULL, expires INTEGER NOT NULL) WITHOUT ROWID;
-- Admins that a super admin added. The super admins themselves are only in the secret ADMIN_EMAILS, so nobody can become one from here.
CREATE TABLE IF NOT EXISTS helpers (
  id INTEGER PRIMARY KEY AUTOINCREMENT, door TEXT NOT NULL UNIQUE, email TEXT NOT NULL, added INTEGER NOT NULL, by TEXT NOT NULL,
  rights TEXT NOT NULL DEFAULT 'authors' -- what a super admin lets them do, see RIGHTS in admin.js. Added 2027-01-01: ALTER TABLE helpers ADD COLUMN rights TEXT NOT NULL DEFAULT 'authors'
);
-- Accounts that were deleted, and when. They stay for thirty days and come back when someone signs in again, see leaving.js. For readers and authors.
CREATE TABLE IF NOT EXISTS leaving (door TEXT PRIMARY KEY, at INTEGER NOT NULL) WITHOUT ROWID;
-- Which terms someone accepted and when, see terms.js. For readers, authors and admins: each of their doors is another one.
CREATE TABLE IF NOT EXISTS agreed (door TEXT PRIMARY KEY, terms TEXT NOT NULL, at INTEGER NOT NULL) WITHOUT ROWID;
-- Who is signed in as an admin, for twelve hours at most. Whether they still are one is asked again every time.
CREATE TABLE IF NOT EXISTS admins (token TEXT PRIMARY KEY, door TEXT NOT NULL, expires INTEGER NOT NULL) WITHOUT ROWID;
-- Authors have accounts of their own. state: new (signed in), asked (waits for an admin), more (the admin asked something), yes, no, out (shut out).
-- The address is only kept from when someone asks to publish, so that an admin can answer.
CREATE TABLE IF NOT EXISTS authors (
  id INTEGER PRIMARY KEY AUTOINCREMENT, door TEXT NOT NULL UNIQUE, created INTEGER NOT NULL, seen INTEGER NOT NULL, lang TEXT NOT NULL, state TEXT NOT NULL DEFAULT 'new',
  email TEXT, pen TEXT, link TEXT, about TEXT, asked INTEGER, note TEXT, decided INTEGER, by TEXT -- the admin who decided
);
CREATE INDEX IF NOT EXISTS authors_state ON authors (state);
-- What authors publish. genres: ",drama,mystery,". adult and ai are labels for readers. cover: when it was sent, as its address changes with it.
-- state: ok, out (an admin removed it, note says why), gone (deleted, and for good unless it is in bin). find: what searching looks at.
CREATE TABLE IF NOT EXISTS series (
  id INTEGER PRIMARY KEY AUTOINCREMENT, author INTEGER NOT NULL, title TEXT NOT NULL, about TEXT NOT NULL, lang TEXT NOT NULL, genres TEXT NOT NULL, status TEXT NOT NULL, direction TEXT NOT NULL,
  adult INTEGER NOT NULL, ai INTEGER NOT NULL, find TEXT NOT NULL, cover INTEGER, state TEXT NOT NULL DEFAULT 'ok', note TEXT, since INTEGER NOT NULL, made INTEGER NOT NULL, updated INTEGER NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS series_author ON series (author);
-- state: up (its pages are being sent), waiting (for an admin), open (readers see it), no (an admin said no or took it away), gone (as above). since: when it got there.
-- sizes: how many bytes each page has, said before the first one is sent: [20000, 31000]. size: all of them. The pages are in the bucket, as chapter/<id>/<page>.
CREATE TABLE IF NOT EXISTS chapters (
  id INTEGER PRIMARY KEY AUTOINCREMENT, series INTEGER NOT NULL, number REAL NOT NULL, name TEXT NOT NULL, sizes TEXT NOT NULL, size INTEGER NOT NULL, state TEXT NOT NULL DEFAULT 'up',
  note TEXT, made INTEGER NOT NULL, since INTEGER NOT NULL, opened INTEGER, reads INTEGER NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS chapters_series ON chapters (series);
-- What readers say is wrong. Nobody knows who wrote it. closed: when an admin dealt with it.
CREATE TABLE IF NOT EXISTS reports (id INTEGER PRIMARY KEY AUTOINCREMENT, series INTEGER NOT NULL, chapter INTEGER, reason TEXT NOT NULL, note TEXT NOT NULL, made INTEGER NOT NULL, closed INTEGER);
CREATE INDEX IF NOT EXISTS reports_series ON reports (series);
-- What authors deleted, and can bring back for thirty days. kind: series or chapter. was: its state before, as it's gone meanwhile. at: when that was.
CREATE TABLE IF NOT EXISTS bin (kind TEXT NOT NULL, id INTEGER NOT NULL, was TEXT NOT NULL, at INTEGER NOT NULL, PRIMARY KEY (kind, id)) WITHOUT ROWID;
CREATE TABLE IF NOT EXISTS author_sessions (token TEXT PRIMARY KEY, author INTEGER NOT NULL, expires INTEGER NOT NULL) WITHOUT ROWID;
CREATE INDEX IF NOT EXISTS author_sessions_author ON author_sessions (author);
-- What each admin did, for the super admins. Written together with what it is about, never changed, and gone after a year.
-- what: in (signed in), add, remove (an admin), rights (what an admin may do), survey-add, survey-change, survey-end, survey-remove, message-add, message-end, message-remove, event, setting, terms (accepted them), yes, more, no, out (an author), work-yes, work-no (a chapter), work-out, work-back, work-adult, work-reports (a series), work-destroy (deleted for good before the thirty days were over), destroy (the same for the account of an author). was: what the author was before, google for who signed in with it, or what an admin could do before.
CREATE TABLE IF NOT EXISTS activity (id INTEGER PRIMARY KEY AUTOINCREMENT, at INTEGER NOT NULL, who TEXT NOT NULL, what TEXT NOT NULL, about TEXT, was TEXT, note TEXT);
CREATE INDEX IF NOT EXISTS activity_who ON activity (who, id);
-- Questions that the app asks once. words: {"en": {"question", "answers"}, ...}. Days are in UTC, and both count. stopped: when an admin ended it early.
-- The answers are in the other database, see counts.sql.
CREATE TABLE IF NOT EXISTS surveys (
  id INTEGER PRIMARY KEY AUTOINCREMENT, kind TEXT NOT NULL, words TEXT NOT NULL, starts TEXT NOT NULL, ends TEXT NOT NULL, stopped INTEGER, made INTEGER NOT NULL, by TEXT NOT NULL
);
-- Messages to everyone who uses the app. words: {"en": {"title", "text"}, ...}. link: where its button leads. Days are as in surveys.
CREATE TABLE IF NOT EXISTS messages (
  id INTEGER PRIMARY KEY AUTOINCREMENT, words TEXT NOT NULL, link TEXT, starts TEXT NOT NULL, ends TEXT NOT NULL, stopped INTEGER, made INTEGER NOT NULL, by TEXT NOT NULL
);
-- What users say is broken, see problems.js. mark: a random number for this report, sender: one for the phone. about: {"version", "android", ...}. mail: only if they want an answer there.
-- state: open, fixed, spam. why: what made it spam (links, noise, again, sender, you). since: when it got there. note: only for the super admins. answer: the app shows it to who sent it. n: how often, for the server's own mistakes.
CREATE TABLE IF NOT EXISTS problems (
  id INTEGER PRIMARY KEY AUTOINCREMENT, mark TEXT NOT NULL UNIQUE, sender TEXT NOT NULL, kind TEXT NOT NULL, text TEXT NOT NULL, about TEXT NOT NULL, log TEXT NOT NULL, mail TEXT NOT NULL,
  state TEXT NOT NULL, why TEXT, note TEXT NOT NULL DEFAULT '', answer TEXT NOT NULL DEFAULT '', n INTEGER NOT NULL DEFAULT 1, made INTEGER NOT NULL, since INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS problems_sender ON problems (sender);
CREATE INDEX IF NOT EXISTS problems_state ON problems (state, since);
-- What the app writes down when it crashes or stops answering, see crashes.js. spot: what makes two of them the same, scrambled. what: crash, freeze, native, memory.
-- until: the newest version there was when it was ticked off as fixed. n: how often, phones: about how many. Only the newest reports of each are kept.
CREATE TABLE IF NOT EXISTS crashes (
  id INTEGER PRIMARY KEY AUTOINCREMENT, spot TEXT NOT NULL UNIQUE, what TEXT NOT NULL, title TEXT NOT NULL, state TEXT NOT NULL, note TEXT NOT NULL DEFAULT '', until TEXT NOT NULL DEFAULT '',
  n INTEGER NOT NULL DEFAULT 1, phones INTEGER NOT NULL DEFAULT 1, made INTEGER NOT NULL, since INTEGER NOT NULL
);
CREATE TABLE IF NOT EXISTS crash_reports (
  id INTEGER PRIMARY KEY AUTOINCREMENT, crash INTEGER NOT NULL, mark TEXT NOT NULL UNIQUE, sender TEXT NOT NULL, text TEXT NOT NULL, about TEXT NOT NULL, steps TEXT NOT NULL, log TEXT NOT NULL, made INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS crash_reports_crash ON crash_reports (crash, id);
CREATE TABLE IF NOT EXISTS blocked (sender TEXT PRIMARY KEY, since INTEGER NOT NULL) WITHOUT ROWID;
-- What admins chose for everyone, as JSON. What isn't here is as in plans.js.
CREATE TABLE IF NOT EXISTS settings (name TEXT PRIMARY KEY, value TEXT NOT NULL) WITHOUT ROWID;
-- How often each place did something today. The place is scrambled and gone the day after.
CREATE TABLE IF NOT EXISTS visits (place TEXT NOT NULL, day TEXT NOT NULL, what TEXT NOT NULL, n INTEGER NOT NULL, PRIMARY KEY (place, day, what)) WITHOUT ROWID;
-- One library for each account, and one older copy of it.
CREATE TABLE IF NOT EXISTS saves (
  account INTEGER PRIMARY KEY, version INTEGER NOT NULL, data BLOB NOT NULL, saved INTEGER NOT NULL, older BLOB, older_saved INTEGER,
  CHECK (length(data) <= 262144 AND COALESCE(length(older), 0) <= 262144)
);

-- What was written and sent each day, and the room that is in use. The worker stops before a limit of the free plan is reached.
CREATE TABLE IF NOT EXISTS days (day TEXT PRIMARY KEY, writes INTEGER NOT NULL DEFAULT 0, emails INTEGER NOT NULL DEFAULT 0) WITHOUT ROWID;
CREATE TABLE IF NOT EXISTS room (id INTEGER PRIMARY KEY CHECK (id = 1), bytes INTEGER NOT NULL);
INSERT OR IGNORE INTO room VALUES (1, 0);

-- Counted by the database itself, together with the save, so the numbers can't be wrong. A save writes its own row, the room and the day.
CREATE TRIGGER IF NOT EXISTS saves_added AFTER INSERT ON saves BEGIN
  UPDATE room SET bytes = bytes + length(NEW.data) + COALESCE(length(NEW.older), 0);
  INSERT INTO days (day, writes) VALUES (date(NEW.saved / 1000, 'unixepoch'), 4) ON CONFLICT (day) DO UPDATE SET writes = writes + 4;
END;
CREATE TRIGGER IF NOT EXISTS saves_changed AFTER UPDATE ON saves BEGIN
  UPDATE room SET bytes = bytes + length(NEW.data) + COALESCE(length(NEW.older), 0) - length(OLD.data) - COALESCE(length(OLD.older), 0);
  INSERT INTO days (day, writes) VALUES (date(NEW.saved / 1000, 'unixepoch'), 4) ON CONFLICT (day) DO UPDATE SET writes = writes + 4;
END;
CREATE TRIGGER IF NOT EXISTS saves_removed AFTER DELETE ON saves BEGIN
  UPDATE room SET bytes = bytes - length(OLD.data) - COALESCE(length(OLD.older), 0);
END;
