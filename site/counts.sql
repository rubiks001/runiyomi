-- What is kept of a download. The key makes the same mark count once for each version, file and device type.
CREATE TABLE IF NOT EXISTS downloads (
  mark TEXT NOT NULL, version TEXT NOT NULL, file TEXT NOT NULL, device TEXT NOT NULL, via TEXT NOT NULL, day TEXT NOT NULL,
  country TEXT, -- two letters, or nothing when it isn't known. Added 2027-01-01: ALTER TABLE downloads ADD COLUMN country TEXT
  PRIMARY KEY (mark, version, file, device)
) WITHOUT ROWID;
-- Today's random number, for downloads without a mark. Yesterday's is thrown away, see counts.js.
CREATE TABLE IF NOT EXISTS salts (day TEXT PRIMARY KEY, salt TEXT NOT NULL) WITHOUT ROWID;
-- A rating of a layout. The mark is a random number for this layout on this phone, so ratings can't be put together to one person.
CREATE TABLE IF NOT EXISTS ratings (
  mark TEXT PRIMARY KEY, layout TEXT NOT NULL, cubes INTEGER NOT NULL, version TEXT NOT NULL, day TEXT NOT NULL
) WITHOUT ROWID;
-- An answer to a survey, see surveys.js. The mark is a random number for this survey on this phone.
CREATE TABLE IF NOT EXISTS answers (
  survey INTEGER NOT NULL, mark TEXT NOT NULL, answer INTEGER NOT NULL, lang TEXT, version TEXT NOT NULL, day TEXT NOT NULL, PRIMARY KEY (survey, mark)
) WITHOUT ROWID;
-- How many ratings and answers came from the same place today, see ratings.js and surveys.js. Yesterday's are thrown away.
CREATE TABLE IF NOT EXISTS raters (who TEXT PRIMARY KEY, day TEXT NOT NULL, n INTEGER NOT NULL) WITHOUT ROWID;
