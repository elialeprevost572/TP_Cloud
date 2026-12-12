import { useMemo, useState } from 'react'
import { Link } from 'react-router-dom'
import { useApi } from '../hooks'
import { api } from '../api'
import { IMPORTANCE_LABELS, type CharacterSummary } from '../types'
import ScopeFilter from '../components/ScopeFilter'
import { useScope } from '../scope'

const LETTERS = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ'.split('')
const strip = (s: string) => s.normalize('NFD').replace(/\p{M}/gu, '').toUpperCase()

export default function Characters() {
  const [q, setQ] = useState('')
  const sc = useScope()
  const [sort, setSort] = useState<'first' | 'last' | 'importance'>('first')
  const [view, setView] = useState<'list' | 'table' | 'cards'>('list')
  const params = sc.params()
  if (q) params.set('q', q)
  // Les personnages de la liste dépendent de la date seulement pour l'appartenance à l'organisation : on ne passe pas view_mode ici
  params.delete('view_mode')
  const exportMd = async (kind: 'bingo-book' | 'biography', file: string) => {
    const md = await api<string>(`/api/characters/${kind}/export?${sc.params()}`)
    const a = document.createElement('a')
    a.href = URL.createObjectURL(new Blob([md], { type: 'text/markdown' }))
    a.download = file
    a.click()
  }
  const list = useApi<CharacterSummary[]>(`/api/characters?${params}`)

  const sorted = useMemo(() => {
    const key = (c: CharacterSummary) => strip(sort === 'last' ? (c.displayName.split(' ').slice(1).join(' ') || c.displayName) : c.displayName)
    // Par importance : les rôles les plus importants d'abord, puis l'ordre alphabétique
    return [...(list.data ?? [])].sort((a, b) => (sort === 'importance' ? b.importance - a.importance : 0) || key(a).localeCompare(key(b)))
  }, [list.data, sort])
  const byLetter = useMemo(() => {
    const m = new Map<string, CharacterSummary[]>()
    for (const c of sorted) {
      const l = sort === 'importance' ? (IMPORTANCE_LABELS[c.importance] ?? String(c.importance)) : strip(sort === 'first' ? c.displayName : (c.displayName.split(' ').slice(1).join(' ') || c.displayName))[0] ?? '#'
      if (!m.has(l)) m.set(l, [])
      m.get(l)!.push(c)
    }
    return m
  }, [sorted, sort])

  return (
    <div className="space-y-4">
      <header className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-2xl font-bold">Abécédaire des personnages</h1>
        <div className="flex flex-wrap gap-2">
          <button className="btn-ghost" title="Selon les filtres ci-dessous" onClick={() => void exportMd('bingo-book', 'bingo-book.md')}>Exporter le Bingo Book</button>
          <button className="btn-ghost" title="Selon les filtres ci-dessous" onClick={() => void exportMd('biography', 'abecedaire-biographique.md')}>Exporter l’abécédaire biographique</button>
          <Link className="btn" to="/characters/new">Nouveau personnage</Link>
        </div>
      </header>
      <ScopeFilter s={sc} show={{ reader: true }} />
      <div className="flex flex-wrap items-end gap-3">
        <div className="min-w-[min(15rem,100%)] flex-1"><label className="label">Recherche (nom, prénom, alias, sans accents)</label><input className="input" value={q} onChange={(e) => setQ(e.target.value)} placeholder="amelie, alatir, will…" /></div>
        <div><label className="label">Tri</label><select className="input" value={sort} onChange={(e) => setSort(e.target.value as 'first' | 'last' | 'importance')}><option value="first">Par prénom</option><option value="last">Par nom</option><option value="importance">Par importance</option></select></div>
        <div><label className="label">Affichage</label><select className="input" value={view} onChange={(e) => setView(e.target.value as typeof view)}><option value="list">Liste</option><option value="table">Tableau</option><option value="cards">Fiches</option></select></div>
      </div>
      <nav className={`flex flex-wrap gap-1 ${sort === 'importance' ? 'hidden' : ''}`}>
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
            <h2 className="mb-2 border-b border-stone-200 text-lg font-semibold dark:border-stone-800">{sort === 'importance' ? `${l} (${items.length})` : `${l} — Personnages`}</h2>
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
