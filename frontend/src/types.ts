export type Workspace = { id: string; name: string; role: 'OWNER' | 'ADMIN' | 'AUTHOR' | 'EDITOR' | 'READER' }
export type Me = { id: string; email: string; displayName: string; workspaces: Workspace[] }
export type Universe = { id: string; name: string; description?: string; genre?: string }
export type Series = { id: string; universeId?: string; title: string; description?: string; genre?: string; synopsis?: string; writingStatus?: string }
export type Book = {
  id: string; seriesId?: string; universeId?: string; title: string; subtitle?: string; volumeNumber?: number
  synopsis?: string; writingStatus?: string; readingOrder?: number; chapterCount: number; partCount: number; wordCount: number
}
export type Part = { id: string; bookId: string; title: string; description?: string; number?: number; position: number; parentPartId?: string }
export type ChapterSummary = {
  id: string; bookId: string; partId?: string; displayNumber?: string; title: string; position: number
  narrativeLabel?: string; narrativeSortKey?: number; analysisStatus: string; candidatesCount: number
  ambiguousCount: number; wordCount: number; versionNumber: number; writingStatus?: string
}
export type Block = { id: string; position: number; text: string }
export type ChapterDetail = ChapterSummary & {
  currentVersionId?: string; blocks: Block[]; previousChapterId?: string; nextChapterId?: string; summary?: string
}
export type Option = { characterId: string; score: number; displayName: string }
export type Candidate = {
  id: string; blockId: string; start: number; end: number; quote: string; matchedAlias: string; confidence: number
  status: 'SUGGERE' | 'AMBIGU' | 'A_REVOIR' | 'CONFIRME' | 'REJETE'; origin: string
  suggestedCharacterId?: string; resolvedCharacterId?: string; options: Option[]
}
export type CharacterSummary = { id: string; displayName: string; firstName: string; importance: number; description?: string }
export type NarrativeDate = { year: number; label?: string | null; sortKey?: number }
export type Snapshot = {
  id: string; date: NarrativeDate; ageStated?: number; values: Record<string, number | null>; average?: number | null
  rank?: string; event?: string; physicalState?: string; role?: string; comment?: string; validationStatus: string
}
export type Stats = {
  indicators: string[]; snapshots: Snapshot[]; latest?: Snapshot
  annual: { year: number; annualAverages: Record<string, number | null>; bestSnapshot?: { date: NarrativeDate; average: number }; count: number }[]
  maxima: Record<string, { value: number; date: NarrativeDate } | null>
}
export type Dated = { from?: NarrativeDate | null; to?: NarrativeDate | null; validationStatus?: string; [k: string]: unknown }
export type BingoBook = {
  id: string; displayName: string; asOf?: { year: number; ordinal: number } | null; description?: string; currentRank?: string; narrativeStatus: string
  age?: { kind: string; value?: number; year?: number; basedOnYear?: number; birthYear?: number } | null
  names: { kind: string; value: string }[]; aliases: { value: string; category: string }[]
  sectionOrder: { key: string; title: string }[]
  sections: {
    name: string
    organization: Dated[]; parent: Dated[]; command: Dated[]
    ranks: { chain: string; history: { code: string; date: NarrativeDate; validationStatus: string; comment?: string }[] }
    weapons: Dated[]; specialties: string[]; powers: Dated[]; techniques: Dated[]
    timeline: Stats
    injuries: { kind?: string; date?: NarrativeDate | null; state: string; severity?: string; healedDate?: NarrativeDate | null; healer?: string; consequences?: string; treatment?: string; permanentEffects?: string; validationStatus?: string }[]
    events: { name: string; category: string; role?: string; date?: NarrativeDate }[]
    rescues: { direction: string; otherId: string; otherName: string; danger?: string; date?: NarrativeDate; validationStatus: string }[]
    departure: { category: string; name: string; description?: string; date?: NarrativeDate; validationStatus: string }[]
  }
}
export type Rank = { id: string; code: string; position: number; description?: string }

export const WRITING_STATUSES = [
  { value: 'BROUILLON', label: 'Brouillon' }, { value: 'EN_COURS', label: 'En cours de rédaction' },
  { value: 'EN_RELECTURE', label: 'En relecture' }, { value: 'TERMINE', label: 'Terminé' },
]

export function when(d?: NarrativeDate | null): string {
  if (!d) return 'date inconnue'
  return d.label ? `${d.year} — ${d.label}` : String(d.year)
}

