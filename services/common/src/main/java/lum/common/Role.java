package lum.common;

/** Rôles d'un utilisateur dans un espace de travail (MVP). */
public enum Role {
    OWNER, AUTHOR, READER;

    public boolean canWrite() { return this != READER; }
}
