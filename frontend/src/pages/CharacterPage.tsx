import { useState } from 'react'
import { Link, useParams, useSearchParams } from 'react-router-dom'
import { api } from '../api'
import { useApi } from '../hooks'
import { NARRATIVE_STATUS_LABEL, type BingoBook, type Book, type CharacterDetail } from '../types'
import MomentSelect from '../components/MomentSelect'
import ScopeFilter from '../components/ScopeFilter'
import { useScope } from '../scope'
import BingoBookView from '../components/BingoBookView'
import StatsView from '../components/StatsView'
import { ageText } from '../components/QuickSheet'
import BiographyTab from '../components/BiographyTab'
import HoldingsTab from '../components/HoldingsTab'
import IdentityTab from '../components/IdentityTab'
import InjuriesRescuesTab from '../components/InjuriesRescuesTab'
import OrganizationsTab from '../components/OrganizationsTab'
import PsychologyTab from '../components/PsychologyTab'
import RelationshipsTab from '../components/RelationshipsTab'
import RanksEditor from '../components/RanksEditor'
import SnapshotsEditor from '../components/SnapshotsEditor'

type Appearance = { id: string; chapterId: string; bookId?: string; importance: number; mentionCount: number; validationStatus: string; types: string[] }
type TimelineRow = { kind: string; title: string; year?: number; label?: string }

const TABS = [['bingo', 'Bingo Book'], ['bio', 'Biographie'], ['relations', 'Relations'], ['psych', 'Psychologie'], ['organizations', 'Organisations'], ['holdings', 'Équipement et pouvoirs'], ['injuries', 'Blessures et sauvetages'], ['ranks', 'Rangs'], ['stats', 'Statistiques'], ['appearances', 'Apparitions'], ['timeline', 'Chronologie'], ['identity', 'Identité']] as const
const TYPES: Record<string, string> = { P: 'Présence', D: 'Dialogue', POV: 'Point de vue', C: 'Combat', M: 'Mention', F: 'Flashback', R: 'Rêve', L: 'Lettre', I: 'Illustration' }

export default function CharacterPage() {
  const { characterId } = useParams()
  const [params, setParams] = useSearchParams()
  const tab = params.get('tab') ?? 'bingo'
  const [year, setYear] = useState('')
  const [moment, setMoment] = useState('9999')
  const [showEmpty, setShowEmpty] = useState(false)
  const [reader, setReader] = useState(false)
  const mode = reader ? 'reader' : 'chronological'
  const dated = year ? `?view_mode=${mode}&as_of=${year}&as_of_ordinal=${moment}` : ''
  // Étude par tome / partie / chapitre : la période va de la première à la dernière date narrative des chapitres choisis
  const sc = useScope()
  const studied = sc.scope.chapterId ? sc.chapters.filter((c) => c.id === sc.scope.chapterId) : sc.scope.bookId ? sc.chapters : []
  const keys = studied.map((c) => c.narrativeSortKey).filter((k): k is number => !!k)
  const keyFrom = keys.length ? Math.min(...keys) : null
  const keyTo = keys.length ? Math.max(...keys) : null
  const period = keyFrom != null ? `&key_from=${keyFrom}&key_to=${keyTo}` : ''
  const q = (year ? dated : '?view_mode=author') + period
  const sheet = useApi<BingoBook>(`/api/characters/${characterId}/bingo-book${q}`, [q])
  const detail = useApi<CharacterDetail>(`/api/characters/${characterId}`)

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
            <span className="tag">{NARRATIVE_STATUS_LABEL[b.narrativeStatus] ?? b.narrativeStatus}</span>
            <span className="tag">{detail.data?.books.length ?? 0} livre(s)</span>
          </div>
        </div>
        <div className="flex flex-wrap items-end gap-2">
          <div><label className="label">Consulter à la date</label>
            <input className="input w-24" type="number" placeholder="année" value={year} onChange={(e) => setYear(e.target.value)} /></div>
          <div><label className="label">Moment</label>
            <MomentSelect year={year} value={moment} onChange={setMoment} disabled={!year} /></div>
          {year && <label className="flex items-center gap-1 text-sm" title="Masque aussi les faits non confirmés et les relations secrètes"><input type="checkbox" checked={reader} onChange={(e) => setReader(e.target.checked)} /> Mode lecteur</label>}
          {year && <button className="btn-ghost" onClick={() => setYear('')}>Mode auteur</button>}
          <button className="btn-ghost" onClick={exportMd}>Exporter (Markdown)</button>
        </div>
      </header>
      <details className="card" open={!!sc.scope.bookId}>
        <summary className="cursor-pointer text-sm font-semibold">Étudier par tome, partie ou chapitre{keyFrom != null ? ' — période active' : ''}</summary>
        <div className="mt-3 space-y-2">
          <ScopeFilter s={sc} show={{ organization: false, date: false, importance: false }} />
          {sc.scope.bookId && keyFrom == null && <p className="text-sm text-amber-700">Aucun chapitre de cette sélection n’a de date narrative : renseignez-la dans « Informations » du chapitre pour pouvoir limiter les rangs, statistiques et événements à ce tome.</p>}
          {keyFrom != null && <p className="text-sm text-stone-500">Rangs, statistiques et événements limités à la période des chapitres choisis ({Math.floor(keyFrom / 10000)}{keyTo != null && Math.floor(keyTo / 10000) !== Math.floor(keyFrom / 10000) ? ` à ${Math.floor(keyTo / 10000)}` : ''}). Le rang atteint avant cette période est rappelé en tête.</p>}
          {sc.scope.seriesId && !sc.scope.bookId && <p className="text-sm text-stone-500">Choisissez un tome pour limiter l’étude à une période.</p>}
        </div>
      </details>
      {year && <p className="rounded bg-indigo-50 p-2 text-sm text-indigo-800 dark:bg-indigo-950 dark:text-indigo-200">{reader ? 'Mode lecteur : seuls les faits confirmés et connus à cette date sont affichés ; les secrets et relations secrètes non révélés sont masqués.' : 'Mode chronologique : seuls les faits connus à cette date sont affichés (protection contre les révélations futures).'}</p>}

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
      {tab === 'bio' && <BiographyTab characterId={characterId!} query={dated} asOf={!!year} finalSituation={detail.data?.finalSituation} onChange={() => void detail.reload()} />}
      {tab === 'relations' && <RelationshipsTab characterId={characterId!} query={dated} readonly={!!year} onChange={() => undefined} />}
      {tab === 'psych' && <PsychologyTab characterId={characterId!} query={dated} readonly={!!year} />}
      {tab === 'injuries' && <InjuriesRescuesTab characterId={characterId!} onChange={() => void sheet.reload()} />}
      {tab === 'holdings' && <HoldingsTab characterId={characterId!} onChange={() => void sheet.reload()} />}
      {tab === 'organizations' && <OrganizationsTab characterId={characterId!} onChange={() => void sheet.reload()} />}
      {tab === 'ranks' && (year
        ? <p className="card text-sm text-stone-500">La saisie des rangs est désactivée en mode chronologique (une partie des faits est masquée). Revenez au mode auteur pour modifier.</p>
        : <RanksEditor characterId={characterId!} onChange={() => void sheet.reload()} />)}
      {tab === 'stats' && (
        <div className="space-y-6">
          <StatsView stats={b.sections.timeline} />
          {year
            ? <p className="card text-sm text-stone-500">La saisie des relevés est désactivée en mode chronologique (les relevés futurs sont masqués). Revenez au mode auteur pour modifier.</p>
            : <SnapshotsEditor characterId={characterId!} stats={b.sections.timeline} onChange={() => void sheet.reload()} />}
        </div>
      )}
      {tab === 'appearances' && <Appearances id={characterId!} />}
      {tab === 'timeline' && <Timeline id={characterId!} period={period} />}
      {tab === 'identity' && detail.data && <IdentityTab d={detail.data} narrativeStatus={b.narrativeStatus} onChange={() => { void detail.reload(); void sheet.reload() }} />}
    </div>
  )
}

