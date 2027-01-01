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
-- How many ratings came from the same place today, see ratings.js. Yesterday's are thrown away.
CREATE TABLE IF NOT EXISTS raters (who TEXT PRIMARY KEY, day TEXT NOT NULL, n INTEGER NOT NULL) WITHOUT ROWID;
