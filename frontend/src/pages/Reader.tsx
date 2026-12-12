import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { get, post, put } from '../api'
import { useApi } from '../hooks'
import { asOfFromKey, type BingoBook, type Block, type Candidate, type ChapterDetail, type ChapterSummary, type CharacterSummary } from '../types'
import QuickSheet from '../components/QuickSheet'
import UnknownNames from '../components/UnknownNames'
import AnalysisBadge from '../components/AnalysisBadge'

type CandidatesResponse = { status: string; candidates: Candidate[] }
type Mention = { character_id: string; display_name: string; mention_count: number }

const STYLE: Record<string, string> = {
  CONFIRME: 'cursor-pointer text-indigo-700 underline decoration-indigo-400 underline-offset-2 dark:text-indigo-300',
  SUGGERE: 'cursor-pointer underline decoration-dotted decoration-indigo-500 underline-offset-4',
  AMBIGU: 'cursor-pointer rounded bg-orange-100 px-0.5 dark:bg-orange-900',
  A_REVOIR: 'cursor-pointer rounded bg-amber-100 px-0.5 dark:bg-amber-900',
  REJETE: '',
}

export default function Reader() {
  const { chapterId } = useParams()
  const chapter = useApi<ChapterDetail>(`/api/catalog/chapters/${chapterId}`)
  const cands = useApi<CandidatesResponse>(`/api/analysis/chapters/${chapterId}/candidates`)
  const mentions = useApi<Mention[]>(`/api/analysis/chapters/${chapterId}/mentions`)
  const toc = useApi<ChapterSummary[]>(chapter.data ? `/api/catalog/books/${chapter.data.bookId}/chapters` : null)
  const characters = useApi<CharacterSummary[]>('/api/characters')
  const [open, setOpen] = useState<Candidate | null>(null)
  const [panel, setPanel] = useState<string | null>(null)
  const [selection, setSelection] = useState<{ blockId: string; start: number; end: number; text: string } | null>(null)
  const [error, setError] = useState<string | null>(null)
  const sheets = useRef(new Map<string, Promise<BingoBook>>())
  const asOf = asOfFromKey(chapter.data?.narrativeSortKey)
  // Mode lecteur : fiches limitées aux faits confirmés connus à la date du chapitre (préférence conservée)
  const [spoilerFree, setSpoilerFree] = useState(() => localStorage.getItem('lum.readerMode') === '1')

  // Fiche à la date du chapitre (mode chronologique), mise en cache par personnage
  const sheet = useCallback((id: string) => {
    let p = sheets.current.get(id)
    if (!p) {
      const q = asOf ? `?view_mode=${spoilerFree ? 'reader' : 'chronological'}&as_of=${asOf.year}&as_of_ordinal=${asOf.ordinal || 9999}` : ''
      p = get<BingoBook>(`/api/characters/${id}/bingo-book${q}`)
      sheets.current.set(id, p)
    }
    return p
  }, [asOf?.year, asOf?.ordinal, spoilerFree])

  const reloadCands = cands.reload, reloadMentions = mentions.reload, reloadChapter = chapter.reload
  const refresh = useCallback(() => { void reloadCands(); void reloadMentions(); void reloadChapter() }, [reloadCands, reloadMentions, reloadChapter])

  // Tant que l'analyse est en attente, on interroge régulièrement (l'import est asynchrone)
  const pending = chapter.data?.analysisStatus === 'ANALYSE_EN_ATTENTE' || cands.data?.status === 'EN_ATTENTE'
  useEffect(() => {
    if (!pending) return
    const t = setInterval(refresh, 2000)
    return () => clearInterval(t)
  }, [pending, refresh])

  useEffect(() => { sheets.current.clear(); setPanel(null); setOpen(null) }, [chapterId, spoilerFree])

  // Progression de lecture : le chapitre ouvert est mémorisé pour son livre
  const bookId = chapter.data?.bookId
  useEffect(() => { if (bookId && chapterId) void put(`/api/catalog/books/${bookId}/progress`, { chapterId }).catch(() => undefined) }, [bookId, chapterId])

  const byBlock = useMemo(() => {
    const m = new Map<string, Candidate[]>()
    for (const c of cands.data?.candidates ?? []) {
      if (!m.has(c.blockId)) m.set(c.blockId, [])
      m.get(c.blockId)!.push(c)
    }
    for (const list of m.values()) list.sort((a, b) => a.start - b.start)
    return m
  }, [cands.data])

  const act = async (fn: () => Promise<unknown>) => {
    setError(null)
    try {
      await fn()
      setOpen(null)
      setSelection(null)
      refresh()
    } catch (e) {
      setError((e as Error).message)
    }
  }

  const onMouseUp = (block: Block) => {
    const sel = window.getSelection()
    if (!sel || sel.isCollapsed) return
    const container = document.getElementById(`block-${block.id}`)
    if (!container || !container.contains(sel.anchorNode) || !container.contains(sel.focusNode)) return
    const range = sel.getRangeAt(0)
    const pre = document.createRange()
    pre.selectNodeContents(container)
    pre.setEnd(range.startContainer, range.startOffset)
    const start = pre.toString().length
    const text = range.toString()
    if (text.trim().length < 2) return
    setSelection({ blockId: block.id, start, end: start + text.length, text })
  }

  if (chapter.error) return <p className="text-red-600">{chapter.error}</p>
  if (!chapter.data) return <p>Chargement…</p>
  const c = chapter.data
  const suggested = (cands.data?.candidates ?? []).filter((x) => x.status === 'SUGGERE').length
  const toResolve = (cands.data?.candidates ?? []).filter((x) => x.status === 'AMBIGU' || x.status === 'A_REVOIR')

  return (
    <div className="grid grid-cols-1 gap-6 xl:grid-cols-[14rem_1fr_20rem]">
      {/* Sommaire */}
      <aside className="xl:sticky xl:top-4 h-fit space-y-1 text-sm">
        <Link to={`/books/${c.bookId}`} className="mb-2 block text-xs text-stone-500 underline">← Livre</Link>
        {(toc.data ?? []).map((t) => (
          <Link key={t.id} to={`/chapters/${t.id}`} className={`block rounded px-2 py-1 ${t.id === c.id ? 'bg-indigo-50 font-semibold dark:bg-indigo-950' : 'hover:bg-stone-100 dark:hover:bg-stone-800'}`}>
            {t.displayNumber ? `${t.displayNumber}. ` : ''}{t.title}
          </Link>
        ))}
      </aside>

      {/* Texte */}
      <article className="min-w-0">
        <header className="mb-4 flex items-start justify-between gap-3">
          <div>
            <h1 className="text-2xl font-bold">{c.displayNumber ? `Chapitre ${c.displayNumber} — ` : ''}{c.title}</h1>
            <p className="text-sm text-stone-500">{c.narrativeLabel ?? 'Date narrative non renseignée'} · version {c.versionNumber}</p>
          </div>
          <AnalysisBadge chapter={c} />
        </header>
        {pending && <div className="mb-4 rounded bg-amber-50 p-2 text-sm text-amber-800 dark:bg-amber-950 dark:text-amber-200">Analyse en attente : le texte reste lisible, les annotations apparaîtront dès que le service d’analyse aura traité le chapitre.</div>}
        {error && <p className="mb-2 text-sm text-red-600">{error}</p>}
        <div className="space-y-4 font-serif text-lg leading-relaxed">
          {c.blocks.map((b) => (
            <div key={b.id} id={`block-${b.id}`} onMouseUp={() => onMouseUp(b)}>
              <Annotated block={b} items={byBlock.get(b.id) ?? []} onOpen={setOpen} onPanel={setPanel} sheet={sheet} />
            </div>
          ))}
        </div>
        <nav className="mt-8 flex justify-between text-sm">
          {c.previousChapterId ? <Link className="text-indigo-600 underline" to={`/chapters/${c.previousChapterId}`}>← Chapitre précédent</Link> : <span />}
          {c.nextChapterId ? <Link className="text-indigo-600 underline" to={`/chapters/${c.nextChapterId}`}>Chapitre suivant →</Link> : <span />}
        </nav>
      </article>

      {/* Panneau contextuel */}
      <aside className="xl:sticky xl:top-4 h-fit space-y-4">
        {panel && <SidePanel id={panel} sheet={sheet} onClose={() => setPanel(null)} />}

        {open && (
          <div className="card space-y-2 text-sm">
            <div className="flex justify-between"><b>« {open.quote} »</b><button onClick={() => setOpen(null)}>✕</button></div>
            <p className="text-xs text-stone-500">Statut : {open.status.toLowerCase()} · confiance {Math.round(open.confidence * 100)} % · {open.origin.toLowerCase()}</p>
            {open.status === 'AMBIGU' && <p className="text-xs text-orange-700">Nom partagé : rien n’est attribué sans votre choix.</p>}
            <div className="space-y-1">
              {open.options.map((o) => (
                <button key={o.characterId} className="btn-ghost w-full justify-between" onClick={() => act(() => post(`/api/analysis/candidates/${open.id}/confirm`, { characterId: o.characterId }))}>
                  <span>{o.displayName}</span><span className="text-xs text-stone-500">{Math.round(o.score * 100)} %</span>
                </button>
              ))}
            </div>
            <CharacterPicker characters={characters.data ?? []} label="Autre personnage" onPick={(id) => act(() => post(`/api/analysis/candidates/${open.id}/confirm`, { characterId: id }))} />
            <button className="text-xs text-red-600 underline" onClick={() => act(() => post(`/api/analysis/candidates/${open.id}/reject`))}>Ce n’est pas un personnage (ignorer)</button>
          </div>
        )}

        {selection && (
          <div className="card space-y-2 text-sm">
            <div className="flex justify-between"><b>Annoter « {selection.text} »</b><button onClick={() => setSelection(null)}>✕</button></div>
            <CharacterPicker characters={characters.data ?? []} label="Personnage désigné" onPick={(id) => act(() => post(`/api/analysis/chapters/${c.id}/mentions`, { blockId: selection.blockId, start: selection.start, end: selection.end, characterId: id }))} />
          </div>
        )}

        {!pending && <UnknownNames chapterId={c.id} bookId={c.bookId} characters={characters.data ?? []} readonly={false} onChanged={() => { refresh(); void characters.reload() }} />}
        <div className="card space-y-3 text-sm">
          <h2 className="font-semibold">Personnages du chapitre</h2>
          {suggested > 0 && <button className="btn w-full justify-center" onClick={() => act(() => post(`/api/analysis/chapters/${c.id}/confirm-unambiguous`))}>Confirmer les {suggested} occurrence(s) non ambiguë(s)</button>}
          {toResolve.length > 0 && <p className="text-orange-700">{toResolve.length} occurrence(s) à trancher (surlignées).</p>}
          <ul className="space-y-1">
            {(mentions.data ?? []).map((m) => (
              <li key={m.character_id} className="flex justify-between">
                <button className="text-indigo-600 underline" onClick={() => setPanel(m.character_id)}>{m.display_name}</button>
                <span className="text-xs text-stone-500">{m.mention_count} mention(s)</span>
              </li>
            ))}
          </ul>
          {(mentions.data ?? []).length === 0 && !pending && <p className="text-xs text-stone-500">Aucune mention confirmée.</p>}
          <button className="text-xs text-stone-500 underline" onClick={() => act(() => post(`/api/analysis/chapters/${c.id}/analyze`))}>Réanalyser le chapitre</button>
          <label className="flex items-center gap-2 text-xs text-stone-600 dark:text-stone-400" title="Les fiches ne montrent que les faits confirmés et connus à la date du chapitre">
            <input type="checkbox" checked={spoilerFree} onChange={(e) => { localStorage.setItem('lum.readerMode', e.target.checked ? '1' : '0'); setSpoilerFree(e.target.checked) }} /> Mode lecteur (sans révélations)
          </label>
          <p className="text-xs text-stone-400">Astuce : sélectionnez un mot du texte pour l’annoter (surnom, périphrase).</p>
        </div>
      </aside>
    </div>
  )
}

