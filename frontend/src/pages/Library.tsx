import { useState } from 'react'
import { Link } from 'react-router-dom'
import { del, patch, post } from '../api'
import EditForm from '../components/EditForm'
import UniversePicker, { noUniverseChoice, type UniverseChoice } from '../components/UniversePicker'
import { useApi } from '../hooks'
import { WRITING_STATUSES, type Book, type Series, type Universe } from '../types'

export default function Library() {
  const universes = useApi<Universe[]>('/api/catalog/universes')
  const series = useApi<Series[]>('/api/catalog/series')
  const books = useApi<Book[]>('/api/catalog/books')
  const reload = () => { void universes.reload(); void series.reload(); void books.reload() }
  const [editing, setEditing] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const done = () => { setEditing(null); reload() }
  const remove = async (path: string, question: string) => {
    if (!window.confirm(question)) return
    setNotice(null)
    try { await del(path); reload() } catch (err) { setNotice((err as Error).message) }
  }
  const standalone = (books.data ?? []).filter((b) => !b.seriesId)

  return (
    <div className="space-y-8">
      <header className="flex items-center justify-between">
        <h1 className="text-2xl font-bold">Bibliothèque</h1>
      </header>
      {(universes.error || series.error) && <p className="text-red-600">{universes.error || series.error}</p>}
      {notice && <p className="rounded-md border border-red-300 bg-red-50 p-2 text-sm text-red-700 dark:border-red-900 dark:bg-red-950 dark:text-red-300">{notice}</p>}

      {(universes.data ?? []).map((u) => (
        <section key={u.id} className="space-y-3">
          <div className="flex flex-wrap items-baseline gap-3">
            <h2 className="text-lg font-semibold">{u.name} <span className="text-sm font-normal text-stone-500">{u.genre}</span></h2>
            <button className="text-xs text-indigo-600 underline" onClick={() => setEditing(`u:${u.id}`)}>Modifier</button>
            <button className="text-xs text-red-600 underline" onClick={() => void remove(`/api/catalog/universes/${u.id}`, `Supprimer l’univers « ${u.name} » ?`)}>Supprimer</button>
          </div>
          {editing === `u:${u.id}` && (
            <EditForm initial={u} onCancel={() => setEditing(null)} onSave={async (c) => { await patch(`/api/catalog/universes/${u.id}`, c); done() }}
              fields={[{ key: 'name', label: 'Nom', required: true }, { key: 'genre', label: 'Genre' }, { key: 'description', label: 'Description', type: 'textarea' }]} />
          )}
          {u.description && <p className="text-sm text-stone-500">{u.description}</p>}
          {(series.data ?? []).filter((s) => s.effectiveUniverseIds.includes(u.id)).map((s) => (
            <SeriesShelf key={s.id} series={s} books={books.data ?? []} universes={universes.data ?? []} editing={editing === `s:${s.id}`}
              onEdit={() => setEditing(`s:${s.id}`)} onCancel={() => setEditing(null)} onSaved={done} onRemove={remove} />
          ))}
          {standalone.filter((b) => b.effectiveUniverseIds.includes(u.id)).length > 0 && (
            <div className="card">
              <h3 className="mb-2 font-semibold">Livres indépendants</h3>
              <div className="grid grid-cols-2 gap-3 md:grid-cols-5">{standalone.filter((b) => b.effectiveUniverseIds.includes(u.id)).map((b) => <BookCard key={b.id} book={b} />)}</div>
            </div>
          )}
        </section>
      ))}
      {(series.data ?? []).filter((s) => s.effectiveUniverseIds.length === 0).map((s) => (
        <SeriesShelf key={s.id} series={s} books={books.data ?? []} universes={universes.data ?? []} editing={editing === `s:${s.id}`}
          onEdit={() => setEditing(`s:${s.id}`)} onCancel={() => setEditing(null)} onSaved={done} onRemove={remove} />
      ))}

      {standalone.filter((b) => b.effectiveUniverseIds.length === 0).length > 0 && (
        <section>
          <h2 className="mb-3 text-lg font-semibold">Livres indépendants sans univers</h2>
          <div className="grid grid-cols-2 gap-3 md:grid-cols-4">{standalone.filter((b) => b.effectiveUniverseIds.length === 0).map((b) => <BookCard key={b.id} book={b} />)}</div>
        </section>
      )}

      {universes.data && universes.data.length === 0 && (series.data ?? []).length === 0 && (
        <p className="text-stone-500">Bibliothèque vide. Créez un univers, une série ou un livre ci-dessous.</p>
      )}
      <CreateForms universes={universes.data ?? []} series={series.data ?? []} onCreated={reload} />
    </div>
  )
}

