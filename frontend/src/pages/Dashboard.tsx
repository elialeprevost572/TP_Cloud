import { Link } from 'react-router-dom'
import { useApi } from '../hooks'
import type { CharacterSummary } from '../types'

type Dash = {
  totals: { universes: number; series: number; books: number; independentBooks: number; chapters: number; words: number }
  pendingAnalysis: number; ambiguousMentions: number
  recentChapters: { id: string; title: string; displayNumber?: string; bookTitle: string; updatedAt: string }[]
  continueReading: { bookId: string; bookTitle: string; chapterId: string; chapterTitle: string; displayNumber?: string }[]
}

const fmt = (n: number) => n.toLocaleString('fr-FR')

/** Page d'accueil : volumes, lectures en cours, derniers chapitres modifiés, travail en attente. */
export default function Dashboard() {
  const d = useApi<Dash>('/api/catalog/dashboard')
  const people = useApi<CharacterSummary[]>('/api/characters')
  const relations = useApi<unknown[]>('/api/characters/relationships')
  if (d.error) return <p className="text-red-600">{d.error}</p>
  if (!d.data) return <p>Chargement…</p>
  const { totals: t } = d.data
  const stats: [string, number][] = [
    ['Univers', t.universes], ['Séries', t.series], ['Livres', t.books], ['Livres indépendants', t.independentBooks], ['Chapitres', t.chapters], ['Mots', t.words],
    ['Personnages', people.data?.length ?? 0], ['Relations', relations.data?.length ?? 0],
  ]
  return (
    <div className="space-y-6">
      <div className="flex items-center justify-between">
        <h1 className="text-2xl font-bold">Tableau de bord</h1>
        <Link to="/" className="btn">Créer un projet (bibliothèque)</Link>
      </div>
      <div className="grid grid-cols-2 gap-3 md:grid-cols-4">
        {stats.map(([l, n]) => <div key={l} className="card"><div className="text-2xl font-bold">{fmt(n)}</div><div className="text-xs text-stone-500">{l}</div></div>)}
      </div>
      {(d.data.pendingAnalysis > 0 || d.data.ambiguousMentions > 0) && (
        <div className="card space-y-1 text-sm">
          <h2 className="font-semibold">À traiter</h2>
          {d.data.pendingAnalysis > 0 && <p>{d.data.pendingAnalysis} chapitre(s) en attente d’analyse.</p>}
          {d.data.ambiguousMentions > 0 && <p className="text-orange-700">{d.data.ambiguousMentions} mention(s) ambiguë(s) ou à revoir dans les chapitres.</p>}
        </div>
      )}
      <div className="grid gap-4 md:grid-cols-2">
        <section className="card">
          <h2 className="mb-2 font-semibold">Reprendre la lecture</h2>
          <ul className="space-y-1 text-sm">
            {d.data.continueReading.map((r) => <li key={r.bookId}><Link className="text-indigo-600 underline" to={`/chapters/${r.chapterId}`}>{r.bookTitle} — {r.displayNumber ? `${r.displayNumber}. ` : ''}{r.chapterTitle}</Link></li>)}
            {d.data.continueReading.length === 0 && <li className="text-stone-500">Aucune lecture en cours.</li>}
          </ul>
        </section>
        <section className="card">
          <h2 className="mb-2 font-semibold">Chapitres récemment modifiés</h2>
          <ul className="space-y-1 text-sm">
            {d.data.recentChapters.map((c) => <li key={c.id}><Link className="text-indigo-600 underline" to={`/chapters/${c.id}`}>{c.bookTitle} — {c.displayNumber ? `${c.displayNumber}. ` : ''}{c.title}</Link>
              <span className="text-stone-500"> · {new Date(c.updatedAt).toLocaleDateString('fr-FR')}</span></li>)}
            {d.data.recentChapters.length === 0 && <li className="text-stone-500">Aucun chapitre.</li>}
          </ul>
        </section>
      </div>
    </div>
  )
}
