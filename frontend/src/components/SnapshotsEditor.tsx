import { useState } from 'react'
import { del, patch, post } from '../api'
import { useApi } from '../hooks'
import { STATUS_LABEL, VALIDATION_STATUSES, when, type Rank, type Snapshot, type Stats } from '../types'
import SuggestInput from './SuggestInput'
import DateInput, { bookOf, dateToValue, emptyDate, valueToDate, type DateValue } from './DateInput'

/** Saisie et correction des relevés statistiques (FOR, VIT, TEC, POU, END). Une case vide = valeur inconnue, jamais 0. */
export default function SnapshotsEditor({ characterId, stats, onChange }: { characterId: string; stats: Stats; onChange: () => void }) {
  const [editing, setEditing] = useState<string | 'new' | null>(null)
  const [error, setError] = useState<string | null>(null)
  const run = async (fn: () => Promise<unknown>) => {
    setError(null)
    try { await fn(); setEditing(null); onChange() } catch (e) { setError((e as Error).message) }
  }

  return (
    <div className="card space-y-3">
      <div className="flex items-baseline justify-between">
        <h2 className="font-semibold">Relevés</h2>
        <button className="btn-ghost" onClick={() => setEditing(editing === 'new' ? null : 'new')}>Ajouter un relevé</button>
      </div>
      <p className="text-xs text-stone-500">Plusieurs relevés peuvent exister la même année (début d’été, après un événement…). Laissez une case vide quand la valeur est inconnue : elle ne devient jamais 0. Les valeurs peuvent dépasser 100 tant que l’échelle n’est pas plafonnée.</p>
      {error && <p className="text-sm text-red-600">{error}</p>}
      {editing === 'new' && (
        <SnapshotForm indicators={stats.indicators} onCancel={() => setEditing(null)}
          onSave={(b) => run(() => post(`/api/characters/${characterId}/snapshots`, b))} />
      )}
      <table className="w-full text-sm">
        <thead className="text-left text-stone-500"><tr><th>Date</th><th>Âge</th>{stats.indicators.map((k) => <th key={k}>{k}</th>)}<th>Moy.</th><th>Rang</th><th>Validation</th><th /></tr></thead>
        <tbody>
          {stats.snapshots.map((s) => (
            <tr key={s.id} className="border-t border-stone-200 align-top dark:border-stone-800">
              {editing === s.id ? (
                <td colSpan={stats.indicators.length + 6} className="py-2">
                  <SnapshotForm initial={s} indicators={stats.indicators} onCancel={() => setEditing(null)}
                    onSave={(b) => run(() => patch(`/api/characters/snapshots/${s.id}`, b))} />
                </td>
              ) : (
                <>
                  <td className="py-1">{when(s.date)}{s.event ? <div className="text-xs text-stone-500">{s.event}</div> : null}</td>
                  <td>{s.ageStated ?? '—'}</td>
                  {stats.indicators.map((k) => <td key={k}>{s.values[k] ?? '—'}</td>)}
                  <td>{s.average ?? '—'}</td>
                  <td>{s.rank ?? '—'}</td>
                  <td>{s.validationStatus !== 'CONFIRME' ? <span className="tag">{STATUS_LABEL[s.validationStatus]}</span> : null}</td>
                  <td className="whitespace-nowrap text-xs">
                    <button className="mr-3 text-indigo-600 underline" onClick={() => setEditing(s.id)}>Modifier</button>
                    <button className="text-red-600 underline" onClick={() => { if (window.confirm(`Supprimer le relevé « ${when(s.date)} » ?`)) void run(() => del(`/api/characters/snapshots/${s.id}`)) }}>Supprimer</button>
                  </td>
                </>
              )}
            </tr>
          ))}
        </tbody>
      </table>
      {stats.snapshots.length === 0 && <p className="text-sm text-stone-500">Aucun relevé.</p>}
    </div>
  )
}

