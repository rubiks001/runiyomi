-- What is kept of a download. The key makes the same mark count once for each version, file and device type.
CREATE TABLE IF NOT EXISTS downloads (
  mark TEXT NOT NULL, version TEXT NOT NULL, file TEXT NOT NULL, device TEXT NOT NULL, via TEXT NOT NULL, day TEXT NOT NULL,
  PRIMARY KEY (mark, version, file, device)
) WITHOUT ROWID;
-- Today's random number, for downloads without a mark. Yesterday's is thrown away, see counts.js.
CREATE TABLE IF NOT EXISTS salts (day TEXT PRIMARY KEY, salt TEXT NOT NULL) WITHOUT ROWID;
