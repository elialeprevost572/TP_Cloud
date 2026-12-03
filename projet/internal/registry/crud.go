package registry

import (
	"context"
	"database/sql"
	"errors"
	"strings"

	"registre/internal/database/queries"
)

var (
	ErrCharacterMissing = errors.New("personnage introuvable")
	ErrCharacterName    = errors.New("un nom de personnage valide est requis")
	ErrCharacterExists  = errors.New("ce personnage existe déjà dans le livre")
)

func (r *Registry) EditBook(ctx context.Context, id int64, title, author, text string) error {
	title = strings.TrimSpace(title)
	if title == "" {
		return ErrInvalid
	}
	chapters := splitChapters(text)
	if len(chapters) == 0 && strings.TrimSpace(text) != "" {
		return ErrInvalid
	}
	return r.change(ctx, func(q *queries.Queries) error {
		count, err := q.UpdateBook(ctx, queries.UpdateBookParams{ID: id, Title: title, Author: strings.TrimSpace(author)})
		if err != nil {
			return err
		}
		if count == 0 {
			return ErrMissing
		}
		if len(chapters) == 0 {
			return nil
		}
		if err := q.DeleteBookAppearances(ctx, id); err != nil {
			return err
		}
		if err := q.DeleteChapters(ctx, id); err != nil {
			return err
		}
		texts, err := saveChapters(ctx, q, id, chapters)
		if err != nil {
			return err
		}
		characters, err := q.ListCharacters(ctx, id)
		if err != nil {
			return err
		}
		for _, character := range characters {
			if err := indexCharacter(ctx, q, character, texts, nil); err != nil {
				return err
			}
		}
		return nil
	})
}

func (r *Registry) RemoveBook(ctx context.Context, id int64) error {
	return r.change(ctx, func(q *queries.Queries) error {
		if _, err := getBook(ctx, q, id); err != nil {
			return err
		}
		if err := q.DeleteBookAppearances(ctx, id); err != nil {
			return err
		}
		if err := q.DeleteBookCharacters(ctx, id); err != nil {
			return err
		}
		if err := q.DeleteChapters(ctx, id); err != nil {
			return err
		}
		return q.DeleteBook(ctx, id)
	})
}

// SaveCharacter creates a character when id is zero, or renames the given character.
func (r *Registry) SaveCharacter(ctx context.Context, bookID, id int64, name string) error {
	name = strings.TrimSpace(name)
	if names, err := validateNames(name); err != nil || len(names) != 1 || names[0] != name {
		return ErrCharacterName
	}
	return r.change(ctx, func(q *queries.Queries) error {
		if _, err := getBook(ctx, q, bookID); err != nil {
			return err
		}
		characters, err := q.ListCharacters(ctx, bookID)
		if err != nil {
			return err
		}
		for _, character := range characters {
			if character.ID != id && strings.EqualFold(character.Name, name) {
				return ErrCharacterExists
			}
		}
		chapters, err := q.ListChapterTexts(ctx, bookID)
		if err != nil {
			return err
		}
		var character queries.Character
		var legacy map[excerptKey]string
		if id == 0 {
			character, err = q.CreateCharacter(ctx, queries.CreateCharacterParams{BookID: bookID, Name: name})
		} else {
			legacy, err = legacyExcerpts(ctx, q, bookID, chapters)
			if err != nil {
				return err
			}
			character, err = q.UpdateCharacter(ctx, queries.UpdateCharacterParams{ID: id, BookID: bookID, Name: name})
			if errors.Is(err, sql.ErrNoRows) {
				return ErrCharacterMissing
			}
			if err == nil {
				err = q.DeleteCharacterAppearances(ctx, queries.DeleteCharacterAppearancesParams{BookID: bookID, CharacterID: id})
			}
		}
		if err != nil {
			return err
		}
		return indexCharacter(ctx, q, character, chapters, legacy)
	})
}

func (r *Registry) RemoveCharacter(ctx context.Context, bookID, id int64) error {
	return r.change(ctx, func(q *queries.Queries) error {
		if err := q.DeleteCharacterAppearances(ctx, queries.DeleteCharacterAppearancesParams{BookID: bookID, CharacterID: id}); err != nil {
			return err
		}
		count, err := q.DeleteCharacter(ctx, queries.DeleteCharacterParams{BookID: bookID, ID: id})
		if err != nil {
			return err
		}
		if count == 0 {
			return ErrCharacterMissing
		}
		return nil
	})
}

func (r *Registry) change(ctx context.Context, operation func(*queries.Queries) error) error {
	tx, err := r.db.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer tx.Rollback()
	if err := operation(r.queries.WithTx(tx)); err != nil {
		return err
	}
	return tx.Commit()
}
