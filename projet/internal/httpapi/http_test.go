package httpapi_test

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"net/url"
	"path/filepath"
	"strconv"
	"strings"
	"testing"

	"registre/internal/database"
	"registre/internal/httpapi"
	"registre/internal/registry"
)

func TestImportAndBrowse(t *testing.T) {
	dsn := "file:" + filepath.Join(t.TempDir(), "books.db")
	db, err := database.Open(t.Context(), dsn)
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { db.Close() })
	handler := httpapi.New(registry.New(db))

	request := func(method, path, body, contentType string, status int) *httptest.ResponseRecorder {
		t.Helper()
		w := httptest.NewRecorder()
		r := httptest.NewRequest(method, path, strings.NewReader(body))
		r.Header.Set("Content-Type", contentType)
		handler.ServeHTTP(w, r)
		if w.Code != status {
			t.Fatalf("%s %s: got %d, want %d: %s", method, path, w.Code, status, w.Body)
		}
		return w
	}

	request(http.MethodPost, "/api/books", `{"title":"Vide","text":" "}`, "application/json", 400)
	first := request(http.MethodPost, "/api/books",
		`{"title":"Le refuge","author":"A. Auteur","characters":"Armand, Louise, louise","text":"Chapitre I — La porte\nArmand entre. Louise salue Armand.\nChapitre II\nLouise attend."}`, "application/json", 201)
	if got := first.Header().Get("Location"); got != "/books/1" {
		t.Fatalf("unexpected first book location: %s", got)
	}
	form := url.Values{"title": {"Un autre livre"}, "text": {"## Chapitre 1\nLouise dort."}, "characters": {"Louise"}}
	second := request(http.MethodPost, "/api/books", form.Encode(), "application/x-www-form-urlencoded", 303)
	if got := second.Header().Get("Location"); got != "/books/2" {
		t.Fatalf("unexpected second book location: %s", got)
	}

	load := func(path string) registry.BookIndex {
		t.Helper()
		w := request(http.MethodGet, path, "", "", 200)
		var index registry.BookIndex
		if err := json.Unmarshal(w.Body.Bytes(), &index); err != nil {
			t.Fatal(err)
		}
		return index
	}

	one, two := load("/api/books/1"), load("/api/books/2")
	if len(one.Characters) != 2 || len(one.Chapters) != 2 || len(two.Characters) != 1 {
		t.Fatalf("unexpected imported books: %+v %+v", one, two)
	}
	armand, louise, otherLouise := one.Characters[0], one.Characters[1], two.Characters[0]
	if armand.Name != "Armand" || len(armand.Appearances) != 1 || armand.Appearances[0].Chapter != 1 ||
		louise.Name != "Louise" || len(louise.Appearances) != 2 || louise.Appearances[1].Chapter != 2 ||
		otherLouise.Name != "Louise" || otherLouise.ID == louise.ID || len(otherLouise.Appearances) != 1 {
		t.Fatalf("unexpected character index: %+v %+v %+v", armand, louise, otherLouise)
	}
	if len(two.Chapters) != 1 || otherLouise.Appearances[0].Excerpt != "Louise dort." {
		t.Fatalf("unexpected second book: %+v", two)
	}

	if err := db.Close(); err != nil {
		t.Fatal(err)
	}
	reopened, err := database.Open(t.Context(), dsn)
	if err != nil {
		t.Fatal(err)
	}
	defer reopened.Close()
	handler = httpapi.New(registry.New(reopened))

	home := request(http.MethodGet, "/", "", "", 200)
	if !strings.Contains(home.Body.String(), "Ajouter un livre") || !strings.Contains(home.Body.String(), "Le refuge") {
		t.Fatal("library page does not display the import form and imported book")
	}
	page := request(http.MethodGet, "/books/1", "", "", 200)
	if !strings.Contains(page.Body.String(), "Chapitre II") || !strings.Contains(page.Body.String(), "Gérer les personnages") ||
		strings.Contains(page.Body.String(), `name="name"`) {
		t.Fatal("book page should link to the character manager without rendering its form")
	}
	createPage := request(http.MethodGet, "/books/new", "", "", 200)
	if !strings.Contains(createPage.Body.String(), `name="text"`) || strings.Contains(createPage.Body.String(), `name="characters"`) {
		t.Fatal("book creation form should only ask for book information")
	}
	characterPage := request(http.MethodGet, "/books/1/characters", "", "", 200)
	if !strings.Contains(characterPage.Body.String(), "Louise attend.") || !strings.Contains(characterPage.Body.String(), "Ajouter le personnage") {
		t.Fatal("character page should display mentions and the character form")
	}
	reader := request(http.MethodGet, "/books/1/read", "", "", 200)
	if !strings.Contains(reader.Body.String(), "Armand entre.") || !strings.Contains(reader.Body.String(), "#chapter-2") {
		t.Fatal("reader does not display full text and the chapter navigation")
	}
	update := url.Values{"characters": {"Louise\nirène\nArm"}}
	request(http.MethodPost, "/books/1/characters", update.Encode(), "application/x-www-form-urlencoded", 303)
	updated := load("/api/books/1")
	for _, character := range updated.Characters {
		if character.Name == "Armand" || (character.Name != "Louise" && len(character.Appearances) != 0) {
			t.Fatalf("unexpected character after update: %+v", character)
		}
	}
	if len(updated.Characters) != 3 || len(load("/api/books/2").Characters) != 1 {
		t.Fatal("character settings did not stay scoped to the edited book")
	}
	formType := "application/x-www-form-urlencoded"
	personForm := url.Values{"name": {"Éloïse"}}
	request(http.MethodPost, "/books/1/characters/new", personForm.Encode(), formType, 303)
	request(http.MethodPost, "/books/1/characters/new", url.Values{"name": {"éloïse"}}.Encode(), formType, 409)
	var personID int64
	for _, person := range load("/api/books/1").Characters {
		if person.Name == "Éloïse" {
			personID = person.ID
		}
	}
	if personID == 0 {
		t.Fatal("character wasn't created")
	}
	personPath := "/books/1/characters/" + strconv.FormatInt(personID, 10)
	rename := url.Values{"name": {"Armand"}}.Encode()
	request(http.MethodPost, "/books/2/characters/"+strconv.FormatInt(personID, 10)+"/edit", rename, formType, 404)
	request(http.MethodPost, personPath+"/edit", rename, formType, 303)
	afterRename := load("/api/books/1")
	if afterRename.Characters[1].Name != "Armand" || afterRename.Characters[1].ID != personID || len(afterRename.Characters[1].Appearances) != 1 {
		t.Fatalf("rename should keep the ID and refresh mentions: %+v", afterRename.Characters)
	}
	request(http.MethodGet, "/books/1/edit", "", "", 200)
	newBook := url.Values{"title": {"Nouveau titre"}, "text": {"Chapitre 1\nLouise arrive.\nChapitre 2\nArmand répond."}}
	request(http.MethodPost, "/books/1/edit", newBook.Encode(), formType, 303)
	reindexed := load("/api/books/1")
	if reindexed.Book.Title != "Nouveau titre" || len(reindexed.Characters[1].Appearances) != 1 ||
		reindexed.Characters[1].Appearances[0].Chapter != 2 {
		t.Fatalf("edit should update book information and reindex characters: %+v", reindexed)
	}
	request(http.MethodPost, personPath+"/delete", "", formType, 303)
	if len(load("/api/books/1").Characters) != 3 {
		t.Fatal("character was not deleted")
	}
	request(http.MethodPost, "/books/1/delete", "", formType, 303)
	request(http.MethodGet, "/api/books/1", "", "", 404)
	if len(load("/api/books/2").Characters) != 1 {
		t.Fatal("deleting the first book should not affect the second")
	}
	request(http.MethodGet, "/api/books/99", "", "", 404)
	request(http.MethodPost, "/characters/1/appearances", "", "application/json", 404)
}
