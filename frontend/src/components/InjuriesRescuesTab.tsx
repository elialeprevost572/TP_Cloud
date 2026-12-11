import { useState } from 'react'
import { Link } from 'react-router-dom'
import { del, patch, post } from '../api'
import { useApi } from '../hooks'
import { SEVERITY_LABEL, STATUS_LABEL, VALIDATION_STATUSES, when, type CharacterSummary, type Injury, type Rescue } from '../types'
import DateInput, { dateToValue, emptyDate, valueToDate, type DateValue } from './DateInput'

/** Onglet « Blessures et sauvetages » : saisis une fois, les sauvetages apparaissent dans la fiche des deux personnages. */
export default function InjuriesRescuesTab({ characterId, onChange }: { characterId: string; onChange: () => void }) {
  const characters = useApi<CharacterSummary[]>('/api/characters')
  const others = (characters.data ?? []).filter((c) => c.id !== characterId)
  return (
    <div className="grid gap-4 md:grid-cols-2">
      <Injuries characterId={characterId} others={others} onChange={onChange} />
      <Rescues characterId={characterId} others={others} onChange={onChange} />
    </div>
  )
}

function useRunner(reloads: (() => void)[], onChange: () => void) {
  const [error, setError] = useState<string | null>(null)
  const [editing, setEditing] = useState<string | 'new' | null>(null)
  const run = async (fn: () => Promise<unknown>) => {
    setError(null)
    try { await fn(); setEditing(null); reloads.forEach((r) => r()); onChange() } catch (e) { setError((e as Error).message) }
  }
  return { error, editing, setEditing, run }
}

function Injuries({ characterId, others, onChange }: { characterId: string; others: CharacterSummary[]; onChange: () => void }) {
  const list = useApi<Injury[]>(`/api/characters/${characterId}/injuries`)
  const { error, editing, setEditing, run } = useRunner([() => void list.reload()], onChange)
  const base = `/api/characters/${characterId}/injuries`
  return (
    <section className="card space-y-3">
      <div className="flex items-baseline justify-between"><h2 className="font-semibold">Blessures</h2>
        <button className="btn-ghost" onClick={() => setEditing(editing === 'new' ? null : 'new')}>Ajouter</button></div>
      <p className="text-xs text-stone-500">Une blessure peut avoir un impact sur les statistiques, mais cet impact se saisit explicitement dans un relevé.</p>
      {error && <p className="text-sm text-red-600">{error}</p>}
      {editing === 'new' && <InjuryForm others={others} onCancel={() => setEditing(null)} onSave={(b) => run(() => post(base, b))} />}
      <ul className="space-y-2 text-sm">
        {(list.data ?? []).map((i) => (
          <li key={i.id}>
            {editing === i.id ? <InjuryForm initial={i} others={others} onCancel={() => setEditing(null)} onSave={(b) => run(() => patch(`${base}/${i.id}`, b))} /> : (
              <div className="flex flex-wrap items-start justify-between gap-2">
                <span><b>{i.injuryType}</b>{i.location ? ` — ${i.location}` : ''}{i.severity ? ` (${SEVERITY_LABEL[i.severity]})` : ''} <span className="text-stone-500">{i.date ? when(i.date) : 'date inconnue'}</span>
                  {i.healedDate ? ` · guérie en ${when(i.healedDate)}` : ''}{i.healer ? ` · soignée par ${i.healer}` : ''}
                  {i.validationStatus !== 'CONFIRME' && <span className="tag ml-1">{STATUS_LABEL[i.validationStatus]}</span>}
                  {[i.consequences && `Conséquences : ${i.consequences}`, i.treatment && `Soins : ${i.treatment}`, i.permanentEffects && `Séquelles : ${i.permanentEffects}`, i.comment].filter(Boolean).map((t, k) => <span key={k} className="block text-stone-500">{t}</span>)}</span>
                <span className="flex gap-3 text-xs"><button className="text-indigo-600 underline" onClick={() => setEditing(i.id)}>Modifier</button>
                  <button className="text-red-600 underline" onClick={() => { if (window.confirm(`Supprimer la blessure « ${i.injuryType} » ?`)) void run(() => del(`${base}/${i.id}`)) }}>Supprimer</button></span>
              </div>
            )}
          </li>
        ))}
        {(list.data ?? []).length === 0 && <li className="text-stone-500">Aucune blessure.</li>}
      </ul>
    </section>
  )
}

