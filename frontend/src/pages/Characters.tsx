import { useMemo, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { post } from '../api'
import { useApi } from '../hooks'
import type { CharacterSummary, Series } from '../types'

const LETTERS = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ'.split('')
const strip = (s: string) => s.normalize('NFD').replace(/\p{M}/gu, '').toUpperCase()

export default function Characters() {
  const nav = useNavigate()
  const [q, setQ] = useState('')
  const [seriesId, setSeriesId] = useState('')
  const [sort, setSort] = useState<'first' | 'last'>('first')
  const [view, setView] = useState<'list' | 'table' | 'cards'>('list')
  const series = useApi<Series[]>('/api/catalog/series')
  const params = new URLSearchParams()
  if (q) params.set('q', q)
  if (seriesId) params.set('seriesId', seriesId)
  const list = useApi<CharacterSummary[]>(`/api/characters?${params}`)

  const sorted = useMemo(() => {
    const key = (c: CharacterSummary) => strip(sort === 'first' ? c.displayName : (c.displayName.split(' ').slice(1).join(' ') || c.displayName))
    return [...(list.data ?? [])].sort((a, b) => key(a).localeCompare(key(b)))
  }, [list.data, sort])
  const byLetter = useMemo(() => {
    const m = new Map<string, CharacterSummary[]>()
    for (const c of sorted) {
      const l = strip(sort === 'first' ? c.displayName : (c.displayName.split(' ').slice(1).join(' ') || c.displayName))[0] ?? '#'
      if (!m.has(l)) m.set(l, [])
      m.get(l)!.push(c)
    }
    return m
  }, [sorted, sort])

  const create = async () => {
    const name = window.prompt('Nom complet du personnage (prénoms puis nom)')
    if (!name) return
    const c = await post<{ id: string }>('/api/characters', { displayName: name })
    nav(`/characters/${c.id}`)
  }

  return (
    <div className="space-y-4">
      <header className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-2xl font-bold">Abécédaire des personnages</h1>
        <button className="btn" onClick={create}>Nouveau personnage</button>
      </header>
      <div className="flex flex-wrap items-end gap-3">
        <div className="min-w-60 flex-1"><label className="label">Recherche (nom, prénom, alias, sans accents)</label><input className="input" value={q} onChange={(e) => setQ(e.target.value)} placeholder="amelie, alatir, will…" /></div>
        <div><label className="label">Série</label><select className="input" value={seriesId} onChange={(e) => setSeriesId(e.target.value)}><option value="">Toutes</option>{(series.data ?? []).map((s) => <option key={s.id} value={s.id}>{s.title}</option>)}</select></div>
        <div><label className="label">Tri</label><select className="input" value={sort} onChange={(e) => setSort(e.target.value as 'first' | 'last')}><option value="first">Par prénom</option><option value="last">Par nom</option></select></div>
        <div><label className="label">Affichage</label><select className="input" value={view} onChange={(e) => setView(e.target.value as typeof view)}><option value="list">Liste</option><option value="table">Tableau</option><option value="cards">Fiches</option></select></div>
      </div>
      <nav className="flex flex-wrap gap-1">
        {LETTERS.map((l) => (
          <a key={l} href={`#lettre-${l}`} className={`w-7 rounded py-1 text-center text-sm ${byLetter.has(l) ? 'bg-indigo-50 font-semibold text-indigo-700 dark:bg-indigo-950 dark:text-indigo-300' : 'text-stone-300 dark:text-stone-700'}`}>{l}</a>
        ))}
      </nav>
      {list.error && <p className="text-red-600">{list.error}</p>}

      {view === 'table' ? (
        <table className="w-full text-sm">
          <thead className="text-left text-stone-500"><tr><th className="py-2">Nom</th><th>Importance</th><th>Description</th></tr></thead>
          <tbody>{sorted.map((c) => (
            <tr key={c.id} className="border-t border-stone-200 dark:border-stone-800">
              <td className="py-2"><Link className="text-indigo-600 underline" to={`/characters/${c.id}`}>{c.displayName}</Link></td>
              <td>{c.importance}</td><td className="max-w-md truncate text-stone-500">{c.description}</td>
            </tr>))}</tbody>
        </table>
      ) : (
        [...byLetter.entries()].map(([l, items]) => (
          <section key={l} id={`lettre-${l}`}>
            <h2 className="mb-2 border-b border-stone-200 text-lg font-semibold dark:border-stone-800">{l} — Personnages</h2>
            {view === 'list' ? (
              <ul className="columns-2 md:columns-3">{items.map((c) => <li key={c.id}><Link className="text-indigo-700 underline dark:text-indigo-300" to={`/characters/${c.id}`}>{c.displayName}</Link></li>)}</ul>
            ) : (
              <div className="grid grid-cols-1 gap-3 md:grid-cols-3">{items.map((c) => (
                <Link key={c.id} to={`/characters/${c.id}`} className="card block hover:shadow">
                  <div className="font-semibold">{c.displayName}</div>
                  <p className="mt-1 line-clamp-3 text-xs text-stone-500">{c.description ?? '—'}</p>
                </Link>))}</div>
            )}
          </section>
        ))
      )}
    </div>
  )
}
