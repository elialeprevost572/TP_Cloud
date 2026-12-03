package registry

import (
	"context"
	"database/sql"
	"errors"
	"regexp"
	"strings"
	"unicode/utf8"

	"registre/internal/database/queries"
)

var (
	ErrInvalid = errors.New("un titre et le texte du livre sont requis")
	ErrNames   = errors.New("saisir au maximum 100 noms de 120 caractères chacun")
	ErrMissing = errors.New("livre introuvable")
)

type Registry struct {
	db      *sql.DB
	queries *queries.Queries
}

type Entry struct {
	queries.Character
	Appearances []queries.Appearance `json:"appearances"`
}

type BookIndex struct {
	Book       queries.Book              `json:"book"`
	Chapters   []queries.ListChaptersRow `json:"chapters"`
	Characters []Entry                   `json:"characters"`
}

func New(db *sql.DB) *Registry {
	return &Registry{db: db, queries: queries.New(db)}
}

func (r *Registry) Import(ctx context.Context, title, author, text, characters string) (queries.Book, error) {
	title, author = strings.TrimSpace(title), strings.TrimSpace(author)
	chapters := splitChapters(text)
	if title == "" || len(chapters) == 0 {
		return queries.Book{}, ErrInvalid
	}
	names, err := validateNames(characters)
	if err != nil {
		return queries.Book{}, err
	}
	tx, err := r.db.BeginTx(ctx, nil)
	if err != nil {
		return queries.Book{}, err
	}
	defer tx.Rollback()
	q := r.queries.WithTx(tx)
	book, err := q.CreateBook(ctx, queries.CreateBookParams{Title: title, Author: author})
	if err != nil {
		return queries.Book{}, err
	}
	texts, err := saveChapters(ctx, q, book.ID, chapters)
	if err != nil {
		return queries.Book{}, err
	}
	if err := saveCharacters(ctx, q, book.ID, names, texts, nil); err != nil {
		return queries.Book{}, err
	}
	return book, tx.Commit()
}

func (r *Registry) List(ctx context.Context) ([]queries.Book, error) {
	return r.queries.ListBooks(ctx)
}

func (r *Registry) Index(ctx context.Context, bookID int64) (BookIndex, error) {
	tx, err := r.db.BeginTx(ctx, nil)
	if err != nil {
		return BookIndex{}, err
	}
	defer tx.Rollback()
	q := r.queries.WithTx(tx)
	book, err := getBook(ctx, q, bookID)
	if err != nil {
		return BookIndex{}, err
	}
	chapters, err := q.ListChapters(ctx, bookID)
	if err != nil {
		return BookIndex{}, err
	}
	list, err := q.ListCharacters(ctx, bookID)
	if err != nil {
		return BookIndex{}, err
	}
	appearances, err := q.ListAppearances(ctx, bookID)
	if err != nil {
		return BookIndex{}, err
	}
	byCharacter := make(map[int64][]queries.Appearance)
	for _, appearance := range appearances {
		byCharacter[appearance.CharacterID] = append(byCharacter[appearance.CharacterID], appearance)
	}
	entries := make([]Entry, 0, len(list))
	for _, character := range list {
		entries = append(entries, Entry{Character: character, Appearances: append([]queries.Appearance{}, byCharacter[character.ID]...)})
	}
	return BookIndex{Book: book, Chapters: chapters, Characters: entries}, tx.Commit()
}

func (r *Registry) Read(ctx context.Context, bookID int64) (queries.Book, []queries.Chapter, error) {
	book, err := getBook(ctx, r.queries, bookID)
	if err != nil {
		return queries.Book{}, nil, err
	}
	chapters, err := r.queries.ListChapterTexts(ctx, bookID)
	return book, chapters, err
}