function InjuryForm({ initial, others, onSave, onCancel }: { initial?: Injury; others: CharacterSummary[]; onSave: (b: Record<string, unknown>) => Promise<void>; onCancel: () => void }) {
  const [type, setType] = useState(initial?.injuryType ?? '')
  const [location, setLocation] = useState(initial?.location ?? '')
  const [severity, setSeverity] = useState(initial?.severity ?? '')
  const [date, setDate] = useState<DateValue>(initial?.date ? dateToValue(initial.date) : emptyDate)
  const [healed, setHealed] = useState<DateValue>(initial?.healedDate ? dateToValue(initial.healedDate) : emptyDate)
  const [healer, setHealer] = useState(initial?.healerId ?? '')
  const [consequences, setConsequences] = useState(initial?.consequences ?? '')
  const [treatment, setTreatment] = useState(initial?.treatment ?? '')
  const [permanent, setPermanent] = useState(initial?.permanentEffects ?? '')
  const [status, setStatus] = useState(initial?.validationStatus ?? 'CONFIRME')
  const [comment, setComment] = useState(initial?.comment ?? '')
  const blank = (v: string) => (v.trim() === '' ? null : v.trim())
  return (
    <form className="grid gap-3 rounded-md border border-stone-200 p-3 md:grid-cols-2 dark:border-stone-800" onSubmit={(e) => {
      e.preventDefault()
      void onSave({ injuryType: type, location: blank(location), severity: severity || null, date: valueToDate(date), healedDate: valueToDate(healed), healerId: healer || null,
        consequences: blank(consequences), treatment: blank(treatment), permanentEffects: blank(permanent), status, comment: blank(comment) })
    }}>
      <div><label className="label">Type de blessure *</label><input className="input" value={type} onChange={(e) => setType(e.target.value)} placeholder="Fracture, brûlure…" required /></div>
      <div><label className="label">Localisation</label><input className="input" value={location} onChange={(e) => setLocation(e.target.value)} /></div>
      <div><label className="label">Gravité</label>
        <select className="input" value={severity} onChange={(e) => setSeverity(e.target.value)}><option value="">—</option>{Object.entries(SEVERITY_LABEL).map(([k, v]) => <option key={k} value={k}>{v}</option>)}</select></div>
      <div><label className="label">Soignée par</label>
        <select className="input" value={healer} onChange={(e) => setHealer(e.target.value)}><option value="">—</option>{others.map((c) => <option key={c.id} value={c.id}>{c.displayName}</option>)}</select></div>
      <div className="md:col-span-2"><DateInput label="Année de la blessure" value={date} onChange={setDate} /></div>
      <div className="md:col-span-2"><DateInput label="Année de guérison" value={healed} onChange={setHealed} /></div>
      <div><label className="label">Conséquences</label><input className="input" value={consequences} onChange={(e) => setConsequences(e.target.value)} /></div>
      <div><label className="label">Traitement</label><input className="input" value={treatment} onChange={(e) => setTreatment(e.target.value)} /></div>
      <div><label className="label">Séquelles permanentes</label><input className="input" value={permanent} onChange={(e) => setPermanent(e.target.value)} /></div>
      <div><label className="label">Validation</label><select className="input" value={status} onChange={(e) => setStatus(e.target.value)}>{VALIDATION_STATUSES.map((v) => <option key={v.value} value={v.value}>{v.label}</option>)}</select></div>
      <div className="md:col-span-2"><label className="label">Commentaire</label><input className="input" value={comment} onChange={(e) => setComment(e.target.value)} /></div>
      <div className="flex gap-2 md:col-span-2"><button className="btn">Enregistrer</button><button type="button" className="btn-ghost" onClick={onCancel}>Annuler</button></div>
    </form>
  )
}

function Rescues({ characterId, others, onChange }: { characterId: string; others: CharacterSummary[]; onChange: () => void }) {
  const list = useApi<Rescue[]>(`/api/characters/${characterId}/rescues`)
  const { error, editing, setEditing, run } = useRunner([() => void list.reload()], onChange)
  return (
    <section className="card space-y-3">
      <div className="flex items-baseline justify-between"><h2 className="font-semibold">Sauvetages</h2>
        <button className="btn-ghost" onClick={() => setEditing(editing === 'new' ? null : 'new')}>Ajouter</button></div>
      <p className="text-xs text-stone-500">Un sauvetage se saisit une fois ; il apparaît dans la fiche du sauveteur et dans celle du personnage sauvé.</p>
      {error && <p className="text-sm text-red-600">{error}</p>}
      {editing === 'new' && (
        <RescueForm others={others} onCancel={() => setEditing(null)}
          onSave={(b) => run(() => (b.direction === 'A_SAUVE'
            ? post(`/api/characters/${b.otherId}/rescues`, { ...b.fields, rescuerId: characterId })
            : post(`/api/characters/${characterId}/rescues`, { ...b.fields, rescuerId: b.otherId })))} />
      )}
      <ul className="space-y-2 text-sm">
        {(list.data ?? []).map((r) => (
          <li key={r.id}>
            {editing === r.id ? (
              <RescueForm initial={r} others={others} onCancel={() => setEditing(null)}
                onSave={(b) => run(() => patch(`/api/characters/${characterId}/rescues/${r.id}`, {
                  ...b.fields, rescuerId: b.direction === 'A_SAUVE' ? characterId : b.otherId, rescuedId: b.direction === 'A_SAUVE' ? b.otherId : characterId }))} />
            ) : (
              <div className="flex flex-wrap items-start justify-between gap-2">
                <span>{r.direction === 'SAUVE_PAR' ? 'Sauvé(e) par ' : 'A sauvé '}<Link className="text-indigo-600 underline" to={`/characters/${r.otherId}`}>{r.otherName}</Link>
                  {' '}<span className="text-stone-500">{r.date ? when(r.date) : 'date inconnue'}</span>{r.validationStatus !== 'CONFIRME' && <span className="tag ml-1">{STATUS_LABEL[r.validationStatus]}</span>}
                  {r.danger && <span className="block text-stone-500">Danger : {r.danger}</span>}
                  {r.consequences && <span className="block text-stone-500">Conséquences : {r.consequences}</span>}
                  {r.participants.length > 0 && <span className="block text-stone-500">Avec : {r.participants.map((p) => p.name).join(', ')}</span>}</span>
                <span className="flex gap-3 text-xs"><button className="text-indigo-600 underline" onClick={() => setEditing(r.id)}>Modifier</button>
                  <button className="text-red-600 underline" onClick={() => { if (window.confirm('Supprimer ce sauvetage (il disparaît aussi de l’autre fiche) ?')) void run(() => del(`/api/characters/${characterId}/rescues/${r.id}`)) }}>Supprimer</button></span>
              </div>
            )}
          </li>
        ))}
        {(list.data ?? []).length === 0 && <li className="text-stone-500">Aucun sauvetage.</li>}
      </ul>
    </section>
  )
}

