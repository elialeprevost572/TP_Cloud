package lum.characters;

import java.util.List;
import java.util.Map;

/** Rendu Markdown d'une fiche, dans l'ordre normalisé des rubriques. Les rubriques vides sont omises. */
public final class MarkdownSheet {
    private MarkdownSheet() {}

    @SuppressWarnings("unchecked")
    public static String render(Map<String, Object> sheet) {
        Map<String, Object> s = (Map<String, Object>) sheet.get("sections");
        StringBuilder md = new StringBuilder("### ").append(sheet.get("displayName")).append("\n\n");

        var orgs = (List<Map<String, Object>>) s.get("organization");
        var parents = (List<Map<String, Object>>) s.get("parent");
        if (!orgs.isEmpty()) md.append("**Organisation :** ").append(join(orgs, "organization")).append("  \n");
        if (!parents.isEmpty()) md.append("**Parent divin :** ").append(join(parents, "organization")).append("  \n");
        var cmd = (List<Map<String, Object>>) s.get("command");
        if (!cmd.isEmpty()) {
            md.append("**Commandement :** ");
            for (int i = 0; i < cmd.size(); i++) {
                var c = cmd.get(i);
                if (i > 0) md.append(" ; ");
                md.append(c.get("function"));
                if (c.get("organization") != null) md.append(" (").append(c.get("organization")).append(")");
                if (c.get("from") != null) md.append(", depuis ").append(when((Map<String, Object>) c.get("from")));
                if (c.get("to") != null) md.append(", jusqu'à ").append(when((Map<String, Object>) c.get("to")));
                md.append(status(c));
            }
            md.append("  \n");
        }
        var ranks = (Map<String, Object>) s.get("ranks");
        if (!((String) ranks.get("chain")).isEmpty()) md.append("**Rang :** ").append(ranks.get("chain")).append("  \n");
        var weapons = (List<Map<String, Object>>) s.get("weapons");
        if (!weapons.isEmpty()) md.append("**Arme :** ").append(join(weapons, "name")).append("  \n");
        var spec = (List<String>) s.get("specialties");
        if (!spec.isEmpty()) md.append("**Spécialité :** ").append(String.join(", ", spec)).append("  \n");
        var powers = (List<Map<String, Object>>) s.get("powers");
        if (!powers.isEmpty()) md.append("\n**Pouvoirs spéciaux :** ").append(join(powers, "name")).append("\n");
        var techs = (List<Map<String, Object>>) s.get("techniques");
        if (!techs.isEmpty()) {
            md.append("\n**Techniques secrètes :**\n\n");
            for (var t : techs) {
                md.append("- **").append(t.get("name")).append(Boolean.TRUE.equals(t.get("isUltimate")) ? " — Technique ultime" : "").append(".** ");
                if (t.get("description") != null) md.append(t.get("description"));
                md.append(status(t)).append("\n");
            }
        }
        var stats = (Map<String, Object>) s.get("timeline");
        var snaps = (List<Map<String, Object>>) stats.get("snapshots");
        if (!snaps.isEmpty()) md.append("\n");
        for (var sn : snaps) {
            var d = (Map<String, Object>) sn.get("date");
            md.append("**").append(d.get("year"));
            if (d.get("label") != null) md.append(" — ").append(d.get("label"));
            if (sn.get("ageStated") != null) md.append(", ").append(sn.get("ageStated")).append(" ans");
            md.append(".** ");
            var vals = (Map<String, Object>) sn.get("values");
            StringBuilder v = new StringBuilder();
            for (var e : vals.entrySet()) {
                if (e.getValue() == null) continue;
                if (v.length() > 0) v.append(" · ");
                v.append(e.getKey()).append(' ').append(((Number) e.getValue()).intValue() == ((Number) e.getValue()).doubleValue()
                        ? String.valueOf(((Number) e.getValue()).intValue()) : e.getValue().toString());
            }
            if (v.length() > 0) md.append(v).append(". ");
            if (sn.get("average") != null) md.append("Moyenne ").append(sn.get("average")).append(". ");
            if (sn.get("rank") != null) md.append("Rang : ").append(sn.get("rank")).append(". ");
            if (sn.get("role") != null) md.append("Rôle : ").append(sn.get("role")).append(". ");
            if (sn.get("physicalState") != null) md.append("État : ").append(sn.get("physicalState")).append(". ");
            if (sn.get("comment") != null) md.append(sn.get("comment"));
            md.append(status(sn)).append("\n\n");
        }
        var rescues = (List<Map<String, Object>>) s.get("rescues");
        if (!rescues.isEmpty()) {
            md.append("**Sauvetages :** ");
            for (int i = 0; i < rescues.size(); i++) {
                var r = rescues.get(i);
                if (i > 0) md.append(" ; ");
                md.append("SAUVE_PAR".equals(r.get("direction")) ? "sauvé(e) par " : "a sauvé ").append(r.get("otherName"));
                if (r.get("date") != null) md.append(" (").append(when((Map<String, Object>) r.get("date"))).append(")");
            }
            md.append("\n\n");
        }
        var dep = (List<Map<String, Object>>) s.get("departure");
        for (var e : dep) {
            md.append("**").append(e.get("name")).append("**");
            if (e.get("date") != null) md.append(" — ").append(when((Map<String, Object>) e.get("date")));
            md.append(status(e)).append("\n\n");
        }
        return md.toString();
    }

    private static String when(Map<String, Object> d) {
        return d.get("label") != null ? d.get("label") + " " + d.get("year") : String.valueOf(d.get("year"));
    }

    private static String status(Map<String, Object> m) {
        Object st = m.get("validationStatus");
        if (st == null || "CONFIRME".equals(st)) return "";
        String label = switch (st.toString()) {
            case "PROVISOIRE" -> "provisoire";
            case "HYPOTHESE" -> "hypothèse";
            case "SUGGESTION_IA" -> "suggestion IA";
            case "A_VERIFIER" -> "à vérifier";
            case "REJETE" -> "rejeté";
            default -> "inconnu";
        };
        return " _(" + label + ")_";
    }

    private static String join(List<Map<String, Object>> items, String key) {
        StringBuilder sb = new StringBuilder();
        for (var i : items) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append(i.get(key)).append(status(i));
        }
        return sb.toString();
    }
}