type StatSystem = { indicators: { code: string; label: string }[] }
function SnapshotForm({ initial, indicators, onSave, onCancel }: {
  initial?: Snapshot; indicators: string[]; onSave: (body: Record<string, unknown>) => Promise<void>; onCancel: () => void
}) {
  const [date, setDate] = useState<DateValue>(initial ? dateToValue(initial.date) : emptyDate)
  const [age, setAge] = useState(initial?.ageStated != null ? String(initial.ageStated) : '')
  const [values, setValues] = useState<Record<string, string>>(Object.fromEntries(Object.entries(initial?.values ?? {}).map(([k, v]) => [k, v != null ? String(v) : ''])))
  // Les statistiques et l'échelle de rangs sont celles du tome choisi pour la date
  const book = bookOf(date)
  const system = useApi<StatSystem>(`/api/characters/stats/system${book ? `?bookId=${book}` : ''}`, [book]).data
  const ranks = useApi<Rank[]>(`/api/characters/ranking/ranks${book ? `?bookId=${book}` : ''}`, [book]).data ?? []
  const fields = system?.indicators ?? indicators.map((code) => ({ code, label: code }))
  const [rank, setRank] = useState(initial?.rank ?? '')
  const [state, setState] = useState(initial?.physicalState ?? '')
  const [role, setRole] = useState(initial?.role ?? '')
  const [event, setEvent] = useState(initial?.event ?? '')
  const [comment, setComment] = useState(initial?.comment ?? '')
  const [status, setStatus] = useState(initial?.validationStatus ?? 'CONFIRME')
  const blank = (v: string) => (v.trim() === '' ? null : v.trim())

  return (
    <form className="grid gap-3 rounded-md border border-stone-200 p-3 md:grid-cols-2 dark:border-stone-800" onSubmit={(e) => {
      e.preventDefault()
      // À la création, les cases vides sont simplement omises ; à la correction, elles sont envoyées à null (valeur retirée).
      const vals: Record<string, number | null> = {}
      for (const { code: k } of fields) {
        const v = (values[k] ?? '').trim()
        if (v !== '') vals[k] = Number(v)
        else if (initial) vals[k] = null
      }
      const body: Record<string, unknown> = { date: valueToDate(date), ageStated: age.trim() === '' ? null : Number(age), values: vals, status }
      if (initial) Object.assign(body, { rankCode: blank(rank), state: blank(state), role: blank(role), eventName: blank(event), comment: blank(comment) })
      else Object.assign(body, { rankCode: blank(rank) ?? undefined, state: blank(state) ?? undefined, role: blank(role) ?? undefined, eventName: blank(event) ?? undefined, comment: blank(comment) ?? undefined })
      void onSave(body)
    }}>
      <div className="md:col-span-2"><DateInput value={date} onChange={setDate} required /></div>
      <div className="md:col-span-2"><label className="label">Événement associé</label><SuggestInput suggest="events.name" value={event} onChange={setEvent} placeholder="Nom de l’événement (les événements déjà saisis sont proposés)" /></div>
      <div className="grid grid-cols-[repeat(auto-fill,minmax(7rem,1fr))] gap-2 md:col-span-2">
        {fields.map(({ code: k, label }) => (
          <div key={k}><label className="label" title={label}>{k} <span className="font-normal tracking-normal text-stone-500 normal-case">— {label}</span></label>
            <input className="input" type="number" step="any" min={0} value={values[k] ?? ''} placeholder="inconnu" onChange={(e) => setValues({ ...values, [k]: e.target.value })} /></div>
        ))}
        <div><label className="label">Âge déclaré</label><input className="input" type="number" min={0} value={age} onChange={(e) => setAge(e.target.value)} /></div>
      </div>
      <div><label className="label">Rang noté dans la source</label>
        <select className="input" value={rank} onChange={(e) => setRank(e.target.value)}><option value="">—</option>{ranks.map((r) => <option key={r.id} value={r.code}>{r.code}</option>)}</select></div>
      <div><label className="label">Validation</label>
        <select className="input" value={status} onChange={(e) => setStatus(e.target.value)}>{VALIDATION_STATUSES.map((v) => <option key={v.value} value={v.value}>{v.label}</option>)}</select></div>
      <div><label className="label">État physique</label><SuggestInput suggest="snapshots.physicalState" value={state} onChange={setState} /></div>
      <div><label className="label">Rôle dans l’événement</label><SuggestInput suggest="snapshots.role" value={role} onChange={setRole} /></div>
      <div className="md:col-span-2"><label className="label">Commentaire</label><input className="input" value={comment} onChange={(e) => setComment(e.target.value)} /></div>
      <div className="flex gap-2 md:col-span-2"><button className="btn">{initial ? 'Enregistrer' : 'Ajouter le relevé'}</button><button type="button" className="btn-ghost" onClick={onCancel}>Annuler</button></div>
    </form>
  )
}
