package database

import (
	"context"
	"database/sql"
	_ "embed"
	"fmt"

	"github.com/mattn/go-sqlite3"
)

//go:embed 001_init.sql
var schema string

//go:embed import_legacy.sql
var importLegacy string

func init() {
	sql.Register("registre-sqlite", &sqlite3.SQLiteDriver{
		ConnectHook: func(conn *sqlite3.SQLiteConn) error {
			_, err := conn.Exec("PRAGMA foreign_keys = ON", nil)
			return err
		},
	})
}

func Open(ctx context.Context, dsn string) (*sql.DB, error) {
	db, err := sql.Open("registre-sqlite", dsn)
	if err != nil {
		return nil, err
	}
	db.SetMaxOpenConns(1)
	if err := migrate(ctx, db); err != nil {
		db.Close()
		return nil, err
	}
	return db, nil
}

func migrate(ctx context.Context, db *sql.DB) error {
	tx, err := db.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer tx.Rollback()
	var version int
	if err := tx.QueryRowContext(ctx, "PRAGMA user_version").Scan(&version); err != nil {
		return err
	}
	var booksTable int
	if err := tx.QueryRowContext(ctx, "SELECT count(*) FROM sqlite_schema WHERE type = 'table' AND name = 'books'").Scan(&booksTable); err != nil {
		return err
	}
	if version == 2 && booksTable == 1 {
		return tx.Commit()
	}
	if version < 0 || version > 1 {
		return fmt.Errorf("schéma SQLite incompatible (version %d)", version)
	}
	legacy := version == 1 && booksTable == 0
	if legacy {
		if _, err := tx.ExecContext(ctx, `
			ALTER TABLE appearances RENAME TO legacy_appearances;
			ALTER TABLE characters RENAME TO legacy_characters;
		`); err != nil {
			return fmt.Errorf("préparation de l’ancien registre: %w", err)
		}
	}
	if booksTable == 0 {
		if _, err := tx.ExecContext(ctx, schema); err != nil {
			return fmt.Errorf("création du schéma: %w", err)
		}
	}
	if legacy {
		if _, err := tx.ExecContext(ctx, importLegacy); err != nil {
			return fmt.Errorf("import de l’ancien registre: %w", err)
		}
	}
	if _, err := tx.ExecContext(ctx, "PRAGMA user_version = 2"); err != nil {
		return err
	}
	return tx.Commit()
}