function Appearances({ id }: { id: string }) {
  const list = useApi<Appearance[]>(`/api/characters/${id}/appearances`)
  const books = useApi<Book[]>('/api/catalog/books')
  const title = (bid?: string) => books.data?.find((b) => b.id === bid)?.title ?? '—'
  const [bookFilter, setBookFilter] = useState('')
  if (!list.data) return <p>Chargement…</p>
  const shown = list.data.filter((a) => !bookFilter || a.bookId === bookFilter)
  const total = shown.reduce((n, a) => n + a.mentionCount, 0)
  const present = (books.data ?? []).filter((b) => list.data!.some((a) => a.bookId === b.id))
  return (
    <div className="card space-y-3">
      <div className="max-w-xs"><label className="label">Tome</label><select className="input" value={bookFilter} onChange={(e) => setBookFilter(e.target.value)}><option value="">Tous</option>{present.map((b) => <option key={b.id} value={b.id}>{b.title}</option>)}</select></div>
      <p className="text-sm text-stone-500">{shown.length} chapitre(s) · {total} mention(s) confirmée(s). Une mention dans le texte n’est pas une présence : précisez le type d’apparition.</p>
      <table className="w-full text-sm">
        <thead className="text-left text-stone-500"><tr><th>Tome</th><th>Chapitre</th><th>Mentions</th><th>Types</th><th>Importance</th></tr></thead>
        <tbody>{shown.map((a) => (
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

function Timeline({ id, period }: { id: string; period: string }) {
  const rows = useApi<TimelineRow[]>(`/api/characters/${id}/timeline${period ? `?${period.slice(1)}` : ''}`, [period])
  return (
    <ol className="card relative space-y-2 border-l-2 border-indigo-200 pl-4 dark:border-indigo-900">
      {(rows.data ?? []).map((r, i) => (
        <li key={i}><span className="text-xs text-stone-500">{r.year ?? '?'}{r.label ? ` — ${r.label}` : ''}</span> <span className="tag">{r.kind.toLowerCase()}</span> {r.title}</li>
      ))}
    </ol>
  )
}
