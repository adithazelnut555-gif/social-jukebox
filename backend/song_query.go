package main

import (
	"regexp"
	"strings"
)

var multiSpaceRE = regexp.MustCompile(`\s+`)

type ParsedSongQuery struct {
	Raw          string `json:"raw"`
	Cleaned      string `json:"cleaned"`
	LooksLikeLyric bool   `json:"looks_like_lyric"`
	SearchQuery  string `json:"search_query"`
}

func ParseSongQuery(input string) ParsedSongQuery {
	raw := strings.TrimSpace(input)
	cleaned := multiSpaceRE.ReplaceAllString(raw, " ")
	if cleaned == "" {
		return ParsedSongQuery{Raw: raw}
	}

	lower := strings.ToLower(cleaned)
	isURL := strings.HasPrefix(lower, "http://") || strings.HasPrefix(lower, "https://")
	words := strings.Fields(cleaned)

	looksLikeLyric := !isURL && (len(words) >= 5 || strings.ContainsAny(cleaned, "/|•~…"))

	searchQuery := cleaned
	if looksLikeLyric {
		searchQuery = cleaned + " lyrics"
	}

	return ParsedSongQuery{
		Raw:            raw,
		Cleaned:        cleaned,
		LooksLikeLyric: looksLikeLyric,
		SearchQuery:    searchQuery,
	}
}
