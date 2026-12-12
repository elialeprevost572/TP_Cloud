package lum.characters;

import java.util.LinkedHashMap;
import java.util.Map;
import lum.characters.Facts.D;
import lum.common.ApiException;

/** Dates narratives partielles échangées en JSON : {year, label?, ordinal?} en entrée, {year, label, sortKey} en sortie. */
final class DateJson {
    private DateJson() {}

    /** Date lue dans une ligne SQL (colonnes « prefix + year / label / sort_key »), ou null si l'année est inconnue. */
    static Map<String, Object> of(Map<String, Object> row, String prefix) {
        if (row.get(prefix + "year") == null) return null;
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("year", row.get(prefix + "year"));
        d.put("label", row.get(prefix + "label"));
        d.put("sortKey", row.get(prefix + "sort_key"));
        d.put("bookId", row.get(prefix + "book_id"));
        return d;
    }

    /** null → pas de date ; sinon l'année est obligatoire. */
    static D parse(Object raw) {
        if (raw == null) return null;
        return FactsService.dateFromJson(raw);
    }

    static ApiException invalid(String field) { return ApiException.badRequest("Date invalide pour « " + field + " »"); }
}