func (r *Registry) SetCharacters(ctx context.Context, bookID int64, input string) error {
	names, err := validateNames(input)
	if err != nil {
		return err
	}
	tx, err := r.db.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer tx.Rollback()
	q := r.queries.WithTx(tx)
	if _, err := getBook(ctx, q, bookID); err != nil {
		return err
	}
	chapters, err := q.ListChapterTexts(ctx, bookID)
	if err != nil {
		return err
	}
	legacy, err := legacyExcerpts(ctx, q, bookID, chapters)
	if err != nil {
		return err
	}
	if err := q.DeleteBookAppearances(ctx, bookID); err != nil {
		return err
	}
	if err := q.DeleteBookCharacters(ctx, bookID); err != nil {
		return err
	}
	if err := saveCharacters(ctx, q, bookID, names, chapters, legacy); err != nil {
		return err
	}
	return tx.Commit()
}

func getBook(ctx context.Context, q *queries.Queries, bookID int64) (queries.Book, error) {
	book, err := q.GetBook(ctx, bookID)
	if errors.Is(err, sql.ErrNoRows) {
		return book, ErrMissing
	}
	return book, err
}

func validateNames(input string) ([]string, error) {
	names := namesFrom(input)
	if len(names) > 100 {
		return nil, ErrNames
	}
	for _, name := range names {
		if !utf8.ValidString(name) || utf8.RuneCountInString(name) > 120 {
			return nil, ErrNames
		}
	}
	return names, nil
}

type excerptKey struct {
	name    string
	chapter int64
}

func legacyExcerpts(ctx context.Context, q *queries.Queries, bookID int64, chapters []queries.Chapter) (map[excerptKey]string, error) {
	empty := make(map[int64]bool)
	for _, chapter := range chapters {
		if chapter.Body == "" {
			empty[chapter.Number] = true
		}
	}
	if len(empty) == 0 {
		return nil, nil
	}
	characters, err := q.ListCharacters(ctx, bookID)
	if err != nil {
		return nil, err
	}
	names := make(map[int64]string)
	for _, character := range characters {
		names[character.ID] = strings.ToLower(character.Name)
	}
	appearances, err := q.ListAppearances(ctx, bookID)
	if err != nil {
		return nil, err
	}
	excerpts := make(map[excerptKey]string)
	for _, appearance := range appearances {
		if empty[appearance.Chapter] {
			excerpts[excerptKey{names[appearance.CharacterID], appearance.Chapter}] = appearance.Excerpt
		}
	}
	return excerpts, nil
}

func saveCharacters(ctx context.Context, q *queries.Queries, bookID int64, names []string, chapters []queries.Chapter, legacy map[excerptKey]string) error {
	for _, name := range names {
		character, err := q.CreateCharacter(ctx, queries.CreateCharacterParams{BookID: bookID, Name: name})
		if err != nil {
			return err
		}
		if err := indexCharacter(ctx, q, character, chapters, legacy); err != nil {
			return err
		}
	}
	return nil
}

func saveChapters(ctx context.Context, q *queries.Queries, bookID int64, chapters []chapter) ([]queries.Chapter, error) {
	texts := make([]queries.Chapter, 0, len(chapters))
	for i, chapter := range chapters {
		item := queries.Chapter{BookID: bookID, Number: int64(i + 1), Title: chapter.title, Body: chapter.body}
		if err := q.CreateChapter(ctx, queries.CreateChapterParams(item)); err != nil {
			return nil, err
		}
		texts = append(texts, item)
	}
	return texts, nil
}

func indexCharacter(ctx context.Context, q *queries.Queries, character queries.Character, chapters []queries.Chapter, legacy map[excerptKey]string) error {
	pattern := regexp.MustCompile(`(?i)(?:^|[^\p{L}\p{M}\p{N}])(` + regexp.QuoteMeta(character.Name) + `)(?:$|[^\p{L}\p{M}\p{N}])`)
	for _, chapter := range chapters {
		excerpt, found := firstExcerpt(chapter.Body, pattern)
		if chapter.Body == "" {
			excerpt, found = legacy[excerptKey{strings.ToLower(character.Name), chapter.Number}]
		}
		if !found {
			continue
		}
		if err := q.CreateAppearance(ctx, queries.CreateAppearanceParams{
			BookID: character.BookID, CharacterID: character.ID, Chapter: chapter.Number, Excerpt: excerpt,
		}); err != nil {
			return err
		}
	}
	return nil
}
