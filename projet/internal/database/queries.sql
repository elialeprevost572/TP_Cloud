-- name: CreateBook :one
INSERT INTO books (title, author) VALUES (?, ?) RETURNING *;

-- name: ListBooks :many
SELECT * FROM books ORDER BY id DESC;

-- name: GetBook :one
SELECT * FROM books WHERE id = ?;

-- name: CreateChapter :exec
INSERT INTO chapters (book_id, number, title, body) VALUES (?, ?, ?, ?);

-- name: CreateCharacter :one
INSERT INTO characters (book_id, name) VALUES (?, ?) RETURNING *;

-- name: CreateAppearance :exec
INSERT INTO appearances (book_id, character_id, chapter, excerpt) VALUES (?, ?, ?, ?);

-- name: ListCharacters :many
SELECT * FROM characters WHERE book_id = ? ORDER BY name;

-- name: ListAppearances :many
SELECT * FROM appearances WHERE book_id = ? ORDER BY chapter, character_id;

-- name: ListChapters :many
SELECT number, title FROM chapters WHERE book_id = ? ORDER BY number;

-- name: ListChapterTexts :many
SELECT * FROM chapters WHERE book_id = ? ORDER BY number;

-- name: DeleteBookAppearances :exec
DELETE FROM appearances WHERE book_id = ?;

-- name: DeleteBookCharacters :exec
DELETE FROM characters WHERE book_id = ?;

-- name: UpdateBook :execrows
UPDATE books SET title = ?, author = ? WHERE id = ?;

-- name: DeleteBook :exec
DELETE FROM books WHERE id = ?;

-- name: DeleteChapters :exec
DELETE FROM chapters WHERE book_id = ?;

-- name: UpdateCharacter :one
UPDATE characters SET name = ? WHERE book_id = ? AND id = ? RETURNING *;

-- name: DeleteCharacter :execrows
DELETE FROM characters WHERE book_id = ? AND id = ?;

-- name: DeleteCharacterAppearances :exec
DELETE FROM appearances WHERE book_id = ? AND character_id = ?;
