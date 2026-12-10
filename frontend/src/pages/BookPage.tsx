import { useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { post } from '../api'
import { useApi } from '../hooks'
import { MOMENTS, type Book, type ChapterSummary, type CharacterSummary, type Part } from '../types'
import AnalysisBadge from '../components/AnalysisBadge'

export default function BookPage() {
  const { bookId } = useParams()
  const book = useApi<Book>(`/api/catalog/books/${bookId}`)
  const parts = useApi<Part[]>(`/api/catalog/books/${bookId}/parts`)
  const chapters = useApi<ChapterSummary[]>(`/api/catalog/books/${bookId}/chapters`)
  const characters = useApi<CharacterSummary[]>(`/api/characters?bookId=${bookId}`)
  const [tab, setTab] = useState<'chapters' | 'characters' | 'import'>('chapters')
  const reload = () => { void book.reload(); void parts.reload(); void chapters.reload() }

  if (book.error) return <p className="text-red-600">{book.error}</p>
  if (!book.data) return <p>Chargement…</p>
  const b = book.data
  const byPart = (pid?: string | null) => (chapters.data ?? []).filter((c) => (c.partId ?? null) === (pid ?? null))

  return (
    <div className="space-y-6">
      <nav className="text-sm text-stone-500"><Link to="/" className="underline">Bibliothèque</Link> › {b.title}</nav>
      <header>
        <h1 className="text-2xl font-bold">{b.title}</h1>
        <p className="text-sm text-stone-500">{b.partCount} parties · {b.chapterCount} chapitres · {b.wordCount} mots (calculés)</p>
      </header>
      <div className="flex gap-2 border-b border-stone-200 dark:border-stone-800">
        {([['chapters', 'Parties et chapitres'], ['characters', 'Personnages'], ['import', 'Importer un chapitre']] as const).map(([k, l]) => (
          <button key={k} onClick={() => setTab(k)} className={`-mb-px border-b-2 px-3 py-2 text-sm ${tab === k ? 'border-indigo-600 font-semibold' : 'border-transparent text-stone-500'}`}>{l}</button>
        ))}
      </div>

      {tab === 'chapters' && (
        <div className="space-y-4">
          {byPart(null).length > 0 && <ChapterList items={byPart(null)} />}
          {(parts.data ?? []).map((p) => (
            <div key={p.id}>
              <h3 className="mb-2 font-semibold">{p.title}</h3>
              {byPart(p.id).length ? <ChapterList items={byPart(p.id)} /> : <p className="text-sm text-stone-500">Aucun chapitre.</p>}
            </div>
          ))}
          {(chapters.data ?? []).length === 0 && <p className="text-stone-500">Aucun chapitre. Utilisez l’onglet « Importer un chapitre ».</p>}
          <NewPart bookId={b.id} onCreated={reload} />
        </div>
      )}

      {tab === 'characters' && (
        <div className="card">
          <p className="mb-3 text-sm text-stone-500">Personnages rattachés à ce livre (un même personnage n’est jamais dupliqué entre les tomes).</p>
          <ul className="grid grid-cols-2 gap-2 md:grid-cols-3">
            {(characters.data ?? []).map((c) => <li key={c.id}><Link className="text-indigo-600 underline" to={`/characters/${c.id}`}>{c.displayName}</Link></li>)}
          </ul>
        </div>
      )}

      {tab === 'import' && <ImportForm book={b} parts={parts.data ?? []} chapters={chapters.data ?? []} onDone={() => { reload(); setTab('chapters') }} />}
    </div>
  )
}

function ChapterList({ items }: { items: ChapterSummary[] }) {
  return (
    <ul className="divide-y divide-stone-200 rounded-md border border-stone-200 dark:divide-stone-800 dark:border-stone-800">
      {items.map((c) => (
        <li key={c.id} className="flex items-center justify-between gap-3 p-3">
          <div>
            <Link to={`/chapters/${c.id}`} className="font-medium text-indigo-700 underline dark:text-indigo-300">
              {c.displayNumber ? `Chapitre ${c.displayNumber} — ` : ''}{c.title}
            </Link>
            <div className="text-xs text-stone-500">{c.narrativeLabel ?? 'date narrative non renseignée'} · {c.wordCount} mots · version {c.versionNumber}</div>
          </div>
          <AnalysisBadge chapter={c} />
        </li>
      ))}
    </ul>
  )
}

function NewPart({ bookId, onCreated }: { bookId: string; onCreated: () => void }) {
  const [title, setTitle] = useState('')
  return (
    <form className="flex gap-2" onSubmit={async (e) => { e.preventDefault(); await post(`/api/catalog/books/${bookId}/parts`, { title }); setTitle(''); onCreated() }}>
      <input className="input max-w-xs" placeholder="Nouvelle partie" value={title} onChange={(e) => setTitle(e.target.value)} required />
      <button className="btn-ghost">Ajouter la partie</button>
    </form>
  )
}

function ImportForm({ book, parts, chapters, onDone }: { book: Book; parts: Part[]; chapters: ChapterSummary[]; onDone: () => void }) {
  const [target, setTarget] = useState('')
  const [partId, setPartId] = useState('')
  const [number, setNumber] = useState('')
  const [title, setTitle] = useState('')
  const [year, setYear] = useState('')
  const [moment, setMoment] = useState('9999')
  const [text, setText] = useState('')
  const [filename, setFilename] = useState<string | null>(null)
  const [msg, setMsg] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)

  const onFile = async (f?: File) => {
    if (!f) return
    if (!/\.(txt|md|markdown)$/i.test(f.name)) { setError('Formats acceptés pour le MVP : .txt et .md'); return }
    if (f.size > 5 * 1024 * 1024) { setError('Fichier trop volumineux (5 Mo maximum)'); return }
    setText(await f.text())
    setFilename(f.name)
    if (!title) setTitle(f.name.replace(/\.[^.]+$/, ''))
  }
  const submit = async (e: React.FormEvent) => {
    e.preventDefault()
    setError(null)
    const mo = MOMENTS.find((m) => String(m.ordinal) === moment)
    const label = year ? `${mo && mo.ordinal !== 9999 ? mo.label + ' ' : ''}${year}` : undefined
    try {
      const r = await post<{ versionNumber: number }>('/api/catalog/chapters/import', {
        bookId: book.id, chapterId: target || null, partId: partId || null, displayNumber: number || null, title, text, filename,
        narrativeLabel: label, narrativeSortKey: year ? Number(year) * 10000 + (moment === '9999' ? 0 : Number(moment)) : null,
      })
      setMsg(target ? `Nouvelle version ${r.versionNumber} enregistrée ; l’ancienne reste disponible.` : 'Chapitre importé ; analyse en cours.')
      onDone()
    } catch (err) {
      setError((err as Error).message)
    }
  }
  return (
    <form onSubmit={submit} className="card grid gap-3 md:grid-cols-2">
      <div className="md:col-span-2">
        <label className="label">Chapitre</label>
        <select className="input" value={target} onChange={(e) => setTarget(e.target.value)}>
          <option value="">Nouveau chapitre</option>
          {chapters.map((c) => <option key={c.id} value={c.id}>Nouvelle version de : {c.displayNumber ? c.displayNumber + ' — ' : ''}{c.title}</option>)}
        </select>
      </div>
      {!target && (
        <>
          <div><label className="label">Partie</label>
            <select className="input" value={partId} onChange={(e) => setPartId(e.target.value)}><option value="">Sans partie</option>{parts.map((p) => <option key={p.id} value={p.id}>{p.title}</option>)}</select></div>
          <div><label className="label">Numéro affiché</label><input className="input" value={number} onChange={(e) => setNumber(e.target.value)} placeholder="17" /></div>
        </>
      )}
      <div><label className="label">Titre</label><input className="input" value={title} onChange={(e) => setTitle(e.target.value)} required /></div>
      <div className="flex gap-2">
        <div className="w-28"><label className="label">Année narrative</label><input className="input" type="number" value={year} onChange={(e) => setYear(e.target.value)} placeholder="2007" /></div>
        <div className="flex-1"><label className="label">Moment</label>
          <select className="input" value={moment} onChange={(e) => setMoment(e.target.value)}>{MOMENTS.map((m) => <option key={m.ordinal} value={m.ordinal}>{m.label}</option>)}</select></div>
      </div>
      <div className="md:col-span-2">
        <label className="label">Fichier (.txt, .md) ou saisie directe</label>
        <input type="file" accept=".txt,.md,.markdown" onChange={(e) => void onFile(e.target.files?.[0])} className="mb-2 text-sm" />
        <textarea className="input h-56 font-serif" value={text} onChange={(e) => setText(e.target.value)} placeholder="Paragraphes séparés par une ligne vide" required />
      </div>
      <div className="md:col-span-2 flex items-center gap-3">
        <button className="btn">Importer</button>
        {msg && <span className="text-sm text-green-700">{msg}</span>}
        {error && <span className="text-sm text-red-600">{error}</span>}
      </div>
    </form>
  )
}
