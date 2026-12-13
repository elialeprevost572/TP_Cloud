import { useEffect, useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { ApiError, api, del, patch, post, put, get } from '../api'
import { useApi } from '../hooks'
import {
  WRITING_STATUSES,
  type Book, type ChapterDetail, type ChapterSummary, type CharacterSummary, type Part, type Series, type Universe,
} from '../types'
import UniversePicker, { type UniverseChoice } from '../components/UniversePicker'
import DateInput, { type DateValue } from '../components/DateInput'
import { momentOfNarrative, resolveNarrative } from '../moments'
import AnalysisBadge from '../components/AnalysisBadge'
import EditForm from '../components/EditForm'
import FilesImport from '../components/FilesImport'
import FormDesigner from '../components/FormDesigner'

type Tab = 'chapters' | 'characters' | 'editor' | 'files' | 'forms'

export default function BookPage() {
  const { bookId } = useParams()
  const nav = useNavigate()
  const book = useApi<Book>(`/api/catalog/books/${bookId}`)
  const parts = useApi<Part[]>(`/api/catalog/books/${bookId}/parts`)
  const chapters = useApi<ChapterSummary[]>(`/api/catalog/books/${bookId}/chapters`)
  const characters = useApi<CharacterSummary[]>(`/api/characters?bookId=${bookId}`)
  const series = useApi<Series[]>('/api/catalog/series')
  const [tab, setTab] = useState<Tab>('chapters')
  const [editingBook, setEditingBook] = useState(false)
  const [editing, setEditing] = useState<string | null>(null) // « p:<id> » partie, « c:<id> » chapitre
  const [editorTarget, setEditorTarget] = useState<string>('')
  const [notice, setNotice] = useState<string | null>(null)
  const reload = () => { void book.reload(); void parts.reload(); void chapters.reload() }

  if (book.error) return <p className="text-red-600">{book.error}</p>
  if (!book.data) return <p>Chargement…</p>
  const b = book.data
  const sortedParts = [...(parts.data ?? [])].sort((x, y) => x.position - y.position)
  const byPart = (pid: string | null) => (chapters.data ?? []).filter((c) => (c.partId ?? null) === pid)
  // Ordre d'affichage = ordre de lecture : chapitres sans partie, puis chaque partie
  const groups: { part: Part | null; items: ChapterSummary[] }[] = [
    { part: null, items: byPart(null) }, ...sortedParts.map((p) => ({ part: p, items: byPart(p.id) })),
  ]

  const run = async (fn: () => Promise<unknown>) => {
    setNotice(null)
    try { await fn(); setEditing(null); reload() } catch (err) { setNotice((err as Error).message) }
  }
  const moveChapter = (c: ChapterSummary, dir: -1 | 1) => {
    const ids = groups.map((g) => g.items.map((i) => i.id))
    const g = ids.find((list) => list.includes(c.id))!
    const i = g.indexOf(c.id)
    if (i + dir < 0 || i + dir >= g.length) return
    ;[g[i], g[i + dir]] = [g[i + dir], g[i]]
    void run(() => put(`/api/catalog/books/${b.id}/chapters/order`, { ids: ids.flat() }))
  }
  const movePart = (p: Part, dir: -1 | 1) => {
    const ids = sortedParts.map((x) => x.id)
    const i = ids.indexOf(p.id)
    if (i + dir < 0 || i + dir >= ids.length) return
    ;[ids[i], ids[i + dir]] = [ids[i + dir], ids[i]]
    void run(() => put(`/api/catalog/books/${b.id}/parts/order`, { ids }))
  }
  const deleteBook = async () => {
    if (!window.confirm(`Supprimer le livre « ${b.title} » ?`)) return
    setNotice(null)
    try {
      await del(`/api/catalog/books/${b.id}`)
    } catch (err) {
      if (!(err instanceof ApiError) || err.status !== 409) { setNotice((err as Error).message); return }
      if (!window.confirm(`${err.message}\n\nSupprimer quand même le livre avec ses parties et ses chapitres ? Les textes restent en base mais disparaissent de l’interface.`)) return
      try { await del(`/api/catalog/books/${b.id}?cascade=true`) } catch (e2) { setNotice((e2 as Error).message); return }
    }
    nav('/')
  }
  const openEditor = (chapterId: string) => { setEditorTarget(chapterId); setTab('editor') }

  return (
    <div className="space-y-6">
      <nav className="text-sm text-stone-500"><Link to="/" className="underline">Bibliothèque</Link> › {b.title}</nav>
      <header className="space-y-2">
        <div className="flex flex-wrap items-baseline gap-3">
          <h1 className="text-2xl font-bold">{b.title}</h1>
          <button className="text-xs text-indigo-600 underline" onClick={() => setEditingBook(!editingBook)}>Modifier le livre</button>
          <button className="text-xs text-red-600 underline" onClick={() => void deleteBook()}>Supprimer le livre</button>
        </div>
        {b.subtitle && <p className="text-stone-500">{b.subtitle}</p>}
        <p className="text-sm text-stone-500">
          {WRITING_STATUSES.find((w) => w.value === b.writingStatus)?.label} · {b.partCount} parties · {b.chapterCount} chapitres · {b.wordCount} mots (calculés)
        </p>
        {editingBook && (
          <div className="space-y-3">
          <EditForm initial={{ title: b.title, subtitle: b.subtitle, volumeNumber: b.volumeNumber, writingStatus: b.writingStatus, seriesId: b.seriesId, synopsis: b.synopsis }} onCancel={() => setEditingBook(false)}
            onSave={async (c) => { await patch(`/api/catalog/books/${b.id}`, c); setEditingBook(false); reload() }}
            fields={[
              { key: 'title', label: 'Titre', required: true }, { key: 'subtitle', label: 'Sous-titre' },
              { key: 'volumeNumber', label: 'Numéro de tome', type: 'number' },
              { key: 'writingStatus', label: 'Statut de rédaction', type: 'select', required: true, options: WRITING_STATUSES },
              { key: 'seriesId', label: 'Série (vide = livre indépendant)', type: 'select', options: (series.data ?? []).map((s) => ({ value: s.id, label: s.title })) },
              { key: 'synopsis', label: 'Synopsis', type: 'textarea' },
            ]} />
          <BookUniverses book={b} onSaved={reload} />
          </div>
        )}
        {notice && <p className="rounded-md border border-red-300 bg-red-50 p-2 text-sm text-red-700 dark:border-red-900 dark:bg-red-950 dark:text-red-300">{notice}</p>}
      </header>
      <div className="tabs">
        {([['chapters', 'Parties et chapitres'], ['characters', 'Personnages'], ['editor', 'Écrire ou importer un chapitre'], ['files', 'Importer des fichiers'], ['forms', 'Formulaires (mode édition)']] as const).map(([k, l]) => (
          <button key={k} onClick={() => { if (k === 'editor') setEditorTarget(''); setTab(k) }} className={`-mb-px border-b-2 px-3 py-2 text-sm ${tab === k ? 'border-indigo-600 font-semibold' : 'border-transparent text-stone-500'}`}>{l}</button>
        ))}
        <button className="btn-ghost ml-auto" title="Livre assemblé dans l'ordre des parties et des chapitres" onClick={async () => {
          const md = await api<string>(`/api/catalog/books/${b.id}/export`)
          const a = document.createElement('a')
          a.href = URL.createObjectURL(new Blob([md], { type: 'text/markdown' }))
          a.download = `${b.title}.md`
          a.click()
        }}>Exporter le livre (Markdown)</button>
      </div>

      {tab === 'forms' && (
        <div className="card space-y-2">
          <p className="text-sm text-stone-500">Mode édition : réglez les formulaires de ce tome (champs masqués ou renommés, listes de propositions, champs ajoutés). Ces réglages s’ajoutent à ceux de sa série et de ses univers, et l’emportent sur eux.</p>
          <FormDesigner scopeKind="BOOK" scopeId={b.id} scopeLabel={b.title} />
        </div>
      )}

      {tab === 'chapters' && (
        <div className="space-y-4">
          <NewPart bookId={b.id} onCreated={reload} />
          {groups.map(({ part, items }) => (
            <div key={part?.id ?? 'none'}>
              {part && (
                <div className="mb-2 flex flex-wrap items-baseline gap-3">
                  <h3 className="font-semibold">{part.title}</h3>
                  <button className="text-xs text-stone-500 underline" onClick={() => movePart(part, -1)} title="Monter">↑</button>
                  <button className="text-xs text-stone-500 underline" onClick={() => movePart(part, 1)} title="Descendre">↓</button>
                  <button className="text-xs text-indigo-600 underline" onClick={() => setEditing(`p:${part.id}`)}>Modifier</button>
                  <button className="text-xs text-red-600 underline" onClick={() => {
                    if (window.confirm(`Supprimer la partie « ${part.title} » ? Ses chapitres sont conservés, sans partie.`)) void run(() => del(`/api/catalog/books/${b.id}/parts/${part.id}`))
                  }}>Supprimer</button>
                </div>
              )}
              {part && editing === `p:${part.id}` && (
                <div className="mb-2">
                  <EditForm initial={part} onCancel={() => setEditing(null)} onSave={async (c) => { await patch(`/api/catalog/books/${b.id}/parts/${part.id}`, c); setEditing(null); reload() }}
                    fields={[{ key: 'title', label: 'Titre', required: true }, { key: 'number', label: 'Numéro', type: 'number' }, { key: 'description', label: 'Description', type: 'textarea' }]} />
                </div>
              )}
              {items.length ? (
                <ul className="divide-y divide-stone-200 rounded-md border border-stone-200 dark:divide-stone-800 dark:border-stone-800">
                  {items.map((c) => (
                    <ChapterRow key={c.id} c={c} parts={sortedParts} editing={editing === `c:${c.id}`}
                      onEdit={() => setEditing(`c:${c.id}`)} onCancel={() => setEditing(null)}
                      onMove={(d) => moveChapter(c, d)} onText={() => openEditor(c.id)}
                      onSave={async (changes) => { await patch(`/api/catalog/chapters/${c.id}`, changes); setEditing(null); reload() }}
                      onDelete={() => { if (window.confirm(`Supprimer le chapitre « ${c.title} » ?`)) void run(() => del(`/api/catalog/chapters/${c.id}`)) }} />
                  ))}
                </ul>
              ) : part ? <p className="text-sm text-stone-500">Aucun chapitre.</p> : null}
            </div>
          ))}
          {(chapters.data ?? []).length === 0 && <p className="text-stone-500">Aucun chapitre. Utilisez l’onglet « Écrire ou importer un chapitre ».</p>}
        </div>
      )}

      {tab === 'files' && <FilesImport bookId={b.id} parts={parts.data ?? []} onDone={reload} />}

      {tab === 'characters' && (
        <div className="card">
          <p className="mb-3 text-sm text-stone-500">Personnages rattachés à ce livre (un même personnage n’est jamais dupliqué entre les tomes).</p>
          <ul className="grid grid-cols-2 gap-2 md:grid-cols-3">
            {(characters.data ?? []).map((c) => <li key={c.id}><Link className="text-indigo-600 underline" to={`/characters/${c.id}`}>{c.displayName}</Link></li>)}
          </ul>
          {(characters.data ?? []).length === 0 && <p className="text-sm text-stone-500">Aucun personnage rattaché pour l’instant.</p>}
        </div>
      )}

      {tab === 'editor' && (
        <ChapterEditor key={editorTarget} book={b} parts={sortedParts} chapters={chapters.data ?? []} initialTarget={editorTarget}
          onPartsChanged={() => void parts.reload()}
          onDone={() => { reload(); setTab('chapters') }} />
      )}
    </div>
  )
}

function ChapterRow({ c, parts, editing, onEdit, onCancel, onMove, onText, onSave, onDelete }: {
  c: ChapterSummary; parts: Part[]; editing: boolean
  onEdit: () => void; onCancel: () => void; onMove: (dir: -1 | 1) => void; onText: () => void
  onSave: (changes: Record<string, unknown>) => Promise<void>; onDelete: () => void
}) {
  const year = c.narrativeSortKey ? String(Math.floor(c.narrativeSortKey / 10000)) : ''
  const [narr, setNarr] = useState<DateValue>({ year, moment: momentOfNarrative(c.narrativeLabel, year) })
  const [narrError, setNarrError] = useState<string | null>(null)
  return (
    <li className="space-y-2 p-3">
      <div className="flex items-center justify-between gap-3">
        <div>
          <Link to={`/chapters/${c.id}`} className="font-medium text-indigo-700 underline dark:text-indigo-300">
            {c.displayNumber ? `Chapitre ${c.displayNumber} — ` : ''}{c.title}
          </Link>
          <div className="text-xs text-stone-500">{c.narrativeLabel ?? 'date narrative non renseignée'} · {c.wordCount} mots · version {c.versionNumber}</div>
        </div>
        <div className="flex items-center gap-3 text-xs">
          <button className="text-stone-500 underline" onClick={() => onMove(-1)} title="Monter">↑</button>
          <button className="text-stone-500 underline" onClick={() => onMove(1)} title="Descendre">↓</button>
          <button className="text-indigo-600 underline" onClick={onText}>Modifier le texte</button>
          <button className="text-indigo-600 underline" onClick={onEdit}>Informations</button>
          <button className="text-red-600 underline" onClick={onDelete}>Supprimer</button>
          <AnalysisBadge chapter={c} />
        </div>
      </div>
      {editing && (
        <div className="space-y-3">
          <EditForm onCancel={onCancel}
            initial={{ title: c.title, displayNumber: c.displayNumber, partId: c.partId, writingStatus: c.writingStatus ?? 'BROUILLON' }}
            onSave={async (changes) => { await onSave({ ...changes }) }}
            fields={[
              { key: 'title', label: 'Titre', required: true }, { key: 'displayNumber', label: 'Numéro affiché' },
              { key: 'partId', label: 'Partie', type: 'select', options: parts.map((p) => ({ value: p.id, label: p.title })) },
              { key: 'writingStatus', label: 'Statut de rédaction', type: 'select', required: true, options: WRITING_STATUSES },
            ]} />
          <div className="card space-y-2">
            <h4 className="text-sm font-semibold">Date narrative du chapitre</h4>
            <DateInput value={narr} onChange={setNarr} label="Année narrative" fixedBook={c.bookId} />
            <div className="flex items-center gap-3">
              <button className="btn-ghost" onClick={async () => {
                setNarrError(null)
                try {
                  const n = await resolveNarrative(narr.year, narr.moment, c.bookId, narr.placeAfter, narr.atStart)
                  await onSave({ narrativeLabel: n.label, narrativeSortKey: n.key })
                } catch (e) { setNarrError((e as Error).message) }
              }}>Enregistrer la date</button>
              {narrError && <span className="text-sm text-red-600">{narrError}</span>}
            </div>
            <p className="text-xs text-stone-500">Cette date situe le chapitre dans le temps : elle sert à étudier rangs, statistiques et événements tome par tome.</p>
          </div>
        </div>
      )}
    </li>
  )
}

/** Univers du livre : choisis (un ou plusieurs), ou déduits de la série, ou « aucun ». */
function BookUniverses({ book, onSaved }: { book: Book; onSaved: () => void }) {
  const universes = useApi<Universe[]>('/api/catalog/universes')
  const [choice, setChoice] = useState<UniverseChoice>({ ids: book.universeIds, mode: book.universeMode })
  const [error, setError] = useState<string | null>(null)
  return (
    <div className="card space-y-2">
      <UniversePicker universes={universes.data ?? []} value={choice} onChange={setChoice} effective={book.effectiveUniverseIds} autoHint="ceux de sa série" />
      <div className="flex items-center gap-3">
        <button className="btn-ghost" onClick={async () => {
          setError(null)
          try { await patch(`/api/catalog/books/${book.id}`, { universeIds: choice.ids, universeMode: choice.mode }); onSaved() } catch (e) { setError((e as Error).message) }
        }}>Enregistrer les univers</button>
        {error && <span className="text-sm text-red-600">{error}</span>}
      </div>
    </div>
  )
}

function NewPart({ bookId, onCreated }: { bookId: string; onCreated: () => void }) {
  const [title, setTitle] = useState('')
  const [error, setError] = useState<string | null>(null)
  return (
    <form className="flex flex-wrap items-center gap-2" onSubmit={async (e) => {
      e.preventDefault()
      setError(null)
      try { await post(`/api/catalog/books/${bookId}/parts`, { title }); setTitle(''); onCreated() } catch (err) { setError((err as Error).message) }
    }}>
      <span className="text-sm font-semibold">Parties du livre</span>
      <input className="input max-w-xs" placeholder="Nouvelle partie" value={title} onChange={(e) => setTitle(e.target.value)} required />
      <button className="btn-ghost">Ajouter la partie</button>
      {error && <span className="text-sm text-red-600">{error}</span>}
    </form>
  )
}

/** Écrire un chapitre (saisie directe) ou l'importer (.txt, .md). Choisir un chapitre existant charge son texte et enregistre une nouvelle version. */
function ChapterEditor({ book, parts, chapters, initialTarget, onDone, onPartsChanged }: {
  book: Book; parts: Part[]; chapters: ChapterSummary[]; initialTarget: string; onDone: () => void; onPartsChanged: () => void
}) {
  const [newPart, setNewPart] = useState<string | null>(null) // null = champ de création fermé
  const [target, setTarget] = useState(initialTarget)
  const [partId, setPartId] = useState('')
  const [number, setNumber] = useState('')
  const [title, setTitle] = useState('')
  const [narr, setNarr] = useState<DateValue>({ year: '', moment: '' })
  const [text, setText] = useState('')
  const [filename, setFilename] = useState<string | null>(null)
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState<string | null>(null)

  // Charger le texte courant du chapitre choisi pour le modifier
  useEffect(() => {
    if (!target) return
    let cancelled = false
    setLoading(true)
    get<ChapterDetail>(`/api/catalog/chapters/${target}`).then((c) => {
      if (cancelled) return
      setTitle(c.title)
      setText(c.blocks.map((x) => x.text).join('\n\n'))
      setFilename(null)
    }).catch((e) => { if (!cancelled) setError((e as Error).message) }).finally(() => { if (!cancelled) setLoading(false) })
    return () => { cancelled = true }
  }, [target])

  const onFile = async (f?: File) => {
    if (!f) return
    if (!/\.(txt|md|markdown)$/i.test(f.name)) { setError('Formats acceptés pour l’instant : .txt et .md'); return }
    if (f.size > 5 * 1024 * 1024) { setError('Fichier trop volumineux (5 Mo maximum)'); return }
    setError(null)
    setText(await f.text())
    setFilename(f.name)
    if (!title) setTitle(f.name.replace(/\.[^.]+$/, ''))
  }
  const submit = async (e: React.FormEvent) => {
    e.preventDefault()
    setError(null)
    try {
      const n = await resolveNarrative(narr.year, narr.moment, book.id, narr.placeAfter, narr.atStart)
      await post('/api/catalog/chapters/import', {
        bookId: book.id, chapterId: target || null, partId: partId || null, displayNumber: number || null, title, text, filename,
        narrativeLabel: n.label, narrativeSortKey: n.key,
      })
      onDone()
    } catch (err) {
      setError((err as Error).message)
    }
  }
  return (
    <form onSubmit={submit} className="card grid gap-3 md:grid-cols-2">
      <div className="md:col-span-2">
        <label className="label">Chapitre</label>
        <select className="input" value={target} onChange={(e) => { setTarget(e.target.value); setError(null) }}>
          <option value="">Nouveau chapitre</option>
          {chapters.map((c) => <option key={c.id} value={c.id}>Modifier le texte de : {c.displayNumber ? c.displayNumber + ' — ' : ''}{c.title}</option>)}
        </select>
        {target && <p className="mt-1 text-xs text-stone-500">Enregistrer crée une nouvelle version ; l’ancienne reste disponible.</p>}
      </div>
      {!target && (
        <>
          <div><label className="label">Partie</label>
            <div className="flex gap-2">
              <select className="input" value={partId} onChange={(e) => setPartId(e.target.value)}><option value="">Sans partie</option>{parts.map((p) => <option key={p.id} value={p.id}>{p.title}</option>)}</select>
              <button type="button" className="btn-ghost whitespace-nowrap" onClick={() => setNewPart(newPart === null ? '' : null)}>+ Nouvelle partie</button>
            </div>
            {newPart !== null && (
              <div className="mt-2 flex gap-2">
                <input className="input" placeholder="Titre de la partie" value={newPart} onChange={(e) => setNewPart(e.target.value)} autoFocus />
                <button type="button" className="btn" disabled={!newPart.trim()} onClick={async () => {
                  setError(null)
                  try {
                    const created = await post<Part>(`/api/catalog/books/${book.id}/parts`, { title: newPart.trim() })
                    onPartsChanged()
                    setPartId(created.id)
                    setNewPart(null)
                  } catch (err) { setError((err as Error).message) }
                }}>Créer la partie</button>
              </div>
            )}
          </div>
          <div><label className="label">Numéro affiché</label><input className="input" value={number} onChange={(e) => setNumber(e.target.value)} placeholder="17" /></div>
        </>
      )}
      <div><label className="label">Titre</label><input className="input" value={title} onChange={(e) => setTitle(e.target.value)} required /></div>
      {!target && (
        <div className="md:col-span-2"><DateInput value={narr} onChange={setNarr} label="Année narrative" fixedBook={book.id} /></div>
      )}
      <div className="md:col-span-2">
        <label className="label">Texte (saisie directe) ou fichier .txt / .md</label>
        <input type="file" accept=".txt,.md,.markdown" onChange={(e) => void onFile(e.target.files?.[0])} className="mb-2 text-sm" />
        <textarea className="input h-80 font-serif" value={text} onChange={(e) => setText(e.target.value)} disabled={loading}
          placeholder="Écrivez ici. Les paragraphes sont séparés par une ligne vide." required />
        <p className="mt-1 text-xs text-stone-500">{text.trim() ? text.trim().split(/\s+/).length : 0} mots</p>
      </div>
      <div className="flex items-center gap-3 md:col-span-2">
        <button className="btn" disabled={loading}>{target ? 'Enregistrer une nouvelle version' : 'Créer le chapitre'}</button>
        {error && <span className="text-sm text-red-600">{error}</span>}
      </div>
    </form>
  )
}
