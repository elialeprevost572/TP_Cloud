package httpapi

import (
	"io"
	"log/slog"
	"net/http"
	"strconv"

	"github.com/a-h/templ"
	"registre/internal/database/queries"
)

func (h handler) newBook(w http.ResponseWriter, r *http.Request) {
	render(w, r, http.StatusOK, BookForm("Ajouter un livre", queries.Book{}, "/api/books", false))
}

func (h handler) editBook(w http.ResponseWriter, r *http.Request) {
	index, err := h.loadIndex(r)
	if err != nil {
		pageError(w, err)
		return
	}
	render(w, r, http.StatusOK, BookForm("Modifier le livre", index.Book, bookURL(index.Book.ID)+"/edit", true))
}

func (h handler) updateBook(w http.ResponseWriter, r *http.Request) {
	id, err := bookID(r)
	if err != nil {
		pageError(w, err)
		return
	}
	body, err := io.ReadAll(http.MaxBytesReader(w, r.Body, maxImport))
	if err != nil {
		badImport(w, err)
		return
	}
	input, err := parseForm(string(body))
	if err != nil {
		badImport(w, err)
		return
	}
	if err := h.store.EditBook(r.Context(), id, input.Title, input.Author, input.Text); err != nil {
		pageError(w, err)
		return
	}
	http.Redirect(w, r, bookURL(id), http.StatusSeeOther)
}

func (h handler) deleteBook(w http.ResponseWriter, r *http.Request) {
	id, err := bookID(r)
	if err == nil {
		err = h.store.RemoveBook(r.Context(), id)
	}
	if err != nil {
		pageError(w, err)
		return
	}
	http.Redirect(w, r, "/", http.StatusSeeOther)
}

func (h handler) characters(w http.ResponseWriter, r *http.Request) {
	h.renderCharacters(w, r, http.StatusOK, "")
}

func (h handler) renderCharacters(w http.ResponseWriter, r *http.Request, status int, message string) {
	index, err := h.loadIndex(r)
	if err != nil {
		pageError(w, err)
		return
	}
	render(w, r, status, Characters(index, message))
}

func (h handler) saveCharacter(w http.ResponseWriter, r *http.Request) {
	id, err := bookID(r)
	if err != nil {
		pageError(w, err)
		return
	}
	var character int64
	if r.PathValue("character") != "" {
		character, err = characterID(r)
		if err != nil {
			pageError(w, err)
			return
		}
	}
	r.Body = http.MaxBytesReader(w, r.Body, 8<<10)
	if err := r.ParseForm(); err != nil {
		badImport(w, err)
		return
	}
	if err := h.store.SaveCharacter(r.Context(), id, character, r.PostForm.Get("name")); err != nil {
		status, message := errorResponse(err)
		h.renderCharacters(w, r, status, message)
		return
	}
	http.Redirect(w, r, charactersURL(id), http.StatusSeeOther)
}

func (h handler) deleteCharacter(w http.ResponseWriter, r *http.Request) {
	id, err := bookID(r)
	if err != nil {
		pageError(w, err)
		return
	}
	character, err := characterID(r)
	if err == nil {
		err = h.store.RemoveCharacter(r.Context(), id, character)
	}
	if err != nil {
		pageError(w, err)
		return
	}
	http.Redirect(w, r, charactersURL(id), http.StatusSeeOther)
}

func pageError(w http.ResponseWriter, err error) {
	status, message := errorResponse(err)
	http.Error(w, message, status)
}

func render(w http.ResponseWriter, r *http.Request, status int, view templ.Component) {
	w.Header().Set("Content-Type", "text/html; charset=utf-8")
	w.WriteHeader(status)
	if err := view.Render(r.Context(), w); err != nil {
		slog.Error("render page", "error", err)
	}
}

func bookBack(id int64) string {
	if id == 0 {
		return "/"
	}
	return bookURL(id)
}

func charactersURL(id int64) string {
	return bookURL(id) + "/characters"
}

func characterURL(book, character int64) string {
	return charactersURL(book) + "/" + strconv.FormatInt(character, 10)
}
