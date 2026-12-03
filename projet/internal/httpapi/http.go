package httpapi

import (
	"encoding/json"
	"errors"
	"io"
	"log/slog"
	"mime"
	"net/http"
	"net/url"
	"strconv"
	"strings"

	"registre/internal/registry"
)

const maxImport = 16 << 20

func New(store *registry.Registry) http.Handler {
	api := handler{store: store}
	mux := http.NewServeMux()
	mux.HandleFunc("GET /{$}", api.home)
	mux.HandleFunc("GET /books/{id}", api.book)
	mux.HandleFunc("GET /books/new", api.newBook)
	mux.HandleFunc("GET /books/{id}/edit", api.editBook)
	mux.HandleFunc("POST /books/{id}/edit", api.updateBook)
	mux.HandleFunc("POST /books/{id}/delete", api.deleteBook)
	mux.HandleFunc("GET /books/{id}/characters", api.characters)
	mux.HandleFunc("POST /books/{id}/characters/new", api.saveCharacter)
	mux.HandleFunc("POST /books/{id}/characters/{character}/edit", api.saveCharacter)
	mux.HandleFunc("POST /books/{id}/characters/{character}/delete", api.deleteCharacter)
	mux.HandleFunc("GET /books/{id}/read", api.reader)
	mux.HandleFunc("POST /books/{id}/characters", api.setCharacters)
	mux.HandleFunc("GET /api/books", api.list)
	mux.HandleFunc("POST /api/books", api.create)
	mux.HandleFunc("GET /api/books/{id}", api.index)
	return mux
}

type handler struct {
	store *registry.Registry
}

type importInput struct {
	Title      string `json:"title"`
	Author     string `json:"author"`
	Text       string `json:"text"`
	Characters string `json:"characters"`
}

func (h handler) home(w http.ResponseWriter, r *http.Request) {
	books, err := h.store.List(r.Context())
	if err != nil {
		http.Error(w, "Bibliothèque indisponible", http.StatusInternalServerError)
		return
	}
	w.Header().Set("Content-Type", "text/html; charset=utf-8")
	if err := Home(books).Render(r.Context(), w); err != nil {
		slog.Error("render library", "error", err)
	}
}

func (h handler) book(w http.ResponseWriter, r *http.Request) {
	index, err := h.loadIndex(r)
	if err != nil {
		status, message := errorResponse(err)
		http.Error(w, message, status)
		return
	}
	w.Header().Set("Content-Type", "text/html; charset=utf-8")
	if err := Book(index).Render(r.Context(), w); err != nil {
		slog.Error("render book", "error", err)
	}
}

func (h handler) list(w http.ResponseWriter, r *http.Request) {
	books, err := h.store.List(r.Context())
	reply(w, http.StatusOK, books, err)
}

func (h handler) create(w http.ResponseWriter, r *http.Request) {
	r.Body = http.MaxBytesReader(w, r.Body, maxImport)
	var input importInput
	mediaType, _, _ := mime.ParseMediaType(r.Header.Get("Content-Type"))
	switch mediaType {
	case "application/json":
		decoder := json.NewDecoder(r.Body)
		decoder.DisallowUnknownFields()
		if err := decoder.Decode(&input); err != nil {
			badImport(w, err)
			return
		}
		if err := decoder.Decode(new(any)); err != io.EOF {
			badImport(w, err)
			return
		}
	case "application/x-www-form-urlencoded":
		// Read explicitly so the same limit applies to JSON and form uploads.
		raw, err := io.ReadAll(r.Body)
		if err != nil {
			badImport(w, err)
			return
		}
		input, err = parseForm(string(raw))
		if err != nil {
			badImport(w, err)
			return
		}
	default:
		write(w, http.StatusUnsupportedMediaType, map[string]string{"error": "format de requête non pris en charge"})
		return
	}
	book, err := h.store.Import(r.Context(), input.Title, input.Author, input.Text, input.Characters)
	if err != nil {
		reply(w, http.StatusCreated, nil, err)
		return
	}
	w.Header().Set("Location", bookURL(book.ID))
	if mediaType == "application/x-www-form-urlencoded" {
		http.Redirect(w, r, bookURL(book.ID), http.StatusSeeOther)
		return
	}
	reply(w, http.StatusCreated, book, nil)
}

func (h handler) index(w http.ResponseWriter, r *http.Request) {
	index, err := h.loadIndex(r)
	reply(w, http.StatusOK, index, err)
}

