import { useState } from 'react'
import { Link } from 'react-router-dom'
import { del, patch, post } from '../api'
import { useApi } from '../hooks'
import { STATUS_LABEL, VALIDATION_STATUSES, when, type NarrativeDate, type Rank } from '../types'
import DateInput, { bookOf, dateToValue, emptyDate, valueToDate, type DateValue } from './DateInput'

type Entry = { id: string; code: string; date: NarrativeDate & { sortKey?: number }; validationStatus: string; comment?: string }

/** Historique des rangs d'un personnage : le rang n'est jamais calculé, chaque changement est daté et gardé. */
export default function RanksEditor({ characterId, onChange }: { characterId: string; onChange: () => void }) {
  const entries = useApi<Entry[]>(`/api/characters/${characterId}/ranks`)
  const [editing, setEditing] = useState<string | 'new' | null>(null)
  const [error, setError] = useState<string | null>(null)
  const done = () => { setEditing(null); void entries.reload(); onChange() }
  const run = async (fn: () => Promise<unknown>) => {
    setError(null)
    try { await fn(); done() } catch (e) { setError((e as Error).message) }
  }

  return (
    <div className="card space-y-3">
      <div className="flex items-baseline justify-between">
        <h2 className="font-semibold">Évolution des rangs</h2>
        <button className="btn-ghost" onClick={() => setEditing(editing === 'new' ? null : 'new')}>Ajouter un rang</button>
      </div>
      <p className="text-xs text-stone-500">Un rang est une classification indépendante des statistiques. L’échelle (D- à X par défaut) se modifie dans <Link className="underline" to="/settings">Rangs et statistiques</Link>.</p>
      {error && <p className="text-sm text-red-600">{error}</p>}
      {editing === 'new' && <RankForm onCancel={() => setEditing(null)} onSave={(b) => run(() => post(`/api/characters/${characterId}/ranks`, b))} />}
      <ol className="space-y-2">
        {(entries.data ?? []).map((e) => (
          <li key={e.id}>
            {editing === e.id ? (
              <RankForm initial={e} onCancel={() => setEditing(null)} onSave={(b) => run(() => patch(`/api/characters/${characterId}/ranks/${e.id}`, b))} />
            ) : (
              <div className="flex flex-wrap items-center justify-between gap-2 text-sm">
                <span><span className="tag font-bold">{e.code}</span> <span className="text-stone-500">{when(e.date)}</span>
                  {e.validationStatus !== 'CONFIRME' && <span className="tag ml-1">{STATUS_LABEL[e.validationStatus]}</span>}{e.comment ? ` · ${e.comment}` : ''}</span>
                <span className="flex gap-3 text-xs">
                  <button className="text-indigo-600 underline" onClick={() => setEditing(e.id)}>Modifier</button>
                  <button className="text-red-600 underline" onClick={() => { if (window.confirm(`Retirer le rang ${e.code} (${when(e.date)}) ?`)) void run(() => del(`/api/characters/${characterId}/ranks/${e.id}`)) }}>Supprimer</button>
                </span>
              </div>
            )}
          </li>
        ))}
        {(entries.data ?? []).length === 0 && <li className="text-sm text-stone-500">Aucun rang renseigné.</li>}
      </ol>
    </div>
  )
}

function RankForm({ initial, onSave, onCancel }: {
  initial?: Entry; onSave: (body: Record<string, unknown>) => Promise<void>; onCancel: () => void
}) {
  const [code, setCode] = useState(initial?.code ?? '')
  const [date, setDate] = useState<DateValue>(initial ? dateToValue(initial.date) : emptyDate)
  const [status, setStatus] = useState(initial?.validationStatus ?? 'CONFIRME')
  const [comment, setComment] = useState(initial?.comment ?? '')
  // L'échelle de rangs est celle du tome choisi (à défaut, celle de sa série, puis l'échelle globale)
  const book = bookOf(date)
  const ranks = useApi<Rank[]>(`/api/characters/ranking/ranks${book ? `?bookId=${book}` : ''}`, [book]).data ?? []
  return (
    <form className="grid gap-3 rounded-md border border-stone-200 p-3 md:grid-cols-2 dark:border-stone-800" onSubmit={(e) => {
      e.preventDefault()
      void onSave({ code, date: valueToDate(date), status, comment: comment.trim() || null })
    }}>
      <div className="md:col-span-2"><DateInput value={date} onChange={setDate} required /></div>
      <div><label className="label">Rang * <span className="font-normal tracking-normal text-stone-500 normal-case">— échelle de ce tome</span></label>
        <select className="input" value={code} onChange={(e) => setCode(e.target.value)} required>
          <option value="">Choisir…</option>
          {code && !ranks.some((r) => r.code === code) && <option value={code}>{code}</option>}
          {ranks.map((r) => <option key={r.id} value={r.code}>{r.code}</option>)}
        </select></div>
      <div><label className="label">Validation</label>
        <select className="input" value={status} onChange={(e) => setStatus(e.target.value)}>{VALIDATION_STATUSES.map((v) => <option key={v.value} value={v.value}>{v.label}</option>)}</select></div>
      <div className="md:col-span-2"><label className="label">Commentaire</label><input className="input" value={comment} onChange={(e) => setComment(e.target.value)} /></div>
      <div className="flex gap-2 md:col-span-2"><button className="btn">{initial ? 'Enregistrer' : 'Ajouter'}</button><button type="button" className="btn-ghost" onClick={onCancel}>Annuler</button></div>
    </form>
  )
}
