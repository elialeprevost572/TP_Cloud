import { useState } from 'react'
import { CartesianGrid, Legend, Line, LineChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import { del, patch, post } from '../api'
import { useApi } from '../hooks'
import { when, type NarrativeDate } from '../types'
import DateInput, { dateToValue, emptyDate, valueToDate, type DateValue } from './DateInput'

type Indicator = { id: string; code: string; label: string }
type Snap = { id: string; date?: NarrativeDate | null; event?: string; comment?: string; validationStatus: string; values: Record<string, number> }
type Data = { indicators: Indicator[]; snapshots: Snap[] }
const COLORS = ['#4f46e5', '#059669', '#d97706', '#db2777', '#0891b2', '#7c3aed', '#65a30d', '#dc2626']

/** Indicateurs psychologiques narratifs (0 à 100, facultatifs). Un indicateur vide est inconnu, pas zéro. Ce ne sont pas des évaluations médicales. */
export default function PsychologyTab({ characterId, query, readonly }: { characterId: string; query: string; readonly: boolean }) {
  const data = useApi<Data>(`/api/characters/${characterId}/psych${query}`, [query])
  const [editing, setEditing] = useState<string | 'new' | null>(null)
  const [error, setError] = useState<string | null>(null)
  if (data.error) return <p className="text-red-600">{data.error}</p>
  if (!data.data) return <p>Chargement…</p>
  const { indicators, snapshots } = data.data
  const chart = snapshots.filter((s) => s.date).map((s) => ({ name: when(s.date), ...s.values }))
  const run = async (f: () => Promise<unknown>) => {
    setError(null)
    try { await f(); setEditing(null); void data.reload() } catch (e) { setError((e as Error).message) }
  }
  return (
    <div className="space-y-4">
      <p className="text-sm text-stone-500">Repères d'écriture facultatifs, indépendants des statistiques militaires. Ils ne constituent pas une évaluation médicale.</p>
      {chart.length > 1 && (
        <div className="card h-72">
          <ResponsiveContainer>
            <LineChart data={chart}><CartesianGrid strokeDasharray="3 3" /><XAxis dataKey="name" /><YAxis domain={[0, 100]} /><Tooltip /><Legend />
              {indicators.map((i, n) => <Line key={i.code} type="monotone" dataKey={i.code} name={i.label} stroke={COLORS[n % COLORS.length]} connectNulls />)}
            </LineChart>
          </ResponsiveContainer>
        </div>
      )}
      <section className="card space-y-3">
        <div className="flex items-center justify-between"><h3 className="font-semibold">Relevés</h3>
          {!readonly && <button className="btn-ghost" onClick={() => setEditing(editing === 'new' ? null : 'new')}>Ajouter</button>}</div>
        {error && <p className="text-sm text-red-600">{error}</p>}
        {editing === 'new' && <Form indicators={indicators} onCancel={() => setEditing(null)} onSave={(b) => run(() => post(`/api/characters/${characterId}/psych`, b))} />}
        <ul className="space-y-2 text-sm">
          {snapshots.map((s) => editing === s.id ? (
            <li key={s.id}><Form indicators={indicators} initial={s} onCancel={() => setEditing(null)} onSave={(b) => run(() => patch(`/api/characters/${characterId}/psych/${s.id}`, b))} /></li>
          ) : (
            <li key={s.id} className="flex flex-wrap justify-between gap-2">
              <div><b>{s.date ? when(s.date) : 'date inconnue'}</b>{s.event ? ` — ${s.event}` : ''} : {indicators.filter((i) => s.values[i.code] != null).map((i) => `${i.code} ${s.values[i.code]}`).join(' · ') || 'aucune valeur'}
                {s.comment && <span className="block text-stone-500">{s.comment}</span>}</div>
              {!readonly && <span className="flex gap-3 text-xs">
                <button className="text-indigo-600 underline" onClick={() => setEditing(s.id)}>Modifier</button>
                <button className="text-red-600 underline" onClick={() => { if (window.confirm('Supprimer ce relevé ?')) void run(() => del(`/api/characters/${characterId}/psych/${s.id}`)) }}>Supprimer</button></span>}
            </li>
          ))}
          {snapshots.length === 0 && <li className="text-stone-500">Aucun relevé.</li>}
        </ul>
      </section>
      {!readonly && <Indicators indicators={indicators} onChange={() => void data.reload()} />}
    </div>
  )
}

function Form({ indicators, initial, onSave, onCancel }: { indicators: Indicator[]; initial?: Snap; onSave: (b: unknown) => Promise<void>; onCancel: () => void }) {
  const [date, setDate] = useState<DateValue>(initial?.date ? dateToValue(initial.date) : emptyDate)
  const [event, setEvent] = useState(initial?.event ?? '')
  const [comment, setComment] = useState(initial?.comment ?? '')
  const [values, setValues] = useState<Record<string, string>>(Object.fromEntries(indicators.map((i) => [i.code, initial?.values[i.code] != null ? String(initial.values[i.code]) : ''])))
  return (
    <form className="space-y-3 rounded border border-stone-200 p-3 dark:border-stone-800" onSubmit={(e) => {
      e.preventDefault()
      const v: Record<string, number> = {}
      for (const [k, x] of Object.entries(values)) if (x.trim() !== '') v[k] = Number(x)
      void onSave({ date: valueToDate(date), event: event || null, comment: comment || null, values: v })
    }}>
      <DateInput value={date} onChange={setDate} />
      <div className="grid grid-cols-3 gap-2 md:grid-cols-6">
        {indicators.map((i) => (
          <div key={i.code}><label className="label" title={i.label}>{i.code}</label>
            <input className="input" type="number" min={0} max={100} placeholder="?" value={values[i.code]} onChange={(e) => setValues({ ...values, [i.code]: e.target.value })} /></div>
        ))}
      </div>
      <div className="grid gap-3 md:grid-cols-2">
        <div><label className="label">Événement</label><input className="input" value={event} onChange={(e) => setEvent(e.target.value)} /></div>
        <div><label className="label">Commentaire</label><input className="input" value={comment} onChange={(e) => setComment(e.target.value)} /></div>
      </div>
      <div className="flex gap-2"><button className="btn">Enregistrer</button><button type="button" className="btn-ghost" onClick={onCancel}>Annuler</button></div>
    </form>
  )
}

function Indicators({ indicators, onChange }: { indicators: Indicator[]; onChange: () => void }) {
  const [code, setCode] = useState('')
  const [label, setLabel] = useState('')
  const [error, setError] = useState<string | null>(null)
  const run = async (f: () => Promise<unknown>) => { setError(null); try { await f(); onChange() } catch (e) { setError((e as Error).message) } }
  return (
    <details className="card">
      <summary className="cursor-pointer text-sm font-semibold">Indicateurs configurables ({indicators.map((i) => i.code).join(', ')})</summary>
      <ul className="mt-2 space-y-1 text-sm">
        {indicators.map((i) => <li key={i.id}><b>{i.code}</b> — {i.label}
          <button className="ml-2 text-xs text-indigo-600 underline" onClick={() => { const v = window.prompt('Nouveau nom', i.label); if (v?.trim()) void run(() => patch(`/api/characters/psych/indicators/${i.id}`, { label: v })) }}>renommer</button>
          <button className="ml-2 text-xs text-indigo-600 underline" onClick={() => { const v = window.prompt('Nouveau code court (2 à 8 lettres ou chiffres)', i.code); if (v?.trim()) void run(() => patch(`/api/characters/psych/indicators/${i.id}`, { code: v })) }}>code</button>
          <button className="ml-2 text-xs text-red-600 underline" onClick={() => void run(() => del(`/api/characters/psych/indicators/${i.id}`))}>supprimer</button></li>)}
      </ul>
      <form className="mt-3 flex flex-wrap items-end gap-2" onSubmit={(e) => { e.preventDefault(); void run(async () => { await post('/api/characters/psych/indicators', { code, label }); setCode(''); setLabel('') }) }}>
        <div className="w-24"><label className="label">Code</label><input className="input" value={code} onChange={(e) => setCode(e.target.value)} required /></div>
        <div className="min-w-48 flex-1"><label className="label">Libellé</label><input className="input" value={label} onChange={(e) => setLabel(e.target.value)} required /></div>
        <button className="btn">Ajouter</button>
      </form>
      {error && <p className="mt-2 text-sm text-red-600">{error}</p>}
    </details>
  )
}
