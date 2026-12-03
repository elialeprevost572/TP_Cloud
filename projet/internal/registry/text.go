package registry

import (
	"regexp"
	"strings"
	"unicode/utf8"
)

type chapter struct {
	title string
	body  string
}

var chapterHeading = regexp.MustCompile(`(?i)^\s*(?:#{1,6}\s+)?(chapitre|chapter)\s+([0-9]+|[ivxlcdm]+)(\s*[:.\-–—]\s*.*|\s+.*)?\s*$`)

func splitChapters(text string) []chapter {
	title := "Chapitre 1"
	var body strings.Builder
	var chapters []chapter
	flush := func() {
		if content := strings.TrimSpace(body.String()); content != "" {
			chapters = append(chapters, chapter{title: title, body: content})
		}
		body.Reset()
	}
	for _, line := range strings.Split(strings.ReplaceAll(text, "\r\n", "\n"), "\n") {
		if chapterHeading.MatchString(line) {
			flush()
			title = strings.TrimSpace(strings.TrimLeft(strings.TrimSpace(line), "#"))
		} else {
			body.WriteString(line)
			body.WriteByte('\n')
		}
	}
	flush()
	return chapters
}

func namesFrom(input string) []string {
	var names []string
	seen := make(map[string]bool)
	for _, raw := range strings.FieldsFunc(input, func(r rune) bool { return r == '\n' || r == ',' }) {
		name := strings.TrimSpace(raw)
		key := strings.ToLower(name)
		if name != "" && !seen[key] {
			names = append(names, name)
			seen[key] = true
		}
	}
	return names
}

func firstExcerpt(text string, pattern *regexp.Regexp) (string, bool) {
	match := pattern.FindStringSubmatchIndex(text)
	if match == nil {
		return "", false
	}
	start, end := match[2], match[3]
	const breaks = ".!?\n"
	left := strings.LastIndexAny(text[:start], breaks) + 1
	right := len(text)
	if offset := strings.IndexAny(text[end:], breaks); offset >= 0 {
		right = end + offset + 1
	}
	// Keep excerpts readable even when the source has very long paragraphs.
	for distance := 0; start > left && distance < 120; distance++ {
		_, size := utf8.DecodeLastRuneInString(text[left:start])
		start -= size
	}
	for distance := 0; end < right && distance < 120; distance++ {
		_, size := utf8.DecodeRuneInString(text[end:right])
		end += size
	}
	return strings.TrimSpace(text[start:end]), true
}
