import { useState } from 'react'
import { api, del, patch, post, put } from '../api'
import { useApi } from '../hooks'
import Collapsible from '../components/Collapsible'
import MomentsEditor from '../components/MomentsEditor'
import PeriodSummary from '../components/PeriodSummary'
import ScopeFilter from '../components/ScopeFilter'
import { useScope } from '../scope'
import type { Rank } from '../types'

type StatSystem = { name: string; minValue: number; maxValue: number | null; indicators: { code: string; label: string }[] }
type ScopeInfo = { source: 'GLOBAL' | 'SERIES' | 'BOOK'; own: boolean }
const SRC: Record<string, string> = { GLOBAL: 'l’échelle globale', SERIES: 'celle de sa série', BOOK: 'celle de ce tome' }

/**
 * Rangs et statistiques : quatre cadres indépendants, chacun avec son propre filtre (série, tome…) et repliable pour se concentrer sur un seul.
 * Les échelles sont globales par défaut ; un tome ou une série hérite de l'échelle globale jusqu'à ce qu'on la personnalise.
 */
export default function Settings() {
  return (
    <div className="grid gap-6 lg:grid-cols-2">
      <Collapsible id="study" title="Étude par tome, partie ou chapitre" className="lg:col-span-2"><StudySection /></Collapsible>
      <Collapsible id="ranks" title="Échelle de rangs"><RanksSection /></Collapsible>
      <Collapsible id="stats" title="Statistiques militaires"><StatsSection /></Collapsible>
      <Collapsible id="moments" title="Moments de l’année" className="lg:col-span-2"><MomentsSection /></Collapsible>
    </div>
  )
}

function StudySection() {
  const sc = useScope()
  return (
    <>
      <ScopeFilter s={sc} show={{ date: false }} title="Filtres de l’étude" />
      <PeriodSummary sc={sc} />
    </>
  )
}

function MomentsSection() {
  const sc = useScope()
  const bookTitle = sc.books.find((b) => b.id === sc.scope.bookId)?.title ?? ''
  return (
    <>
      <ScopeFilter s={sc} show={{ date: false, organization: false, importance: false, partChapter: false }} title="Tome des moments" />
      <MomentsEditor period={null} bookId={sc.scope.bookId} bookTitle={bookTitle} />
    </>
  )
}

/** Périmètre d'une échelle : le tome s'il est choisi, sinon la série, sinon l'échelle globale. */
function useScale(kind: 'ranking' | 'stats') {
  const sc = useScope()
  const bookId = sc.scope.bookId
  const seriesId = bookId ? '' : sc.scope.seriesId
  const qs = bookId ? `?bookId=${bookId}` : seriesId ? `?seriesId=${seriesId}` : ''
  const info = useApi<ScopeInfo>(`/api/characters/scales/${kind}/scope${qs}`, [qs])
  const scoped = !!(bookId || seriesId)
  const locked = scoped && info.data != null && !info.data.own
  const name = bookId ? 'ce tome' : seriesId ? 'cette série' : 'l’échelle globale'
  return { sc, bookId, seriesId, qs, info, scoped, locked, name }
}

/** Bandeau : d'où vient l'échelle affichée, et comment la personnaliser ou revenir à l'héritage. */
function Banner({ kind, scale, run }: { kind: 'ranking' | 'stats'; scale: ReturnType<typeof useScale>; run: (f: () => Promise<unknown>) => Promise<void> }) {
  const { scoped, locked, bookId, qs, name, info } = scale
  if (!scoped) return <p className="rounded bg-stone-100 p-2 text-xs text-stone-600 dark:bg-stone-800 dark:text-stone-300">Échelle globale : celle que prennent par défaut les séries et les tomes. Choisissez un tome ou une série dans le filtre pour lui donner la sienne.</p>
  return (
    <div className="flex flex-wrap items-center gap-2 rounded bg-indigo-50 p-2 text-sm dark:bg-indigo-950/50">
      <span>{locked ? <>{bookId ? 'Ce tome' : 'Cette série'} utilise {SRC[info.data?.source ?? 'GLOBAL']}.</> : <>Échelle propre à {name}.</>}</span>
      {locked
        ? <button className="btn-ghost ml-auto" onClick={() => void run(() => post(`/api/characters/scales/${kind}/override${qs}`))}>Personnaliser pour {name}</button>
        : <button className="btn-ghost ml-auto" onClick={() => { if (window.confirm('Revenir à l’échelle héritée ? (impossible si des rangs ou relevés l’utilisent)')) void run(() => del(`/api/characters/scales/${kind}/override${qs}`)) }}>Revenir à l’échelle héritée</button>}
    </div>
  )
}

