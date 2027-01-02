-- Flight lookups through the server (src/lookup.ts).

-- One answer per question, shared by everyone who asks it. No row says who asked.
CREATE TABLE lookup_answers (
  ask TEXT PRIMARY KEY,                       -- "flights/number/BA117/2027-02-03"
  body TEXT,                                  -- the source's JSON as it came; NULL when it knew no such flight
  fetched_at INTEGER NOT NULL DEFAULT 0,      -- seconds; 0 while the first answer is still on its way
  fresh_until INTEGER NOT NULL DEFAULT 0,     -- until then nobody asks the source again
  drop_at INTEGER NOT NULL,                   -- deleted then, 7 days after it was fetched at the latest
  claim_until INTEGER NOT NULL DEFAULT 0      -- someone is asking the source right now
);
CREATE INDEX lookup_answers_drop ON lookup_answers (drop_at);

-- Units spent: for everyone this billing month ('all'), and per device key and network address.
CREATE TABLE lookup_units (
  period TEXT NOT NULL,                       -- "2027-02-15" (the billing month's first day) or "day:2027-02-15"
  who TEXT NOT NULL,                          -- "all", "key:<hash>" or "ip:<address>"
  units INTEGER NOT NULL,
  PRIMARY KEY (period, who)
) WITHOUT ROWID;
