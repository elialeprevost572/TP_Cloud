package lum.common;

import java.util.UUID;

/** Espace de travail et rôle de l'appelant, déduits du jeton et de l'en-tête X-Workspace-Id. */
public record WorkspaceContext(UUID userId, UUID workspaceId, Role role) {

    private static final ThreadLocal<WorkspaceContext> CURRENT = new ThreadLocal<>();

    static void set(WorkspaceContext c) { CURRENT.set(c); }
    static void clear() { CURRENT.remove(); }

    /** Contexte courant ; 400 si l'en-tête X-Workspace-Id est absent. */
    public static WorkspaceContext require() {
        WorkspaceContext c = CURRENT.get();
        if (c == null) throw ApiException.badRequest("En-tête X-Workspace-Id requis");
        return c;
    }

    /** Contexte courant avec droit d'écriture ; 403 pour un lecteur. */
    public static WorkspaceContext requireWrite() {
        WorkspaceContext c = require();
        if (!c.role().canWrite()) throw ApiException.forbidden("Droits d'écriture requis");
        return c;
    }
}
