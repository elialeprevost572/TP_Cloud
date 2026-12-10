import { useState } from 'react'
import { Link } from 'react-router-dom'
import { post } from '../api'
import { useApi } from '../hooks'
import type { Book, Series, Universe } from '../types'

export default function Library() {
  const universes = useApi<Universe[]>('/api/catalog/universes')
  const series = useApi<Series[]>('/api/catalog/series')
  const books = useApi<Book[]>('/api/catalog/books')
  const reload = () => { void universes.reload(); void series.reload(); void books.reload() }
  const standalone = (books.data ?? []).filter((b) => !b.seriesId)

  return (
    <div className="space-y-8">
      <header className="flex items-center justify-between">
        <h1 className="text-2xl font-bold">Bibliothèque</h1>
      </header>
      {(universes.error || series.error) && <p className="text-red-600">{universes.error || series.error}</p>}

      {(universes.data ?? []).map((u) => (
        <section key={u.id} className="space-y-3">
          <h2 className="text-lg font-semibold">{u.name} <span className="text-sm font-normal text-stone-500">{u.genre}</span></h2>
          {u.description && <p className="text-sm text-stone-500">{u.description}</p>}
          {(series.data ?? []).filter((s) => s.universeId === u.id).map((s) => <SeriesShelf key={s.id} series={s} books={books.data ?? []} />)}
        </section>
      ))}
      {(series.data ?? []).filter((s) => !s.universeId).map((s) => <SeriesShelf key={s.id} series={s} books={books.data ?? []} />)}

      {standalone.length > 0 && (
        <section>
          <h2 className="mb-3 text-lg font-semibold">Livres indépendants</h2>
          <div className="grid grid-cols-2 gap-3 md:grid-cols-4">{standalone.map((b) => <BookCard key={b.id} book={b} />)}</div>
        </section>
      )}

      {universes.data && universes.data.length === 0 && (series.data ?? []).length === 0 && (
        <p className="text-stone-500">Bibliothèque vide. Créez un univers, une série ou un livre ci-dessous.</p>
      )}
      <CreateForms universes={universes.data ?? []} series={series.data ?? []} onCreated={reload} />
    </div>
  )
}

function SeriesShelf({ series, books }: { series: Series; books: Book[] }) {
  const own = books.filter((b) => b.seriesId === series.id)
  return (
    <div className="card">
      <div className="mb-3 flex items-baseline justify-between">
        <h3 className="font-semibold">{series.title}</h3>
        <a className="text-xs text-indigo-600 underline" href="#" onClick={(e) => { e.preventDefault(); void exportSeries(series) }}>Exporter le Bingo Book (Markdown)</a>
      </div>
      {series.synopsis && <p className="mb-3 text-sm text-stone-500">{series.synopsis}</p>}
      <div className="grid grid-cols-2 gap-3 md:grid-cols-5">{own.map((b) => <BookCard key={b.id} book={b} />)}</div>
      {own.length === 0 && <p className="text-sm text-stone-500">Aucun tome.</p>}
    </div>
  )
}

async function exportSeries(s: Series) {
  const { api } = await import('../api')
  const md = await api<string>(`/api/characters/bingo-book/export?seriesId=${s.id}&title=${encodeURIComponent('Bingo Book — ' + s.title)}`)
  const url = URL.createObjectURL(new Blob([md], { type: 'text/markdown' }))
  const a = document.createElement('a')
  a.href = url
  a.download = `bingo-book-${s.title}.md`
  a.click()
  URL.revokeObjectURL(url)
}

function BookCard({ book }: { book: Book }) {
  return (
    <Link to={`/books/${book.id}`} className="block rounded-md border border-stone-200 bg-gradient-to-b from-indigo-50 to-white p-3 hover:shadow dark:border-stone-700 dark:from-indigo-950 dark:to-stone-900">
      {book.volumeNumber != null && <div className="text-xs text-stone-500">Tome {book.volumeNumber}</div>}
      <div className="font-medium">{book.title}</div>
      <div className="mt-2 text-xs text-stone-500">{book.partCount} parties · {book.chapterCount} chapitres · {book.wordCount} mots</div>
    </Link>
  )
}

function CreateForms({ universes, series, onCreated }: { universes: Universe[]; series: Series[]; onCreated: () => void }) {
  const [kind, setKind] = useState<'universe' | 'series' | 'book'>('book')
  const [title, setTitle] = useState('')
  const [parent, setParent] = useState('')
  const [volume, setVolume] = useState('')
  const [error, setError] = useState<string | null>(null)
  const submit = async (e: React.FormEvent) => {
    e.preventDefault()
    setError(null)
    try {
      if (kind === 'universe') await post('/api/catalog/universes', { name: title })
      if (kind === 'series') await post('/api/catalog/series', { title, universeId: parent || null })
      if (kind === 'book') await post('/api/catalog/books', { title, seriesId: parent || null, volumeNumber: volume ? Number(volume) : null })
      setTitle('')
      setVolume('')
      onCreated()
    } catch (err) {
      setError((err as Error).message)
    }
  }
  return (
    <form onSubmit={submit} className="card flex flex-wrap items-end gap-3">
      <div>
        <label className="label">Créer</label>
        <select className="input" value={kind} onChange={(e) => { setKind(e.target.value as typeof kind); setParent('') }}>
          <option value="universe">Univers</option><option value="series">Série</option><option value="book">Livre ou tome</option>
        </select>
      </div>
      <div className="min-w-60 flex-1"><label className="label">{kind === 'universe' ? 'Nom' : 'Titre'}</label><input className="input" value={title} onChange={(e) => setTitle(e.target.value)} required /></div>
      {kind === 'series' && (
        <div><label className="label">Univers (facultatif)</label>
          <select className="input" value={parent} onChange={(e) => setParent(e.target.value)}><option value="">—</option>{universes.map((u) => <option key={u.id} value={u.id}>{u.name}</option>)}</select></div>
      )}
      {kind === 'book' && (
        <>
          <div><label className="label">Série (facultative)</label>
            <select className="input" value={parent} onChange={(e) => setParent(e.target.value)}><option value="">Livre indépendant</option>{series.map((s) => <option key={s.id} value={s.id}>{s.title}</option>)}</select></div>
          <div className="w-24"><label className="label">Tome</label><input className="input" type="number" value={volume} onChange={(e) => setVolume(e.target.value)} /></div>
        </>
      )}
      <button className="btn">Créer</button>
      {error && <p className="w-full text-sm text-red-600">{error}</p>}
    </form>
  )
}
