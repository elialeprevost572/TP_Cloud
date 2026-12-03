.DEFAULT_GOAL := test

BIN := $(CURDIR)/bin
SQLC_VERSION := v1.31.1
TEMPL_VERSION := v0.3.960

.PHONY: tools generate test run

tools:
	@if [ "$$("$(BIN)/sqlc" version 2>/dev/null)" != "$(SQLC_VERSION)" ]; then \
		mkdir -p "$(BIN)" && GOBIN="$(BIN)" go install github.com/sqlc-dev/sqlc/cmd/sqlc@$(SQLC_VERSION); \
	fi
	@if [ "$$("$(BIN)/templ" version 2>/dev/null)" != "$(TEMPL_VERSION)" ]; then \
		mkdir -p "$(BIN)" && GOBIN="$(BIN)" go install github.com/a-h/templ/cmd/templ@$(TEMPL_VERSION); \
	fi

generate: tools
	"$(BIN)/sqlc" generate
	"$(BIN)/templ" generate

test:
	go test ./...

run:
	@set -e; \
	if [ -f .env ]; then set -a; . ./.env; set +a; fi; \
	exec go run ./cmd/registre