function SeriesShelf({ series, books, universes, editing, onEdit, onCancel, onSaved, onRemove }: {
  series: Series; books: Book[]; universes: Universe[]; editing: boolean
  onEdit: () => void; onCancel: () => void; onSaved: () => void; onRemove: (path: string, question: string) => Promise<void>
}) {
  const own = books.filter((b) => b.seriesId === series.id)
  return (
    <div className="card">
      <div className="mb-3 flex flex-wrap items-baseline justify-between gap-2">
        <h3 className="font-semibold">{series.title} <span className="text-xs font-normal text-stone-500">{WRITING_STATUSES.find((w) => w.value === series.writingStatus)?.label}</span></h3>
        <div className="flex gap-3 text-xs">
          <button className="text-indigo-600 underline" onClick={onEdit}>Modifier</button>
          <button className="text-red-600 underline" onClick={() => void onRemove(`/api/catalog/series/${series.id}`, `Supprimer la série « ${series.title} » ?`)}>Supprimer</button>
          <a className="text-indigo-600 underline" href="#" onClick={(e) => { e.preventDefault(); void exportSeries(series) }}>Exporter le Bingo Book (Markdown)</a>
        </div>
      </div>
      {editing && (
        <div className="mb-3">
          <EditForm initial={{ title: series.title, genre: series.genre, writingStatus: series.writingStatus, synopsis: series.synopsis, description: series.description }} onCancel={onCancel} onSave={async (c) => { await patch(`/api/catalog/series/${series.id}`, c); onSaved() }}
            fields={[
              { key: 'title', label: 'Titre', required: true }, { key: 'genre', label: 'Genre' },
              { key: 'writingStatus', label: 'Statut de rédaction', type: 'select', required: true, options: WRITING_STATUSES },
              { key: 'synopsis', label: 'Synopsis', type: 'textarea' }, { key: 'description', label: 'Description', type: 'textarea' },
            ]} />
          <SeriesUniverses series={series} universes={universes} onSaved={onSaved} />
        </div>
      )}
      {series.synopsis && <p className="mb-3 text-sm text-stone-500">{series.synopsis}</p>}
      <div className="grid grid-cols-2 gap-3 md:grid-cols-5">{own.map((b) => <BookCard key={b.id} book={b} />)}</div>
      {own.length === 0 && <p className="text-sm text-stone-500">Aucun tome.</p>}
    </div>
  )
}

/** Univers de la série : un ou plusieurs, déduits de ses tomes, ou aucun. */
function SeriesUniverses({ series, universes, onSaved }: { series: Series; universes: Universe[]; onSaved: () => void }) {
  const [choice, setChoice] = useState<UniverseChoice>({ ids: series.universeIds, mode: series.universeMode })
  const [error, setError] = useState<string | null>(null)
  return (
    <div className="card mt-3 space-y-2">
      <UniversePicker universes={universes} value={choice} onChange={setChoice} effective={series.effectiveUniverseIds} autoHint="ceux de ses tomes" />
      <p className="text-xs text-stone-500">Un tome sans choix reprend les univers choisis ici. Chaque tome peut aussi avoir les siens (depuis sa page).</p>
      <div className="flex items-center gap-3">
        <button className="btn-ghost" onClick={async () => {
          setError(null)
          try { await patch(`/api/catalog/series/${series.id}`, { universeIds: choice.ids, universeMode: choice.mode }); onSaved() } catch (e) { setError((e as Error).message) }
        }}>Enregistrer les univers</button>
        {error && <span className="text-sm text-red-600">{error}</span>}
      </div>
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
  const [choice, setChoice] = useState<UniverseChoice>(noUniverseChoice)
  const [error, setError] = useState<string | null>(null)
  const submit = async (e: React.FormEvent) => {
    e.preventDefault()
    setError(null)
    try {
      if (kind === 'universe') await post('/api/catalog/universes', { name: title })
      if (kind === 'series') await post('/api/catalog/series', { title, universeIds: choice.ids, universeMode: choice.mode })
      if (kind === 'book') await post('/api/catalog/books', { title, seriesId: parent || null, volumeNumber: volume ? Number(volume) : null, universeIds: choice.ids, universeMode: choice.mode })
      setTitle('')
      setVolume('')
      setChoice(noUniverseChoice)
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
      <div className="min-w-[min(15rem,100%)] flex-1"><label className="label">{kind === 'universe' ? 'Nom' : 'Titre'}</label><input className="input" value={title} onChange={(e) => setTitle(e.target.value)} required /></div>
      {kind === 'series' && <div className="w-full"><UniversePicker universes={universes} value={choice} onChange={setChoice} autoHint="ceux de ses tomes" /></div>}
      {kind === 'book' && (
        <>
          <div><label className="label">Série (facultative)</label>
            <select className="input" value={parent} onChange={(e) => setParent(e.target.value)}><option value="">Livre indépendant</option>{series.map((s) => <option key={s.id} value={s.id}>{s.title}</option>)}</select></div>
          <div className="w-24"><label className="label">Tome</label><input className="input" type="number" value={volume} onChange={(e) => setVolume(e.target.value)} /></div>
          <div className="w-full"><UniversePicker universes={universes} value={choice} onChange={setChoice} autoHint={parent ? 'ceux de sa série' : 'aucun'} /></div>
        </>
      )}
      <button className="btn">Créer</button>
      {error && <p className="w-full text-sm text-red-600">{error}</p>}
    </form>
  )
}