/** Clé de tri narrative d'un chapitre (année × 10 000 + ordre) → paramètres as_of de l'API. */
export function asOfFromKey(key?: number | null): { year: number; ordinal: number } | null {
  if (!key) return null
  return { year: Math.floor(key / 10000), ordinal: key % 10000 }
}

export const STATUS_LABEL: Record<string, string> = {
  CONFIRME: 'confirmé', PROVISOIRE: 'provisoire', HYPOTHESE: 'hypothèse', SUGGESTION_IA: 'suggestion IA',
  A_VERIFIER: 'à vérifier', REJETE: 'rejeté', INCONNU: 'inconnu',
}

/** Moments de l'année proposés par le sélecteur temporel (ordinal des dates narratives). */
export const MOMENTS: { label: string; ordinal: number }[] = [
  { label: 'Toute l’année', ordinal: 9999 }, { label: 'Début d’été', ordinal: 200 }, { label: 'Guérilla', ordinal: 400 },
  { label: 'Avant le Styx / Labyrinthe', ordinal: 500 }, { label: 'Après le Styx', ordinal: 520 },
  { label: 'Manhattan', ordinal: 600 }, { label: 'Après Manhattan', ordinal: 700 }, { label: 'Fin d’été', ordinal: 800 },
]

/** Date narrative d'un chapitre à partir d'une année et d'un moment (ordinal « 9999 » = toute l'année). Sans année : aucune date. */
export function narrativeFrom(year: string | number | null | undefined, moment: string): { label: string | null; key: number | null } {
  if (year == null || String(year).trim() === '') return { label: null, key: null }
  const y = Number(year)
  const mo = MOMENTS.find((m) => String(m.ordinal) === moment)
  const whole = moment === '9999' || !mo
  return { label: `${whole ? '' : mo.label + ' '}${y}`, key: y * 10000 + (whole ? 0 : Number(moment)) }
}

/** Opération inverse : année et moment (valeur de sélecteur) déduits de la clé de tri d'un chapitre. */
export function narrativeParts(key?: number | null): { year: string; moment: string } {
  if (!key) return { year: '', moment: '9999' }
  const ord = key % 10000
  return { year: String(Math.floor(key / 10000)), moment: MOMENTS.some((m) => m.ordinal === ord) ? String(ord) : '9999' }
}

/** Niveaux d'importance narrative d'un personnage (cahier des charges §13.3). */
export const IMPORTANCE_LABELS = [
  'Simple mention', 'Figuration', 'Intervention mineure', 'Rôle secondaire significatif', 'Rôle majeur', 'Personnage central',
]

/** Statut narratif d'un personnage, déduit de ses événements de vie datés. */
export const NARRATIVE_STATUS_LABEL: Record<string, string> = {
  VIVANT: 'Vivant', DECEDE: 'Décédé', DESERTEUR: 'Déserteur', PARTI: 'Parti', DISPARU: 'Disparu',
  PRESUME_MORT: 'Présumé mort', RESSUSCITE: 'Ressuscité', RETIRE: 'Retiré',
}

/** Changements de statut qu'on peut saisir (catégories d'événements de vie). */
export const LIFE_KINDS = [
  { value: 'DECES', label: 'Décès' }, { value: 'MORT_PRESUMEE', label: 'Mort présumée' }, { value: 'DISPARITION', label: 'Disparition' },
  { value: 'RESURRECTION', label: 'Résurrection' }, { value: 'RETOUR', label: 'Retour' }, { value: 'DEFECTION', label: 'Défection' },
  { value: 'DEPART', label: 'Départ' }, { value: 'RETRAIT', label: 'Retrait' },
]

export const VALIDATION_STATUSES = Object.entries(STATUS_LABEL).map(([value, label]) => ({ value, label }))

/** Date narrative partielle pour l'API des faits : année + moment (« toute l'année » = pas de libellé). */
export function dateFrom(year: string | number, moment: string): { year: number; label: string | null; ordinal: number | null } {
  const mo = MOMENTS.find((m) => String(m.ordinal) === moment)
  const whole = !mo || mo.ordinal === 9999
  return { year: Number(year), label: whole ? null : mo.label, ordinal: whole ? null : mo.ordinal }
}

