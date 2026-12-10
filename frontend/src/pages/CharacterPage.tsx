import { useState } from 'react'
import { Link, useParams, useSearchParams } from 'react-router-dom'
import { api, del, post } from '../api'
import { useApi } from '../hooks'
import { MOMENTS, type BingoBook, type Book } from '../types'
import BingoBookView from '../components/BingoBookView'
import StatsView from '../components/StatsView'
import { ageText } from '../components/QuickSheet'

type Detail = {
  id: string; displayName: string; names: { kind: string; value: string }[]
  aliases: { id: string; value: string; category: string; source: string }[]
  books: { bookId: string; seriesId?: string; linkType: string }[]
}
type Appearance = { id: string; chapterId: string; bookId?: string; importance: number; mentionCount: number; validationStatus: string; types: string[] }
type TimelineRow = { kind: string; title: string; year?: number; label?: string }

const TABS = [['bingo', 'Bingo Book'], ['stats', 'Statistiques'], ['appearances', 'Apparitions'], ['timeline', 'Chronologie'], ['identity', 'Noms et alias']] as const
const TYPES: Record<string, string> = { P: 'Présence', D: 'Dialogue', POV: 'Point de vue', C: 'Combat', M: 'Mention', F: 'Flashback', R: 'Rêve', L: 'Lettre', I: 'Illustration' }

export default function CharacterPage() {
  const { characterId } = useParams()
  const [params, setParams] = useSearchParams()
  const tab = params.get('tab') ?? 'bingo'
  const [year, setYear] = useState('')
  const [moment, setMoment] = useState('9999')
  const [showEmpty, setShowEmpty] = useState(false)
  const q = year ? `?view_mode=chronological&as_of=${year}&as_of_ordinal=${moment}` : '?view_mode=author'
  const sheet = useApi<BingoBook>(`/api/characters/${characterId}/bingo-book${q}`, [q])
  const detail = useApi<Detail>(`/api/characters/${characterId}`)

  if (sheet.error) return <p className="text-red-600">{sheet.error}</p>
  if (!sheet.data) return <p>Chargement…</p>
  const b = sheet.data
  const org = b.sections.organization.filter((o) => !o.to).map((o) => String(o.organization)).join(', ')

  const exportMd = async () => {
    const md = await api<string>(`/api/characters/${characterId}/bingo-book/export`)
    const url = URL.createObjectURL(new Blob([md], { type: 'text/markdown' }))
    const a = document.createElement('a')
    a.href = url
    a.download = `${b.displayName}.md`
    a.click()
  }

  return (
    <div className="space-y-6">
      <nav className="text-sm text-stone-500"><Link to="/characters" className="underline">Personnages</Link> › {b.displayName}</nav>
      <header className="card flex flex-wrap items-start justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold">{b.displayName}</h1>
          <p className="text-sm text-stone-500">{b.aliases.filter((a) => a.value !== b.displayName).map((a) => a.value).join(' · ')}</p>
          <div className="mt-2 flex flex-wrap gap-2 text-sm">
            {ageText(b) && <span className="tag">{ageText(b)}</span>}
            {org && <span className="tag">{org}</span>}
            <span className="tag font-bold">Rang {b.currentRank ?? '—'}</span>
            <span className="tag">{b.narrativeStatus.toLowerCase()}</span>
            <span className="tag">{detail.data?.books.length ?? 0} livre(s)</span>
          </div>
        </div>
        <div className="flex flex-wrap items-end gap-2">
          <div><label className="label">Consulter à la date</label>
            <input className="input w-24" type="number" placeholder="année" value={year} onChange={(e) => setYear(e.target.value)} /></div>
          <div><label className="label">Moment</label>
            <select className="input" value={moment} onChange={(e) => setMoment(e.target.value)} disabled={!year}>{MOMENTS.map((m) => <option key={m.ordinal} value={m.ordinal}>{m.label}</option>)}</select></div>
          {year && <button className="btn-ghost" onClick={() => setYear('')}>Mode auteur</button>}
          <button className="btn-ghost" onClick={exportMd}>Exporter (Markdown)</button>
        </div>
      </header>
      {year && <p className="rounded bg-indigo-50 p-2 text-sm text-indigo-800 dark:bg-indigo-950 dark:text-indigo-200">Mode chronologique : seuls les faits connus à cette date sont affichés (protection contre les révélations futures).</p>}

      <div className="flex gap-2 border-b border-stone-200 dark:border-stone-800">
        {TABS.map(([k, l]) => (
          <button key={k} onClick={() => setParams({ tab: k })} className={`-mb-px border-b-2 px-3 py-2 text-sm ${tab === k ? 'border-indigo-600 font-semibold' : 'border-transparent text-stone-500'}`}>{l}</button>
        ))}
      </div>

      {tab === 'bingo' && (
        <div className="card">
          <label className="mb-4 flex items-center gap-2 text-sm text-stone-500"><input type="checkbox" checked={showEmpty} onChange={(e) => setShowEmpty(e.target.checked)} /> Afficher les rubriques vides</label>
          <BingoBookView b={b} showEmpty={showEmpty} />
          {b.description && <div className="mt-6 border-t border-stone-200 pt-4 text-sm whitespace-pre-line text-stone-600 dark:border-stone-800 dark:text-stone-400">{b.description}</div>}
        </div>
      )}
      {tab === 'stats' && <StatsView stats={b.sections.timeline} />}
      {tab === 'appearances' && <Appearances id={characterId!} />}
      {tab === 'timeline' && <Timeline id={characterId!} />}
      {tab === 'identity' && detail.data && <Identity d={detail.data} onChange={() => { void detail.reload(); void sheet.reload() }} />}
    </div>
  )
}

