import { useState } from 'react'
import { useApi } from './hooks'
import type { Book, ChapterSummary, Organization, Part, Series, Universe } from './types'

/** Périmètre de consultation : tous les filtres sont facultatifs et se cumulent (série → tome → partie → chapitre, organisation, date). */
export type Scope = { universeId: string; seriesId: string; bookId: string; partId: string; chapterId: string; organizationId: string; year: string; moment: string; reader: boolean; minImportance: string; maxImportance: string }
export const emptyScope: Scope = { universeId: '', seriesId: '', bookId: '', partId: '', chapterId: '', organizationId: '', year: '', moment: '9999', reader: false, minImportance: '', maxImportance: '' }

/** Charge les listes nécessaires aux filtres et construit les paramètres d'URL des API. */
export function useScope(initial: Partial<Scope> = {}) {
  const [scope, setScope] = useState<Scope>({ ...emptyScope, ...initial })
  const universes = useApi<Universe[]>('/api/catalog/universes')
  const series = useApi<Series[]>('/api/catalog/series')
  const books = useApi<Book[]>('/api/catalog/books')
  const parts = useApi<Part[]>(scope.bookId ? `/api/catalog/books/${scope.bookId}/parts` : null, [scope.bookId])
  const chapters = useApi<ChapterSummary[]>(scope.bookId ? `/api/catalog/books/${scope.bookId}/chapters` : null, [scope.bookId])
  const organizations = useApi<Organization[]>('/api/characters/organizations')

  const change = (patch: Partial<Scope>) => setScope((s) => {
    const n = { ...s, ...patch }
    // Cascade : changer un niveau réinitialise les niveaux inférieurs devenus incohérents
    if ('universeId' in patch && n.universeId) {
      const sOk = !n.seriesId || (series.data ?? []).find((x) => x.id === n.seriesId)?.effectiveUniverseIds.includes(n.universeId)
      const bOk = !n.bookId || (books.data ?? []).find((x) => x.id === n.bookId)?.effectiveUniverseIds.includes(n.universeId)
      if (!sOk) { n.seriesId = ''; n.bookId = ''; n.partId = ''; n.chapterId = '' } else if (!bOk) { n.bookId = ''; n.partId = ''; n.chapterId = '' }
    }
    if ('seriesId' in patch && n.bookId && (books.data ?? []).find((b) => b.id === n.bookId)?.seriesId !== n.seriesId && n.seriesId) { n.bookId = ''; n.partId = ''; n.chapterId = '' }
    if ('bookId' in patch) {
      n.partId = ''; n.chapterId = ''
      // Remonter la hiérarchie : choisir un tome renseigne sa série
      const b = (books.data ?? []).find((x) => x.id === n.bookId)
      if (b?.seriesId) n.seriesId = b.seriesId
    }
    if ('partId' in patch) n.chapterId = ''
    return n
  })

  const seriesList = (series.data ?? []).filter((x) => !scope.universeId || x.effectiveUniverseIds.includes(scope.universeId))
  const bookList = (books.data ?? []).filter((b) => (!scope.seriesId || b.seriesId === scope.seriesId) && (!scope.universeId || b.effectiveUniverseIds.includes(scope.universeId)))
  const chapterList = (chapters.data ?? []).filter((c) => !scope.partId || descendants(parts.data ?? [], scope.partId).has(c.partId ?? ''))

  /** Paramètres d'API : une partie ou un chapitre deviennent une liste de chapitres. */
  const params = (): URLSearchParams => {
    const p = new URLSearchParams()
    if (scope.universeId) p.set('universeId', scope.universeId)
    if (scope.seriesId) p.set('seriesId', scope.seriesId)
    if (scope.bookId) p.set('bookId', scope.bookId)
    const ids = scope.chapterId ? [scope.chapterId] : scope.partId ? chapterList.map((c) => c.id) : []
    if (scope.partId && !scope.chapterId && ids.length === 0) ids.push('00000000-0000-0000-0000-000000000000')   // partie vide : aucun résultat
    if (ids.length) p.set('chapterIds', ids.join(','))
    if (scope.organizationId) p.set('organizationId', scope.organizationId)
    if (scope.minImportance) p.set('minImportance', scope.minImportance)
    if (scope.maxImportance) p.set('maxImportance', scope.maxImportance)
    if (scope.year) {
      p.set('view_mode', scope.reader ? 'reader' : 'chronological')
      p.set('as_of', scope.year)
      p.set('as_of_ordinal', scope.moment)
    }
    return p
  }
  // Période étudiée : du premier au dernier jour narratif des chapitres du tome, de la partie ou du chapitre choisis
  const studied = scope.chapterId ? chapterList.filter((c) => c.id === scope.chapterId) : scope.bookId ? chapterList : []
  const keys = studied.map((c) => c.narrativeSortKey).filter((k): k is number => !!k)
  const period = keys.length ? { from: Math.min(...keys), to: Math.max(...keys) } : null
  const noDates = !!scope.bookId && chapters.data != null && keys.length === 0
  /** Paramètres de période (« &key_from=…&key_to=… »), vides sans période. */
  const periodQuery = period ? `&key_from=${period.from}&key_to=${period.to}` : ''
  return { scope, change, period, noDates, periodQuery, reset: () => setScope(emptyScope), universes: universes.data ?? [], series: seriesList, books: bookList, parts: parts.data ?? [], chapters: chapterList, organizations: organizations.data ?? [], params }
}

/** Une partie et toutes ses sous-parties. */
function descendants(parts: Part[], root: string): Set<string> {
  const out = new Set([root])
  let grew = true
  while (grew) {
    grew = false
    for (const p of parts) if (p.parentPartId && out.has(p.parentPartId) && !out.has(p.id)) { out.add(p.id); grew = true }
  }
  return out
}
