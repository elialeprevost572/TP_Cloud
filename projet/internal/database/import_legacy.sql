INSERT INTO books (id, title, author)
SELECT 1, 'Registre précédent', '' WHERE EXISTS (SELECT 1 FROM legacy_characters);

INSERT INTO characters (id, book_id, name)
SELECT MIN(id), 1, name FROM legacy_characters GROUP BY name;

INSERT INTO chapters (book_id, number, title, body)
SELECT DISTINCT 1, chapter, 'Chapitre ' || chapter, ''
FROM legacy_appearances;

INSERT INTO appearances (book_id, character_id, chapter, excerpt)
SELECT 1, c.id, a.chapter, group_concat(a.excerpt, char(10))
FROM legacy_appearances a
JOIN legacy_characters legacy ON legacy.id = a.character_id
JOIN characters c ON c.book_id = 1 AND c.name = legacy.name
GROUP BY c.id, a.chapter;

DROP TABLE legacy_appearances;
DROP TABLE legacy_characters;
