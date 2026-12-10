export type Workspace = { id: string; name: string; role: 'OWNER' | 'AUTHOR' | 'READER'; demo: boolean }
export type Me = { id: string; email: string; displayName: string; workspaces: Workspace[] }
export type Universe = { id: string; name: string; description?: string; genre?: string }
export type Series = { id: string; universeId?: string; title: string; description?: string; synopsis?: string }
export type Book = {
  id: string; seriesId?: string; universeId?: string; title: string; subtitle?: string; volumeNumber?: number
  synopsis?: string; chapterCount: number; partCount: number; wordCount: number
}
export type Part = { id: string; bookId: string; title: string; number?: number; position: number }
export type ChapterSummary = {
  id: string; bookId: string; partId?: string; displayNumber?: string; title: string; position: number
  narrativeLabel?: string; narrativeSortKey?: number; analysisStatus: string; candidatesCount: number
  ambiguousCount: number; wordCount: number; versionNumber: number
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
    injuries: { date: NarrativeDate; state: string }[]
    events: { name: string; category: string; role?: string; date?: NarrativeDate }[]
    rescues: { direction: string; otherId: string; otherName: string; danger?: string; date?: NarrativeDate; validationStatus: string }[]
    departure: { category: string; name: string; description?: string; date?: NarrativeDate; validationStatus: string }[]
  }
}
export type Rank = { id: string; code: string; position: number; description?: string }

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
