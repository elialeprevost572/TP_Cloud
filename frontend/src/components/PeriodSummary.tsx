import { useState } from 'react'
import { Link } from 'react-router-dom'
import { useApi } from '../hooks'
import type { useScope } from '../scope'
import { IMPORTANCE_LABELS } from '../types'

type Row = {
  id: string; displayName: string; importance: number; rankStart?: string | null; rankEnd?: string | null; rankChanges: number; snapshotCount: number; eventCount: number
  last?: { date?: { year: number; label?: string | null }; values: Record<string, number | null>; average?: number | null } | null
}
type Summary = { indicators: string[]; characters: Row[] }

type EventRow = { id: string; name: string; year?: number | null; dateLabel?: string | null; sortKey?: number | null }
const yearOf = (key: number) => Math.floor(key / 10000)

/** Bilan par tome, partie ou chapitre : rang au début et à la fin, relevés, derniers chiffres et événements de chaque personnage du périmètre. */
export default function PeriodSummary({ sc }: { sc: ReturnType<typeof useScope> }) {
  const p = sc.params()
  for (const k of ['view_mode', 'as_of', 'as_of_ordinal']) p.delete(k)
  const [year, setYear] = useState('')
  const [eventId, setEventId] = useState('')
  const events = useApi<EventRow[]>('/api/characters/period-summary/events')
  const event = (events.data ?? []).find((e) => e.id === eventId)
  // Période : celle du tome, restreinte à l'année choisie ; un événement choisi la ramène à sa date
  let from = sc.period?.from ?? null
  let to = sc.period?.to ?? null
  const y = Number(year)
  if (year && Number.isFinite(y)) {
    from = Math.max(from ?? -Infinity, y * 10000)
    to = Math.min(to ?? Infinity, y * 10000 + 9999)
  }
  if (event?.sortKey != null) { from = event.sortKey; to = event.sortKey }
  const empty = from != null && to != null && from > to
  if (eventId) p.set('eventId', eventId)
  const query = `${p}${from != null && to != null && !empty ? `&key_from=${from}&key_to=${to}` : ''}`
  const data = useApi<Summary>(empty ? null : `/api/characters/period-summary?${query}`, [query])
  const rows = data.data?.characters ?? []
  const codes = data.data?.indicators ?? []
  const label = from != null && to != null && !empty
    ? `${yearOf(from)}${yearOf(to) !== yearOf(from) ? ` à ${yearOf(to)}` : ''}`
    : null

  return (
    <div className="space-y-3">
      <div>
        <p className="text-sm text-stone-500">Choisissez une série, un tome ou une partie dans les filtres : le tableau montre, pour chaque personnage concerné, ses rangs, ses relevés et ses événements sur cette période seulement. On peut aussi remonter : choisir un tome renseigne sa série.</p>
      </div>
      <div className="flex flex-wrap items-end gap-3">
        <div><label className="label">Année</label><input className="input w-28" type="number" placeholder="toutes" value={year} onChange={(e) => setYear(e.target.value)} /></div>
        <div className="min-w-56"><label className="label">Événement</label>
          <select className="input" value={eventId} onChange={(e) => setEventId(e.target.value)}>
            <option value="">Tous</option>
            {(events.data ?? []).map((e) => <option key={e.id} value={e.id}>{e.name}{e.year != null ? ` (${e.year}${e.dateLabel ? ` · ${e.dateLabel}` : ''})` : ''}</option>)}</select></div>
        {(year || eventId) && <button type="button" className="text-xs text-stone-500 underline" onClick={() => { setYear(''); setEventId('') }}>Retirer année et événement</button>}
      </div>
      {empty && <p className="rounded bg-amber-50 p-2 text-sm text-amber-800 dark:bg-amber-950 dark:text-amber-200">Cette année ne recoupe pas la période du tome choisi : rien à afficher.</p>}
      {sc.noDates && <p className="rounded bg-amber-50 p-2 text-sm text-amber-800 dark:bg-amber-950 dark:text-amber-200">Aucun chapitre de cette sélection n’a de date narrative : renseignez-la dans « Informations » du chapitre pour limiter l’étude à cette période. En attendant, le bilan porte sur toute la chronologie des personnages du tome.</p>}
      {label && <p className="text-sm text-stone-600 dark:text-stone-300">Période étudiée : <b>{label}</b>{event ? ` (événement « ${event.name} »)` : ''}. Le rang atteint avant la période sert de rang de départ ; à défaut, le premier rang obtenu dans la période.</p>}
      {data.error && <p className="text-sm text-red-600">{data.error}</p>}
      <table className="w-full text-sm">
        <thead className="text-left text-stone-500">
          <tr><th className="py-1 pr-3">Personnage</th><th className="pr-3">Rang au début</th><th className="pr-3">Rang à la fin</th><th className="pr-3">Changements</th><th className="pr-3">Relevés</th>
            {codes.map((c) => <th key={c} className="pr-3" title="Dernier relevé de la période">{c}</th>)}<th className="pr-3">Moy.</th><th>Événements</th></tr>
        </thead>
        <tbody>
          {rows.map((r) => (
            <tr key={r.id} className="border-t border-stone-200 dark:border-stone-800">
              <td className="py-1 pr-3"><Link className="text-indigo-600 underline" to={`/characters/${r.id}?tab=stats`}>{r.displayName}</Link>
                <div className="text-xs text-stone-400">{IMPORTANCE_LABELS[r.importance] ?? ''}</div></td>
              <td className="pr-3">{r.rankStart ?? '—'}</td><td className="pr-3 font-semibold">{r.rankEnd ?? '—'}</td>
              <td className="pr-3">{r.rankChanges}</td><td className="pr-3">{r.snapshotCount}</td>
              {codes.map((c) => <td key={c} className="pr-3">{r.last?.values?.[c] ?? '—'}</td>)}
              <td className="pr-3">{r.last?.average ?? '—'}</td><td>{r.eventCount}</td>
            </tr>
          ))}
          {data.data && rows.length === 0 && <tr><td colSpan={codes.length + 7} className="py-3 text-stone-500">Aucun personnage n’a de donnée sur cette période.</td></tr>}
        </tbody>
      </table>
      {!sc.scope.bookId && <p className="text-xs text-stone-400">Sans tome choisi, le bilan couvre toute la chronologie.</p>}
    </div>
  )
}
