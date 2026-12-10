package lum.characters;

import java.util.Map;
import java.util.UUID;

/** Types d'entrée partagés par les endpoints de saisie et par l'import en lot. */
public final class Facts {
    private Facts() {}

    /** Date narrative partielle : année seule, ou année + libellé + ordre dans l'année. */
    public record D(Integer year, String label, Integer ordinal) {}
    public record SnapshotIn(D date, Integer ageStated, Map<String, Number> values, String rankCode, String state,
                             String role, String comment, String status, String eventName) {}
    public record MembershipIn(String organization, String orgType, String relationKind, String role, D from, D to,
                               String status, String comment) {}
    public record CommandIn(String organization, String function, D from, D to, String status, String comment) {}
    public record ItemIn(String name, String description, String category, Boolean ultimate, D date, String status) {}
    public record EventIn(String kind, String name, D date, String status, String comment) {}
    public record RankIn(String code, D date, String status, String comment) {}
    public record RescueIn(UUID rescuerId, String rescuerName, D date, String danger, String status) {}
}
