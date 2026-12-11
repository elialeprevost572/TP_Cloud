package lum.common;

/**
 * Rôles d'un utilisateur dans un espace de travail (cahier des charges §3.3).
 * OWNER : tout, dont les membres et la suppression. ADMIN : contenu et membres (hors propriétaires). AUTHOR et EDITOR : contenu. READER : lecture seule.
 */
public enum Role {
    OWNER, ADMIN, AUTHOR, EDITOR, READER;
    public boolean canWrite() { return this != READER; }
    public boolean canManageMembers() { return this == OWNER || this == ADMIN; }
}