function RanksSection() {
  const scale = useScale('ranking')
  const { sc, qs, locked } = scale
  const ranks = useApi<Rank[]>(`/api/characters/ranking/ranks${qs}`, [qs])
  const [code, setCode] = useState('')
  const [after, setAfter] = useState('')
  const [error, setError] = useState<string | null>(null)
  const run = async (fn: () => Promise<unknown>) => {
    setError(null)
    try { await fn(); void ranks.reload(); void scale.info.reload() } catch (e) { setError((e as Error).message) }
  }
  return (
    <>
      <ScopeFilter s={sc} show={{ date: false, organization: false, importance: false, partChapter: false }} title="Série ou tome" />
      <Banner kind="ranking" scale={scale} run={run} />
      <p className="text-sm text-stone-500">Par défaut, de D- à X avec des crans intermédiaires. Le rang est une classification indépendante : il n’est jamais calculé à partir des statistiques. Un nouveau tome prend l’échelle actuelle.</p>
      <ol className="flex flex-wrap gap-1">
        {(ranks.data ?? []).map((r) => (
          <li key={r.id} className="tag flex items-center gap-1 text-sm">
            {locked ? <span>{r.code}</span> : <>
              <button title="Renommer" onClick={() => { const v = window.prompt('Nouveau code', r.code); if (v) void run(() => put(`/api/characters/ranking/ranks/${r.id}${qs}`, { code: v })) }}>{r.code}</button>
              <button className="text-stone-400 hover:text-red-600" title="Supprimer" onClick={() => run(() => del(`/api/characters/ranking/ranks/${r.id}${qs}`))}>×</button></>}
          </li>
        ))}
      </ol>
      {!locked && (
        <form className="flex flex-wrap items-end gap-2" onSubmit={(e) => { e.preventDefault(); void run(() => post(`/api/characters/ranking/ranks${qs}`, { code, afterCode: after || null })).then(() => setCode('')) }}>
          <div><label className="label">Nouveau rang</label><input className="input w-24" value={code} onChange={(e) => setCode(e.target.value)} required /></div>
          <div><label className="label">Juste après</label>
            <select className="input" value={after} onChange={(e) => setAfter(e.target.value)}><option value="">En dernier</option>{(ranks.data ?? []).map((r) => <option key={r.id} value={r.code}>{r.code}</option>)}</select></div>
          <button className="btn">Ajouter</button>
        </form>
      )}
      {error && <p className="text-sm text-red-600">{error}</p>}
    </>
  )
}

function StatsSection() {
  const scale = useScale('stats')
  const { sc, qs, locked } = scale
  const stats = useApi<StatSystem>(`/api/characters/stats/system${qs}`, [qs])
  const [max, setMax] = useState('')
  const [newCode, setNewCode] = useState('')
  const [newLabel, setNewLabel] = useState('')
  const [error, setError] = useState<string | null>(null)
  const run = async (fn: () => Promise<unknown>) => {
    setError(null)
    try { await fn(); void stats.reload(); void scale.info.reload() } catch (e) { setError((e as Error).message) }
  }
  return (
    <>
      <ScopeFilter s={sc} show={{ date: false, organization: false, importance: false, partChapter: false }} title="Série ou tome" />
      <Banner kind="stats" scale={scale} run={run} />
      {stats.data && (
        <>
          <div className="space-y-1 text-sm">
            <div className="label">Indicateurs</div>
            <ul className="space-y-1">{stats.data.indicators.map((i) => (
              <li key={i.code} className="flex items-center justify-between gap-2">
                <span><b>{i.code}</b> — {i.label}</span>
                {!locked && (
                  <span className="flex flex-wrap gap-3 text-xs">
                    <button className="text-indigo-600 underline" onClick={() => { const v = window.prompt('Nouveau nom', i.label); if (v?.trim()) void run(() => patch(`/api/characters/stats/system/indicators/${i.code}${qs}`, { label: v })) }}>Renommer</button>
                    <button className="text-indigo-600 underline" onClick={() => { const v = window.prompt('Nouveau code court (2 à 8 lettres ou chiffres)', i.code); if (v?.trim()) void run(() => patch(`/api/characters/stats/system/indicators/${i.code}${qs}`, { code: v })) }}>Changer le code</button>
                    <button className="text-red-600 underline" onClick={() => { if (window.confirm(`Retirer l’indicateur ${i.code} ?`)) void run(() => del(`/api/characters/stats/system/indicators/${i.code}${qs}`)) }}>Retirer</button>
                  </span>
                )}
              </li>))}</ul>
            <p className="text-xs text-stone-400">Les relevés déjà saisis suivent le nouveau nom. La moyenne d’un relevé porte sur tous les indicateurs de l’échelle et n’est calculée que s’ils sont tous connus.</p>
          </div>
          {!locked && (
            <form className="flex flex-wrap items-end gap-2" onSubmit={(e) => { e.preventDefault(); void run(async () => { await post(`/api/characters/stats/system/indicators${qs}`, { code: newCode, label: newLabel }); setNewCode(''); setNewLabel('') }) }}>
              <div><label className="label">Nouvel indicateur</label><input className="input w-24" value={newCode} onChange={(e) => setNewCode(e.target.value)} placeholder="MAG" required /></div>
              <div className="min-w-[min(10rem,100%)] flex-1"><label className="label">Nom</label><input className="input" value={newLabel} onChange={(e) => setNewLabel(e.target.value)} placeholder="Magie" required /></div>
              <button className="btn-ghost">Ajouter</button>
            </form>
          )}
          <p className="text-sm">Limites : {stats.data.minValue} à {stats.data.maxValue ?? 'aucun plafond'}</p>
          {!locked && (
            <>
              <form className="flex items-end gap-2" onSubmit={(e) => { e.preventDefault(); void run(() => api(`/api/characters/stats/system/limits${qs}`, { method: 'PUT', json: { maxValue: max ? Number(max) : null } })) }}>
                <div><label className="label">Plafond (vide = aucun)</label><input className="input w-32" type="number" value={max} onChange={(e) => setMax(e.target.value)} /></div>
                <button className="btn-ghost">Enregistrer</button>
              </form>
              <p className="text-xs text-stone-400">Un plafond s’applique aux nouveaux relevés ; les relevés existants ne sont jamais modifiés.</p>
            </>
          )}
        </>
      )}
      {error && <p className="text-sm text-red-600">{error}</p>}
    </>
  )
}
