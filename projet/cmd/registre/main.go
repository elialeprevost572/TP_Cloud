package main

import (
	"context"
	"log/slog"
	"net/http"
	"os"
	"time"

	"registre/internal/database"
	"registre/internal/httpapi"
	"registre/internal/registry"
)

func main() {
	slog.SetDefault(slog.New(slog.NewJSONHandler(os.Stdout, nil)))
	if err := run(); err != nil {
		slog.Error("server stopped", "error", err)
		os.Exit(1)
	}
}

func run() error {
	dsn := os.Getenv("DATABASE_DSN")
	if dsn == "" {
		dsn = "file:registre.db?_busy_timeout=5000"
	}
	addr := os.Getenv("HTTP_ADDR")
	if addr == "" {
		addr = ":8080"
	}
	db, err := database.Open(context.Background(), dsn)
	if err != nil {
		return err
	}
	defer db.Close()
	server := http.Server{
		Addr: addr, Handler: httpapi.New(registry.New(db)),
		ReadHeaderTimeout: 5 * time.Second,
		ReadTimeout:       30 * time.Second,
		WriteTimeout:      30 * time.Second,
		IdleTimeout:       60 * time.Second,
	}
	slog.Info("server started", "addr", addr)
	return server.ListenAndServe()
}
