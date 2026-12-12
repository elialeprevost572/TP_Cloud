import type { NarrativeDate } from './types'

export const INDICATORS = [
  ['att', 'ATT', 'Attachement'], ['con', 'CON', 'Confiance'], ['res', 'RES', 'Respect'], ['loy', 'LOY', 'Loyauté'],
  ['ten', 'TEN', 'Tension'], ['amo', 'AMO', 'Amour romantique'], ['dep', 'DEP', 'Dépendance'], ['com', 'COM', 'Complémentarité'],
] as const
export type IndicatorKey = (typeof INDICATORS)[number][0]

export type RelSnapshot = {
  id: string; sourceId: string; targetId: string; date?: NarrativeDate | null; eventId?: string; eventName?: string
  description?: string; validationStatus: string
} & Partial<Record<IndicatorKey, number | null>>

export type Relation = {
  id: string; characterAId: string; characterBId: string; characterAName: string; characterBName: string
  kind: string; visibility: 'PUBLIQUE' | 'SECRETE'; state: string; reciprocal: boolean; description?: string; validationStatus: string
  from?: NarrativeDate | null; to?: NarrativeDate | null
  snapshots: RelSnapshot[]; latest: { aToB: RelSnapshot | null; bToA: RelSnapshot | null }
}
export type RelationEvent = {
  id: string; kind: string; date?: NarrativeDate | null; description?: string; validationStatus: string
  characters: { id: string; name: string }[]; relationshipIds: string[]
}
export type RelationKinds = { relationKinds: string[]; eventKinds: string[]; indicators: string[] }
export type Graph = { nodes: { id: string; name: string }[]; edges: Relation[] }

export const STATE_LABEL: Record<string, string> = { ACTIVE: 'Active', ROMPUE: 'Rompue', CONFLICTUELLE: 'Conflictuelle', TERMINEE: 'Terminée' }

/** « MEILLEUR_AMI » → « Meilleur ami » */
export const kindLabel = (k: string) => { const s = k.toLowerCase().replace(/_/g, ' '); return s.charAt(0).toUpperCase() + s.slice(1) }

/** Couleur d'un type de relation : stable, déduite du nom. */
export function kindColor(k: string): string {
  const warm = ['RIVALITE', 'HOSTILITE', 'HAINE', 'TRAHISON']
  const love = ['AMOUR', 'ATTIRANCE', 'RELATION_AMOUREUSE', 'AME_SOEUR']
  if (warm.includes(k)) return '#dc2626'
  if (love.includes(k)) return '#db2777'
  let h = 0
  for (const c of k) h = (h * 31 + c.charCodeAt(0)) % 360
  return `hsl(${h} 55% 45%)`
}

/** Texte lisible d'un relevé : chaque acronyme est suivi de sa signification (« ATT (Attachement) 90 »). */
export const indicatorText = (s?: RelSnapshot | null) =>
  s ? INDICATORS.filter(([k]) => s[k] != null).map(([k, c, n]) => `${c} (${n}) ${s[k]}`).join(' · ') || 'aucun indicateur renseigné' : 'non renseigné'
