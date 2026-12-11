import { useEffect, useState } from 'react'
import { del, get, patch } from '../api'
import { createMomentName, invalidateMoments, useMoments, useYearMoments } from '../moments'

/**
 * Gestion des moments de l'année. Les noms sont communs ; l'ordre chronologique se règle année par année (↑ ↓) :
 * « Arrivée au camp » peut venir au début de 2006 et à la fin de 2007.
 */
export default function MomentsEditor() {
  const names = useMoments()
  const [years, setYears] = useState<number[]>([])
  const [year, setYear] = useState('')
  const [reload, setReload] = useState(0)
  const rows = useYearMoments(year, reload)
  const [name, setName] = useState('')
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    get<number[]>('/api/characters/moments/years').then((y) => { setYears(y); setYear((cur) => cur || (y.length ? String(y[0]) : '')) }).catch(() => undefined)
  }, [reload, names])

  const run = async (f: () => Promise<unknown>) => {
    setError(null)
    try { await f(); invalidateMoments(); setReload((n) => n + 1) } catch (e) { setError((e as Error).message) }
  }
  const move = (i: number, dir: -1 | 1) => {
    const r = rows[i]
    // Monter : juste après le moment situé deux rangs plus haut (ou au début) ; descendre : juste après le suivant
    if (dir === -1) void run(() => patch(`/api/characters/moments/dates/${r.id}`, i - 2 >= 0 ? { afterId: rows[i - 2].id } : { atStart: true }))
    else void run(() => patch(`/api/characters/moments/dates/${r.id}`, { afterId: rows[i + 1].id }))
  }

  return (
    <section className="card space-y-5">
      <div>
        <h2 className="text-lg font-bold">Moments de l’année</h2>
        <p className="text-sm text-stone-500">Un moment (« Arrivée au camp », « Après la bataille »…) peut servir dans plusieurs années. Son ordre se règle <b>année par année</b> : choisissez une année pour la réorganiser. Un moment n’apparaît dans une année qu’une fois utilisé par un relevé, un rang, un événement ou un chapitre de cette année.</p>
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
                <button className="text-stone-600 disabled:opacity-30" disabled={i === 0} onClick={() => move(i, -1)} title="Plus tôt dans l’année">↑</button>
                <button className="text-stone-600 disabled:opacity-30" disabled={i === rows.length - 1} onClick={() => move(i, 1)} title="Plus tard dans l’année">↓</button>
              </span>
            </li>
          ))}
          {rows.length === 0 && <li className="text-stone-500">{year ? `Aucun moment utilisé en ${year}.` : 'Aucun moment utilisé pour l’instant.'}</li>}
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
                <button className="text-red-600 underline" onClick={() => { if (window.confirm(`Supprimer le moment « ${m.label} » ?`)) void run(() => del(`/api/characters/moments/${m.id}`)) }}>Supprimer</button>
              </span>
            </li>
          ))}
          {names.length === 0 && <li className="text-stone-500">Aucun moment.</li>}
        </ul>
        <form className="flex flex-wrap items-end gap-2" onSubmit={(e) => { e.preventDefault(); void run(async () => { await createMomentName(name.trim()); setName('') }) }}>
          <div className="min-w-48 flex-1"><label className="label">Nouveau nom de moment</label><input className="input" value={name} onChange={(e) => setName(e.target.value)} required placeholder="Pendant la guérilla" /></div>
          <button className="btn">Ajouter</button>
        </form>
      </div>
      {error && <p className="text-sm text-red-600">{error}</p>}
    </section>
  )
}