export type CharacterDetail = {
  id: string; displayName: string; gender?: string; species?: string; birthYear?: number; importance: number
  description?: string; origin?: string; familyNote?: string; finalSituation?: string
  names: { kind: string; value: string }[]
  aliases: { id: string; value: string; category: string; source: string }[]
  books: { bookId: string; seriesId?: string; linkType: string }[]
}
export type LifeEvent = { id: string; category: string; name: string; comment?: string; date?: NarrativeDate | null; validationStatus: string }
export type Membership = {
  id: string; organizationId?: string; relationKind: string; organization: string; orgType: string; role?: string
  from?: NarrativeDate | null; to?: NarrativeDate | null; validationStatus: string; comment?: string
}

export const ORG_TYPE_LABEL: Record<string, string> = {
  BUNGALOW: 'Bungalow', FACTION: 'Faction', ARMEE: 'Armée', EQUIPE: 'Équipe', ALLIANCE: 'Alliance',
  FAMILLE: 'Famille', INSTITUTION: 'Institution', UNITE_MILITAIRE: 'Unité militaire', DIVINITE: 'Divinité',
}
export type Organization = {
  id: string; name: string; orgType: string; description?: string; symbol?: string; parentId?: string; parentName?: string
  founded?: NarrativeDate | null; dissolved?: NarrativeDate | null; memberCount: number
}
export type OrganizationDetail = Organization & {
  members: { id: string; characterId: string; characterName: string; relationKind: string; role?: string; from?: NarrativeDate | null; to?: NarrativeDate | null; validationStatus: string }[]
  commands: { id: string; characterId: string; characterName: string; function: string; from?: NarrativeDate | null; to?: NarrativeDate | null; validationStatus: string }[]
  children: { id: string; name: string }[]
}
export type Command = {
  id: string; function: string; organizationId?: string; organization?: string
  from?: NarrativeDate | null; to?: NarrativeDate | null; validationStatus: string; comment?: string
}

export const TECHNIQUE_CATEGORY_LABEL: Record<string, string> = {
  MARTIALE: 'Technique martiale', ELEMENTAIRE: 'Technique élémentaire', DEFENSIVE: 'Technique défensive', OFFENSIVE: 'Technique offensive',
  DEPLACEMENT: 'Technique de déplacement', SOUTIEN: 'Technique de soutien', INTERDITE: 'Technique interdite', ULTIME: 'Technique ultime', COMBINEE: 'Technique combinée',
}
export type RegistryType = 'weapons' | 'powers' | 'techniques' | 'specialties'
export type RegistryItem = { id: string; name: string; usage: number; [k: string]: unknown }
export type Holding = {
  id: string; itemId: string; name: string; validationStatus?: string
  from?: NarrativeDate | null; to?: NarrativeDate | null; awakened?: NarrativeDate | null; firstUse?: NarrativeDate | null
  acquisitionMode?: string; masteryLevel?: string; restrictions?: string; comment?: string
}

export const SEVERITY_LABEL: Record<string, string> = { LEGERE: 'Légère', MODEREE: 'Modérée', GRAVE: 'Grave', CRITIQUE: 'Critique' }
export type Injury = {
  id: string; injuryType: string; location?: string; severity?: string; date?: NarrativeDate | null; healedDate?: NarrativeDate | null
  healerId?: string; healer?: string; consequences?: string; treatment?: string; permanentEffects?: string; validationStatus: string; comment?: string
}
export type Rescue = {
  id: string; direction: 'SAUVE_PAR' | 'A_SAUVE'; rescuedId: string; rescuedName: string; rescuerId: string; rescuerName: string
  otherId: string; otherName: string; date?: NarrativeDate | null; danger?: string; consequences?: string; validationStatus: string
  participants: { id: string; name: string }[]
}

export const TRAIT_CATEGORY_LABEL: Record<string, string> = {
  PERSONNALITE: 'Personnalité', QUALITE: 'Qualité', DEFAUT: 'Défaut', HABITUDE: 'Habitude', INTERET: 'Centre d’intérêt',
  PEUR: 'Peur', MOTIVATION: 'Motivation', OBJECTIF: 'Objectif', FAIBLESSE: 'Faiblesse psychologique',
}
export type DatedRow = { id: string; validationStatus?: string; [k: string]: unknown }
export type Biography = {
  id: string; displayName: string; asOf?: { year: number; ordinal: number } | null
  sectionOrder: { key: string; title: string }[]
  sections: Record<string, unknown>
}