type RescueSubmit = { direction: 'A_SAUVE' | 'SAUVE_PAR'; otherId: string; fields: Record<string, unknown> }

function RescueForm({ initial, others, onSave, onCancel }: { initial?: Rescue; others: CharacterSummary[]; onSave: (b: RescueSubmit) => Promise<void>; onCancel: () => void }) {
  const [direction, setDirection] = useState<'A_SAUVE' | 'SAUVE_PAR'>(initial?.direction ?? 'A_SAUVE')
  const [otherId, setOtherId] = useState(initial?.otherId ?? '')
  const [date, setDate] = useState<DateValue>(initial?.date ? dateToValue(initial.date) : emptyDate)
  const [danger, setDanger] = useState(initial?.danger ?? '')
  const [consequences, setConsequences] = useState(initial?.consequences ?? '')
  const [participants, setParticipants] = useState<string[]>(initial?.participants.map((p) => p.id) ?? [])
  const [status, setStatus] = useState(initial?.validationStatus ?? 'CONFIRME')
  const blank = (v: string) => (v.trim() === '' ? null : v.trim())
  return (
    <form className="grid gap-3 rounded-md border border-stone-200 p-3 md:grid-cols-2 dark:border-stone-800" onSubmit={(e) => {
      e.preventDefault()
      void onSave({ direction, otherId, fields: { date: valueToDate(date), danger: blank(danger), consequences: blank(consequences), status, participantIds: participants.filter((p) => p !== otherId) } })
    }}>
      <div><label className="label">Ce personnage…</label>
        <select className="input" value={direction} onChange={(e) => setDirection(e.target.value as 'A_SAUVE' | 'SAUVE_PAR')}>
          <option value="A_SAUVE">a sauvé</option><option value="SAUVE_PAR">a été sauvé par</option></select></div>
      <div><label className="label">Autre personnage *</label>
        <select className="input" value={otherId} onChange={(e) => setOtherId(e.target.value)} required><option value="">Choisir…</option>{others.map((c) => <option key={c.id} value={c.id}>{c.displayName}</option>)}</select></div>
      <div className="md:col-span-2"><DateInput label="Année du sauvetage" value={date} onChange={setDate} /></div>
      <div><label className="label">Nature du danger</label><input className="input" value={danger} onChange={(e) => setDanger(e.target.value)} /></div>
      <div><label className="label">Conséquences</label><input className="input" value={consequences} onChange={(e) => setConsequences(e.target.value)} /></div>
      <div className="md:col-span-2"><label className="label">Autres participants</label>
        <select multiple className="input h-24" value={participants} onChange={(e) => setParticipants([...e.target.selectedOptions].map((o) => o.value))}>
          {others.filter((c) => c.id !== otherId).map((c) => <option key={c.id} value={c.id}>{c.displayName}</option>)}</select>
        <p className="mt-1 text-xs text-stone-400">Ctrl ou Cmd + clic pour en choisir plusieurs.</p></div>
      <div><label className="label">Validation</label><select className="input" value={status} onChange={(e) => setStatus(e.target.value)}>{VALIDATION_STATUSES.map((v) => <option key={v.value} value={v.value}>{v.label}</option>)}</select></div>
      <div className="flex items-end gap-2"><button className="btn">Enregistrer</button><button type="button" className="btn-ghost" onClick={onCancel}>Annuler</button></div>
    </form>
  )
}
