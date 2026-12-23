-- D1 `vetro-facts`: facts about titles and books (binding FACTS, src/facts.js). Loaded by scripts/upload_facts.py.
-- The FTS index is external-content over `facts` with ё folded to е (the query side does the same in norm.js),
-- so it must only ever be written with that same replace() — never with the FTS5 'rebuild' command.
CREATE TABLE IF NOT EXISTS sources (s INTEGER PRIMARY KEY, url TEXT NOT NULL, kind TEXT);
CREATE TABLE IF NOT EXISTS facts (
  n INTEGER PRIMARY KEY, id TEXT NOT NULL, cat TEXT, type TEXT, name TEXT, text TEXT NOT NULL,
  lang TEXT, part TEXT, s INTEGER, conf REAL
);
CREATE INDEX IF NOT EXISTS facts_id ON facts(id);
CREATE VIRTUAL TABLE IF NOT EXISTS facts_fts USING fts5(name, text, content='facts', content_rowid='n', tokenize='unicode61 remove_diacritics 2');
