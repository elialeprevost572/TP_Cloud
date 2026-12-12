import { useEffect, useState } from 'react'
import { del, get, patch } from '../api'
import { createMomentName, invalidateMoments, useMoments, useYearMoments } from '../moments'

/**
 * Gestion des moments de l'année. Les noms sont communs ; l'ordre chronologique se règle année par année (↑ ↓) :
 * « Arrivée au camp » peut venir au début de 2006 et à la fin de 2007.
 */
/** `period` (facultatif) limite la liste aux années et aux moments d'un tome, d'une partie ou d'un chapitre. */
export default function MomentsEditor({ period = null, bookId = '', bookTitle = '' }: { period?: { from: number; to: number } | null; bookId?: string; bookTitle?: string }) {
  const names = useMoments(bookId || undefined)
  const [years, setYears] = useState<number[]>([])
  const [year, setYear] = useState('')
  const [reload, setReload] = useState(0)
  const allRows = useYearMoments(year, bookId || undefined, reload)
  const upper = period ? (period.to % 10000 === 0 ? period.to + 9999 : period.to) : null
  const inPeriod = (y: number, ordinal: number) => !period || (y * 10000 + ordinal >= period.from && y * 10000 + ordinal <= (upper as number))
  const rows = allRows.filter((r) => inPeriod(r.year, r.ordinal))
  const [name, setName] = useState('')
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    get<number[]>(`/api/characters/moments/years${bookId ? `?bookId=${bookId}` : ''}`).then((y) => { const shown = period ? y.filter((v) => v * 10000 + 9999 >= period.from && v * 10000 <= (upper as number)) : y; setYears(shown); setYear((cur) => (cur && shown.includes(Number(cur)) ? cur : shown.length ? String(shown[0]) : '')) }).catch(() => undefined)
  }, [reload, names, bookId, period?.from, period?.to])

  const run = async (f: () => Promise<unknown>) => {
    setError(null)
    try { await f(); invalidateMoments(); setReload((n) => n + 1) } catch (e) { setError((e as Error).message) }
  }
  // Les déplacements se calculent sur toute l'année, même quand seule une période est affichée
  /** Supprime un moment ; s'il est encore utilisé, le serveur dit par quoi et on propose de forcer (les dates de début/fin sont retirées, les faits situés à ce moment supprimés). */
  const remove = async (id: string, label: string) => {
    setError(null)
    try { await del(`/api/characters/moments/${id}`); invalidateMoments(); setReload((n) => n + 1) } catch (e) {
      const msg = (e as Error).message
      if ((e as { status?: number }).status === 409 && window.confirm(`${msg}\n\nForcer la suppression de « ${label} » ? Les éléments situés à ce moment seront supprimés, et les débuts ou fins de période concernés perdront cette date.`)) {
        await run(() => del(`/api/characters/moments/${id}?force=true`))
      } else setError(msg)
    }
  }
  const move = (id: string, dir: -1 | 1) => {
    const i = allRows.findIndex((r) => r.id === id)
    if (dir === -1) void run(() => patch(`/api/characters/moments/dates/${id}`, i - 2 >= 0 ? { afterId: allRows[i - 2].id } : { atStart: true }))
    else void run(() => patch(`/api/characters/moments/dates/${id}`, { afterId: allRows[i + 1].id }))
  }

  return (
    <div className="space-y-5">
      <div>
        <p className="mb-1 text-sm font-semibold">{bookId ? `Tome : ${bookTitle || 'choisi dans le filtre'}` : 'Sans tome (moments globaux antérieurs aux tomes)'}</p>
        <p className="text-sm text-stone-500">Les moments sont propres à chaque tome : « 2007 — Bataille de Manhattan » du tome 1 n’a rien à voir avec celle du tome 2. Un moment (« Arrivée au camp », « Après la bataille »…) peut servir dans plusieurs années du tome ; son ordre se règle <b>année par année</b> : choisissez une année pour la réorganiser. Un moment n’apparaît dans une année qu’une fois utilisé par un relevé, un rang, un événement ou un chapitre de cette année.</p>
      </div>

      <div className="space-y-2">
        <div className="flex flex-wrap items-end gap-3">
          <div><label className="label">Année</label>
            <select className="input w-32" value={year} onChange={(e) => setYear(e.target.value)}>
              {years.length === 0 && <option value="">—</option>}
              {years.map((y) => <option key={y} value={y}>{y}</option>)}
            </select></div>
        </div>
        <ol className="space-y-1 text-sm">
          {rows.map((r, i) => (
            <li key={r.id} className="flex items-center justify-between gap-2 rounded border border-stone-200 px-2 py-1 dark:border-stone-800">
              <span><span className="mr-2 text-xs text-stone-400">{i + 1}.</span><b>{r.label}</b></span>
              <span className="flex items-center gap-3 text-xs">
                <button className="text-stone-600 disabled:opacity-30" disabled={allRows[0]?.id === r.id} onClick={() => move(r.id, -1)} title="Plus tôt dans l’année">↑</button>
                <button className="text-stone-600 disabled:opacity-30" disabled={allRows[allRows.length - 1]?.id === r.id} onClick={() => move(r.id, 1)} title="Plus tard dans l’année">↓</button>
              </span>
            </li>
          ))}
          {rows.length === 0 && <li className="text-stone-500">{year ? `Aucun moment utilisé en ${year}${period ? ' pour cette période' : ''}.` : 'Aucun moment pour l’instant : créez-les ci-dessous ou depuis un formulaire de date.'}</li>}
        </ol>
      </div>

      <div className="space-y-2">
        <h3 className="font-semibold">Noms de moments</h3>
        <ul className="space-y-1 text-sm">
          {names.map((m) => (
            <li key={m.id} className="flex flex-wrap items-center justify-between gap-2 rounded border border-stone-200 px-2 py-1 dark:border-stone-800">
              <span><b>{m.label}</b> <span className="text-xs text-stone-500">· {m.usage ? `${m.usage} date(s) sur ${m.years} année(s)` : 'inutilisé'}</span></span>
              <span className="flex gap-3 text-xs">
                <button className="text-indigo-600 underline" onClick={() => { const v = window.prompt('Nouveau nom', m.label); if (v?.trim()) void run(() => patch(`/api/characters/moments/${m.id}`, { label: v })) }}>Renommer</button>
                <button className="text-red-600 underline" onClick={() => { if (window.confirm(`Supprimer le moment « ${m.label} » ?`)) void remove(m.id, m.label) }}>Supprimer</button>
              </span>
            </li>
          ))}
          {names.length === 0 && <li className="text-stone-500">Aucun moment.</li>}
        </ul>
        <form className="flex flex-wrap items-end gap-2" onSubmit={(e) => { e.preventDefault(); void run(async () => { await createMomentName(name.trim(), bookId || undefined); setName('') }) }}>
          <div className="min-w-48 flex-1"><label className="label">Nouveau nom de moment</label><input className="input" value={name} onChange={(e) => setName(e.target.value)} required placeholder="Pendant la guérilla" /></div>
          <button className="btn">Ajouter</button>
        </form>
      </div>
      {error && <p className="text-sm text-red-600">{error}</p>}
    </div>
  )
}