function Annotated({ block, items, onOpen, onPanel, sheet }: {
  block: Block; items: Candidate[]; onOpen: (c: Candidate) => void; onPanel: (id: string) => void; sheet: (id: string) => Promise<BingoBook>
}) {
  const parts: React.ReactNode[] = []
  let pos = 0
  for (const it of items) {
    if (it.start < pos) continue
    if (it.start > pos) parts.push(block.text.slice(pos, it.start))
    const text = block.text.slice(it.start, it.end)
    if (it.status === 'CONFIRME' && it.resolvedCharacterId) {
      parts.push(<Name key={it.id} text={text} id={it.resolvedCharacterId} onPanel={onPanel} onEdit={() => onOpen(it)} sheet={sheet} />)
    } else if (it.status === 'REJETE') {
      parts.push(text)
    } else {
      parts.push(<span key={it.id} className={STYLE[it.status]} title="Cliquer pour valider" onClick={() => onOpen(it)}>{text}</span>)
    }
    pos = it.end
  }
  if (pos < block.text.length) parts.push(block.text.slice(pos))
  return <>{parts}</>
}

/** Nom confirmé : infobulle au survol (appui sur mobile), fiche rapide au clic. */
function Name({ text, id, onPanel, onEdit, sheet }: { text: string; id: string; onPanel: (id: string) => void; onEdit: () => void; sheet: (id: string) => Promise<BingoBook> }) {
  const [data, setData] = useState<BingoBook | null>(null)
  const [show, setShow] = useState(false)
  const enter = () => { setShow(true); void sheet(id).then(setData).catch(() => setData(null)) }
  return (
    <span className="relative" onMouseEnter={enter} onMouseLeave={() => setShow(false)}>
      <span className={STYLE.CONFIRME} onClick={() => onPanel(id)} onContextMenu={(e) => { e.preventDefault(); onEdit() }}>{text}</span>
      {show && (
        <span className="absolute top-full left-0 z-20 mt-1 block w-72 rounded-lg border border-stone-200 bg-white p-3 font-sans text-base shadow-lg dark:border-stone-700 dark:bg-stone-900">
          {data ? <QuickSheet sheet={data} compact /> : <span className="text-sm text-stone-500">Chargement…</span>}
        </span>
      )}
    </span>
  )
}

function SidePanel({ id, sheet, onClose }: { id: string; sheet: (id: string) => Promise<BingoBook>; onClose: () => void }) {
  const [data, setData] = useState<BingoBook | null>(null)
  const [error, setError] = useState<string | null>(null)
  useEffect(() => { setData(null); sheet(id).then(setData).catch((e) => setError((e as Error).message)) }, [id, sheet])
  return (
    <div className="card">
      {error ? <p className="text-sm text-red-600">Fiche indisponible : {error}</p> : data ? <QuickSheet sheet={data} onClose={onClose} /> : <p className="text-sm">Chargement…</p>}
    </div>
  )
}

function CharacterPicker({ characters, label, onPick }: { characters: CharacterSummary[]; label: string; onPick: (id: string) => void }) {
  const [v, setV] = useState('')
  return (
    <div className="flex gap-2">
      <select className="input" value={v} onChange={(e) => setV(e.target.value)} aria-label={label}>
        <option value="">{label}…</option>
        {characters.map((c) => <option key={c.id} value={c.id}>{c.displayName}</option>)}
      </select>
      <button className="btn-ghost" disabled={!v} onClick={() => onPick(v)}>OK</button>
    </div>
  )
}
