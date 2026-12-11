import { useEffect, useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { get } from '../api'
import ScopeFilter from '../components/ScopeFilter'
import { useScope } from '../scope'

type Hit = { type: string; id: string; label: string; detail?: string }
type Excerpt = { chapterId: string; bookId: string; chapterTitle: string; blockPosition: number; excerpt: string }

const LABEL: Record<string, string> = { CHARACTER: 'Personnages', ORGANIZATION: 'Organisations', PLACE: 'Lieux', PLOTLINE: 'Intrigues', WEAPON: 'Armes et objets', POWER: 'Pouvoirs', TECHNIQUE: 'Techniques' }
const LINK = (h: Hit) => ({
  CHARACTER: `/characters/${h.id}`, ORGANIZATION: `/organizations/${h.id}`, PLACE: '/world', PLOTLINE: '/world', WEAPON: '/registry', POWER: '/registry', TECHNIQUE: '/registry',
}[h.type] ?? '/')

/** Met en gras les passages marqués <b>…</b> par la recherche, sans jamais interpréter le texte comme du HTML. */
function Highlight({ text }: { text: string }) {
  return <>{text.split(/(<b>.*?<\/b>)/gs).map((p, i) => p.startsWith('<b>') ? <mark key={i}>{p.slice(3, -4)}</mark> : <span key={i}>{p}</span>)}</>
}

/** Recherche globale : fiches, registres et texte des manuscrits. */
export default function Search() {
  const [params, setParams] = useSearchParams()
  const q = params.get('q') ?? ''
  const sc = useScope()
  const { seriesId, bookId, partId, chapterId } = sc.scope
  const [input, setInput] = useState(q)
  const [hits, setHits] = useState<Hit[]>([])
  const [texts, setTexts] = useState<Excerpt[]>([])
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    setInput(q)
    if (q.trim().length < 2) { setHits([]); setTexts([]); return }
    let current = true
    setError(null)
    const enc = encodeURIComponent(q)
    Promise.all([get<Hit[]>(`/api/characters/search?q=${enc}`), get<Excerpt[]>(`/api/catalog/search/manuscripts?q=${enc}${seriesId ? `&seriesId=${seriesId}` : ''}${bookId ? `&bookId=${bookId}` : ''}${partId ? `&partId=${partId}` : ''}${chapterId ? `&chapterId=${chapterId}` : ''}`)])
      .then(([h, t]) => { if (current) { setHits(h); setTexts(t) } })
      .catch((e: Error) => { if (current) setError(e.message) })
    return () => { current = false }
  }, [q, seriesId, bookId, partId, chapterId])

  const groups = Object.keys(LABEL).map((t) => [t, hits.filter((h) => h.type === t)] as const).filter(([, l]) => l.length > 0)
  return (
    <div className="space-y-6">
      <h1 className="text-2xl font-bold">Recherche</h1>
      <form className="flex gap-2" onSubmit={(e) => { e.preventDefault(); setParams({ q: input }) }}>
        <input className="input" autoFocus value={input} onChange={(e) => setInput(e.target.value)} placeholder="Un nom, un lieu, une phrase du manuscrit…" />
        <button className="btn">Chercher</button>
      </form>
      <ScopeFilter s={sc} show={{ organization: false, date: false }} />
      <p className="text-xs text-stone-500">Les filtres s’appliquent aux passages de manuscrit ; les fiches et registres sont toujours cherchés en entier.</p>
      {error && <p className="text-red-600">{error}</p>}
      {q && groups.length === 0 && texts.length === 0 && !error && <p className="text-stone-500">Aucun résultat.</p>}
      {groups.map(([type, list]) => (
        <section key={type} className="card">
          <h2 className="mb-2 font-semibold">{LABEL[type]}</h2>
          <ul className="space-y-1 text-sm">{list.map((h) => (
            <li key={h.id}><Link className="text-indigo-600 underline" to={LINK(h)}>{h.label}</Link>{h.detail && <span className="text-stone-500"> · {h.detail}</span>}</li>))}</ul>
        </section>
      ))}
      {texts.length > 0 && (
        <section className="card">
          <h2 className="mb-2 font-semibold">Dans les manuscrits ({texts.length})</h2>
          <ul className="space-y-2 text-sm">{texts.map((t, i) => (
            <li key={i}><Link className="text-indigo-600 underline" to={`/chapters/${t.chapterId}`}>{t.chapterTitle}</Link>
              <span className="block text-stone-600 dark:text-stone-400">… <Highlight text={t.excerpt} /> …</span></li>))}</ul>
        </section>
      )}
    </div>
  )
}
