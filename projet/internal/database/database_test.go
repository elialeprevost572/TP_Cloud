package database_test

import (
	"database/sql"
	"path/filepath"
	"testing"

	"registre/internal/database"
	"registre/internal/registry"
)

func TestUpgradeLegacyRegistry(t *testing.T) {
	dsn := filepath.Join(t.TempDir(), "legacy.db")
	legacy, err := sql.Open("sqlite3", dsn)
	if err != nil {
		t.Fatal(err)
	}
	_, err = legacy.Exec(`
		CREATE TABLE characters (id INTEGER PRIMARY KEY, name TEXT NOT NULL);
		CREATE TABLE appearances (
			id INTEGER PRIMARY KEY,
			character_id INTEGER NOT NULL REFERENCES characters(id),
			chapter INTEGER NOT NULL,
			excerpt TEXT NOT NULL
		);
		CREATE INDEX appearances_by_character ON appearances(character_id, chapter, id);
		INSERT INTO characters VALUES (1, 'Louise');
		INSERT INTO appearances VALUES (1, 1, 5, 'Louise arrive.');
		PRAGMA user_version = 1;
	`)
	if closeErr := legacy.Close(); closeErr != nil {
		t.Fatal(closeErr)
	}
	if err != nil {
		t.Fatal(err)
	}

	db, err := database.Open(t.Context(), dsn)
	if err != nil {
		t.Fatal(err)
	}
	defer db.Close()
	index, err := registry.New(db).Index(t.Context(), 1)
	if err != nil {
		t.Fatal(err)
	}
	if len(index.Chapters) != 1 || index.Chapters[0].Number != 5 ||
		len(index.Characters) != 1 || index.Characters[0].Name != "Louise" ||
		len(index.Characters[0].Appearances) != 1 || index.Characters[0].Appearances[0].Excerpt != "Louise arrive." {
		t.Fatalf("unexpected migrated index: %+v", index)
	}
}