func (h handler) loadIndex(r *http.Request) (registry.BookIndex, error) {
	id, err := bookID(r)
	if err != nil {
		return registry.BookIndex{}, err
	}
	return h.store.Index(r.Context(), id)
}

func bookURL(id int64) string {
	return "/books/" + strconv.FormatInt(id, 10)
}

func badImport(w http.ResponseWriter, err error) {
	var sizeError *http.MaxBytesError
	if errors.As(err, &sizeError) {
		write(w, http.StatusRequestEntityTooLarge, map[string]string{"error": "le texte dépasse la taille maximale"})
		return
	}
	write(w, http.StatusBadRequest, map[string]string{"error": "corps de requête invalide"})
}

func errorResponse(err error) (int, string) {
	switch {
	case errors.Is(err, registry.ErrInvalid), errors.Is(err, registry.ErrNames), errors.Is(err, registry.ErrCharacterName):
		return http.StatusBadRequest, err.Error()
	case errors.Is(err, registry.ErrCharacterExists):
		return http.StatusConflict, err.Error()
	case errors.Is(err, registry.ErrMissing), errors.Is(err, registry.ErrCharacterMissing):
		return http.StatusNotFound, err.Error()
	default:
		slog.Error("request failed", "error", err)
		return http.StatusInternalServerError, "erreur interne"
	}
}

func reply(w http.ResponseWriter, status int, value any, err error) {
	if err != nil {
		status, message := errorResponse(err)
		write(w, status, map[string]string{"error": message})
		return
	}
	write(w, status, value)
}

func write(w http.ResponseWriter, status int, value any) {
	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(status)
	if err := json.NewEncoder(w).Encode(value); err != nil {
		slog.Error("response encoding failed", "error", err)
	}
}

func parseForm(body string) (importInput, error) {
	form, err := url.ParseQuery(body)
	return importInput{Title: form.Get("title"), Author: form.Get("author"), Text: form.Get("text"), Characters: form.Get("characters")}, err
}

func chapterNumbers(entry registry.Entry) string {
	numbers := make([]string, 0, len(entry.Appearances))
	for _, appearance := range entry.Appearances {
		numbers = append(numbers, strconv.FormatInt(appearance.Chapter, 10))
	}
	return strings.Join(numbers, ",")
}

func chapterTitle(index registry.BookIndex, number int64) string {
	for _, chapter := range index.Chapters {
		if chapter.Number == number {
			return chapter.Title
		}
	}
	return strconv.FormatInt(number, 10)
}

func bookID(r *http.Request) (int64, error) {
	id, err := strconv.ParseInt(r.PathValue("id"), 10, 64)
	if err != nil || id < 1 {
		return 0, registry.ErrMissing
	}
	return id, nil
}

func (h handler) reader(w http.ResponseWriter, r *http.Request) {
	id, err := bookID(r)
	if err != nil {
		http.NotFound(w, r)
		return
	}
	book, chapters, err := h.store.Read(r.Context(), id)
	if err != nil {
		status, message := errorResponse(err)
		http.Error(w, message, status)
		return
	}
	w.Header().Set("Content-Type", "text/html; charset=utf-8")
	if err := Reader(book, chapters).Render(r.Context(), w); err != nil {
		slog.Error("render reader", "error", err)
	}
}

func (h handler) setCharacters(w http.ResponseWriter, r *http.Request) {
	id, err := bookID(r)
	if err == nil {
		r.Body = http.MaxBytesReader(w, r.Body, 128<<10)
		if parseErr := r.ParseForm(); parseErr != nil {
			badImport(w, parseErr)
			return
		}
		if !r.PostForm.Has("characters") {
			http.Error(w, "champ characters requis", http.StatusBadRequest)
			return
		}
		err = h.store.SetCharacters(r.Context(), id, r.PostForm.Get("characters"))
	}
	if err != nil {
		status, message := errorResponse(err)
		http.Error(w, message, status)
		return
	}
	http.Redirect(w, r, bookURL(id), http.StatusSeeOther)
}

func characterID(r *http.Request) (int64, error) {
	id, err := strconv.ParseInt(r.PathValue("character"), 10, 64)
	if err != nil || id < 1 {
		return 0, registry.ErrCharacterMissing
	}
	return id, nil
}

func chapterAnchor(number int64) string {
	return "chapter-" + strconv.FormatInt(number, 10)
}

func readerURL(bookID int64) string {
	return bookURL(bookID) + "/read"
}
