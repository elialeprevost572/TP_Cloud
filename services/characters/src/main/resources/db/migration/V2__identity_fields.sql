-- Identité (cahier des charges §6.2) : origine, famille mortelle et fratrie en texte libre,
-- en attendant les liens familiaux structurés. Le décès et le statut narratif restent des événements datés.
alter table characters add column origin text;
alter table characters add column family_note text;
