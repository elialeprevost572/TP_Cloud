CREATE TABLE books (
    id INTEGER PRIMARY KEY,
    title TEXT NOT NULL,
    author TEXT NOT NULL
);
CREATE TABLE chapters (
    book_id INTEGER NOT NULL REFERENCES books(id),
    number INTEGER NOT NULL CHECK (number > 0),
    title TEXT NOT NULL,
    body TEXT NOT NULL,
    PRIMARY KEY (book_id, number)
);
CREATE TABLE characters (
    id INTEGER PRIMARY KEY,
    book_id INTEGER NOT NULL REFERENCES books(id),
    name TEXT NOT NULL,
    UNIQUE (book_id, name),
    UNIQUE (book_id, id)
);
CREATE TABLE appearances (
    book_id INTEGER NOT NULL,
    character_id INTEGER NOT NULL,
    chapter INTEGER NOT NULL,
    excerpt TEXT NOT NULL,
    PRIMARY KEY (character_id, chapter),
    FOREIGN KEY (book_id, character_id) REFERENCES characters(book_id, id),
    FOREIGN KEY (book_id, chapter) REFERENCES chapters(book_id, number)
);