function Appearances({ id }: { id: string }) {
  const list = useApi<Appearance[]>(`/api/characters/${id}/appearances`)
  const books = useApi<Book[]>('/api/catalog/books')
  const title = (bid?: string) => books.data?.find((b) => b.id === bid)?.title ?? '—'
  if (!list.data) return <p>Chargement…</p>
  const total = list.data.reduce((n, a) => n + a.mentionCount, 0)
  return (
    <div className="card space-y-3">
      <p className="text-sm text-stone-500">{list.data.length} chapitre(s) · {total} mention(s) confirmée(s). Une mention dans le texte n’est pas une présence : précisez le type d’apparition.</p>
      <table className="w-full text-sm">
        <thead className="text-left text-stone-500"><tr><th>Tome</th><th>Chapitre</th><th>Mentions</th><th>Types</th><th>Importance</th></tr></thead>
        <tbody>{list.data.map((a) => (
          <tr key={a.id} className="border-t border-stone-200 dark:border-stone-800">
            <td className="py-1">{title(a.bookId)}</td>
            <td><Link className="text-indigo-600 underline" to={`/chapters/${a.chapterId}`}>ouvrir</Link></td>
            <td>{a.mentionCount}</td>
            <td><div className="flex flex-wrap gap-1">{Object.entries(TYPES).map(([k, l]) => (
              <button key={k} title={l} className={`tag ${a.types.includes(k) ? 'bg-indigo-600 text-white' : ''}`}
                onClick={async () => {
                  const types = a.types.includes(k) ? a.types.filter((t) => t !== k) : [...a.types, k]
                  await api(`/api/characters/appearances/${a.id}`, { method: 'PUT', json: { types } })
                  void list.reload()
                }}>{k}</button>))}</div></td>
            <td><select className="input w-16" value={a.importance} onChange={async (e) => { await api(`/api/characters/appearances/${a.id}`, { method: 'PUT', json: { importance: Number(e.target.value) } }); void list.reload() }}>
              {[0, 1, 2, 3, 4, 5].map((n) => <option key={n}>{n}</option>)}</select></td>
          </tr>))}</tbody>
      </table>
    </div>
  )
}

function Timeline({ id }: { id: string }) {
  const rows = useApi<TimelineRow[]>(`/api/characters/${id}/timeline`)
  return (
    <ol className="card relative space-y-2 border-l-2 border-indigo-200 pl-4 dark:border-indigo-900">
      {(rows.data ?? []).map((r, i) => (
        <li key={i}><span className="text-xs text-stone-500">{r.year ?? '?'}{r.label ? ` — ${r.label}` : ''}</span> <span className="tag">{r.kind.toLowerCase()}</span> {r.title}</li>
      ))}
    </ol>
  )
}

function Identity({ d, onChange }: { d: Detail; onChange: () => void }) {
  const [alias, setAlias] = useState('')
  const [error, setError] = useState<string | null>(null)
  const run = async (fn: () => Promise<unknown>) => {
    setError(null)
    try { await fn(); onChange() } catch (e) { setError((e as Error).message) }
  }
  return (
    <div className="grid gap-4 md:grid-cols-2">
      <div className="card">
        <h3 className="mb-2 font-semibold">Noms</h3>
        <ul className="text-sm">{d.names.map((n, i) => <li key={i}><span className="text-stone-500">{n.kind.toLowerCase().replace('_', ' ')} :</span> {n.value}</li>)}</ul>
        <p className="mt-2 text-xs text-stone-400">Plusieurs prénoms sont possibles ; le nom affiché utilise le premier.</p>
      </div>
      <div className="card space-y-2">
        <h3 className="font-semibold">Alias (utilisés par la recherche et la détection)</h3>
        <ul className="space-y-1 text-sm">{d.aliases.map((a) => (
          <li key={a.id} className="flex justify-between gap-2"><span>{a.value} <span className="tag">{a.category.toLowerCase()}</span></span>
            {a.source === 'MANUAL' && <button className="text-xs text-red-600 underline" onClick={() => run(() => del(`/api/characters/${d.id}/aliases/${a.id}`))}>retirer</button>}</li>))}</ul>
        <form className="flex gap-2" onSubmit={(e) => { e.preventDefault(); void run(() => post(`/api/characters/${d.id}/aliases`, { value: alias, category: 'SURNOM' })).then(() => setAlias('')) }}>
          <input className="input" value={alias} onChange={(e) => setAlias(e.target.value)} placeholder="Surnom, nom de code, titre…" required />
          <button className="btn-ghost">Ajouter</button>
        </form>
        {error && <p className="text-sm text-red-600">{error}</p>}
      </div>
    </div>
  )
}
