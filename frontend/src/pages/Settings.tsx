import { useState } from 'react'
import { api, del, patch, post, put } from '../api'
import { useApi } from '../hooks'
import MomentsEditor from '../components/MomentsEditor'
import type { Rank } from '../types'

type StatSystem = { name: string; minValue: number; maxValue: number | null; indicators: { code: string; label: string }[] }

/** Échelle de rangs (modifiable) et limites des statistiques. */
export default function Settings() {
  const ranks = useApi<Rank[]>('/api/characters/ranking/ranks')
  const stats = useApi<StatSystem>('/api/characters/stats/system')
  const [code, setCode] = useState('')
  const [after, setAfter] = useState('')
  const [max, setMax] = useState('')
  const [error, setError] = useState<string | null>(null)
  const run = async (fn: () => Promise<unknown>) => {
    setError(null)
    try { await fn(); void ranks.reload(); void stats.reload() } catch (e) { setError((e as Error).message) }
  }

  return (
    <div className="grid gap-6 md:grid-cols-2">
      <section className="card space-y-3">
        <h1 className="text-lg font-bold">Échelle de rangs</h1>
        <p className="text-sm text-stone-500">Par défaut, de D- à X avec des crans intermédiaires. Le rang est une classification indépendante : il n’est jamais calculé à partir des statistiques.</p>
        <ol className="flex flex-wrap gap-1">
          {(ranks.data ?? []).map((r) => (
            <li key={r.id} className="tag flex items-center gap-1 text-sm">
              <button title="Renommer" onClick={() => { const v = window.prompt('Nouveau code', r.code); if (v) void run(() => put(`/api/characters/ranking/ranks/${r.id}`, { code: v })) }}>{r.code}</button>
              <button className="text-stone-400 hover:text-red-600" title="Supprimer" onClick={() => run(() => del(`/api/characters/ranking/ranks/${r.id}`))}>×</button>
            </li>
          ))}
        </ol>
        <form className="flex flex-wrap items-end gap-2" onSubmit={(e) => { e.preventDefault(); void run(() => post('/api/characters/ranking/ranks', { code, afterCode: after || null })).then(() => setCode('')) }}>
          <div><label className="label">Nouveau rang</label><input className="input w-24" value={code} onChange={(e) => setCode(e.target.value)} required /></div>
          <div><label className="label">Juste après</label>
            <select className="input" value={after} onChange={(e) => setAfter(e.target.value)}><option value="">En dernier</option>{(ranks.data ?? []).map((r) => <option key={r.id} value={r.code}>{r.code}</option>)}</select></div>
          <button className="btn">Ajouter</button>
        </form>
      </section>

      <section className="card space-y-3">
        <h2 className="text-lg font-bold">Statistiques militaires</h2>
        {stats.data && (
          <>
            <div className="space-y-1 text-sm">
              <div className="label">Indicateurs (renommables)</div>
              <ul className="space-y-1">{stats.data.indicators.map((i) => (
                <li key={i.code} className="flex items-center justify-between gap-2">
                  <span><b>{i.code}</b> — {i.label}</span>
                  <span className="flex gap-3 text-xs">
                    <button className="text-indigo-600 underline" onClick={() => { const v = window.prompt('Nouveau nom', i.label); if (v?.trim()) void run(() => patch(`/api/characters/stats/system/indicators/${i.code}`, { label: v })) }}>Renommer</button>
                    <button className="text-indigo-600 underline" onClick={() => { const v = window.prompt('Nouveau code court (2 à 8 lettres ou chiffres)', i.code); if (v?.trim()) void run(() => patch(`/api/characters/stats/system/indicators/${i.code}`, { code: v })) }}>Changer le code</button>
                  </span>
                </li>))}</ul>
              <p className="text-xs text-stone-400">Les relevés déjà saisis suivent le nouveau nom.</p>
            </div>
            <p className="text-sm">Limites : {stats.data.minValue} à {stats.data.maxValue ?? 'aucun plafond'}</p>
            <form className="flex items-end gap-2" onSubmit={(e) => { e.preventDefault(); void run(() => api('/api/characters/stats/system/limits', { method: 'PUT', json: { maxValue: max ? Number(max) : null } })) }}>
              <div><label className="label">Plafond (vide = aucun)</label><input className="input w-32" type="number" value={max} onChange={(e) => setMax(e.target.value)} /></div>
              <button className="btn-ghost">Enregistrer</button>
            </form>
            <p className="text-xs text-stone-400">Un plafond s’applique aux nouveaux relevés ; les relevés existants ne sont jamais modifiés.</p>
          </>
        )}
      </section>
      <div className="md:col-span-2"><MomentsEditor /></div>
      {error && <p className="text-sm text-red-600 md:col-span-2">{error}</p>}
    </div>
  )
}
