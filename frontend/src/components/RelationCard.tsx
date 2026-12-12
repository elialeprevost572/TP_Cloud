import { useState } from 'react'
import { Link } from 'react-router-dom'
import { del, patch, post } from '../api'
import { useApi } from '../hooks'
import { INDICATORS, STATE_LABEL, indicatorText, kindLabel, type Relation, type RelationEvent, type RelationKinds } from '../relations'
import { when, type CharacterSummary } from '../types'
import DateInput, { emptyDate, valueToDate, type DateValue } from './DateInput'

/** Valeurs d'un sens de relation, une par ligne, avec la signification de chaque acronyme. */
export function IndicatorList({ s }: { s?: Relation['latest']['aToB'] }) {
  const rows = s ? INDICATORS.filter(([k]) => s[k] != null) : []
  if (rows.length === 0) return <div className="text-stone-500">{s ? 'aucun indicateur renseigné' : 'non renseigné'}</div>
  return <dl className="grid grid-cols-[auto_1fr] gap-x-3">{rows.map(([k, c, n]) => <div key={k} className="contents"><dt><b>{c}</b> <span className="text-stone-500">{n}</span></dt><dd className="text-right font-semibold">{s?.[k]}</dd></div>)}</dl>
}

/**
 * Une relation en détail : état, sentiments dans chaque sens, historique des relevés datés et événements relationnels.
 * Sert de panneau d'édition dans le graphe des relations.
 */
export default function RelationCard({ relation: r, readonly, onChanged, onDeleted }: { relation: Relation; readonly: boolean; onChanged: () => void; onDeleted?: () => void }) {
  const events = useApi<RelationEvent[]>(`/api/characters/relationships/events?relationshipId=${r.id}`, [r.id])
  const kinds = useApi<RelationKinds>('/api/characters/relationships/kinds')
  const [snap, setSnap] = useState(false)
  const [eventForm, setEventForm] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const reload = () => { void events.reload(); onChanged() }
  const run = async (f: () => Promise<unknown>) => {
    setError(null)
    try { await f(); reload() } catch (e) { setError((e as Error).message) }
  }
  return (
    <article className="card space-y-3 text-sm">
      <header className="space-y-1">
        <h2 className="font-semibold">
          <Link className="text-indigo-600 underline" to={`/characters/${r.characterAId}?tab=bio`}>{r.characterAName}</Link> ↔ <Link className="text-indigo-600 underline" to={`/characters/${r.characterBId}?tab=bio`}>{r.characterBName}</Link>
        </h2>
        <div className="flex flex-wrap items-center gap-1">
          <span className="tag">{kindLabel(r.kind)}</span><span className="tag">{STATE_LABEL[r.state] ?? r.state}</span>
          {r.visibility === 'SECRETE' && <span className="tag bg-amber-100 dark:bg-amber-900">secrète</span>}
          {r.validationStatus !== 'CONFIRME' && <span className="tag">{r.validationStatus.toLowerCase()}</span>}
          <span className="text-xs text-stone-500">{r.from ? `depuis ${when(r.from)}` : ''}{r.to ? ` jusqu’à ${when(r.to)}` : ''}</span>
        </div>
      </header>
      {r.description && <p>{r.description}</p>}
      {error && <p className="text-red-600">{error}</p>}
      <div className="space-y-2">
        <div><span className="label">{r.characterAName} → {r.characterBName}</span><IndicatorList s={r.latest.aToB} /></div>
        <div><span className="label">{r.characterBName} → {r.characterAName}</span><IndicatorList s={r.latest.bToA} /></div>
      </div>
      {!readonly && (
        <div className="flex flex-wrap gap-2">
          <select className="input w-auto" value={r.state} onChange={(e) => void run(() => patch(`/api/characters/relationships/${r.id}`, { state: e.target.value }))}>
            {Object.entries(STATE_LABEL).map(([k, l]) => <option key={k} value={k}>{l}</option>)}</select>
          <button className="btn-ghost" onClick={() => setSnap(!snap)}>Ajouter un relevé</button>
          <button className="btn-ghost" onClick={() => { if (confirm('Supprimer cette relation ?')) void run(async () => { await del(`/api/characters/relationships/${r.id}`); onDeleted?.() }) }}>Supprimer</button>
        </div>
      )}
      {snap && <NewSnapshot relation={r} onDone={() => { setSnap(false); reload() }} />}
      {r.snapshots.length > 0 && (
        <details>
          <summary className="cursor-pointer text-stone-500">Historique ({r.snapshots.length} relevé(s))</summary>
          <ul className="mt-2 space-y-2">
            {r.snapshots.map((s) => {
              const from = s.sourceId === r.characterAId ? r.characterAName : r.characterBName
              const to = s.sourceId === r.characterAId ? r.characterBName : r.characterAName
              return (
                <li key={s.id}>
                  <b>{s.date ? when(s.date) : 'date inconnue'}</b>{s.eventName ? ` (${s.eventName})` : ''} — {from} → {to}
                  <div className="text-xs text-stone-600 dark:text-stone-300">{indicatorText(s)}</div>
                  {s.description && <div className="text-stone-500">{s.description}</div>}
                  {!readonly && <button className="text-xs text-stone-500 underline" onClick={() => void run(() => del(`/api/characters/relationships/snapshots/${s.id}`))}>retirer</button>}
                </li>
              )
            })}
          </ul>
        </details>
      )}
      <section className="space-y-2 border-t border-stone-200 pt-2 dark:border-stone-800">
        <div className="flex items-center justify-between"><h3 className="font-semibold">Événements de cette relation</h3>
          {!readonly && <button className="btn-ghost" onClick={() => setEventForm(!eventForm)}>{eventForm ? 'Fermer' : 'Ajouter'}</button>}</div>
        {eventForm && kinds.data && <NewRelationEvent relation={r} kinds={kinds.data.eventKinds} onDone={() => { setEventForm(false); reload() }} />}
        <ul className="space-y-1">
          {(events.data ?? []).map((e) => (
            <li key={e.id}><b>{e.date ? when(e.date) : 'date inconnue'}</b> <span className="tag">{kindLabel(e.kind)}</span>
              {e.description && <span className="text-stone-500"> — {e.description}</span>}
              {!readonly && <button className="ml-2 text-xs text-stone-500 underline" onClick={() => void run(() => del(`/api/characters/relationships/events/${e.id}`))}>retirer</button>}</li>
          ))}
          {(events.data ?? []).length === 0 && <li className="text-stone-500">Aucun événement.</li>}
        </ul>
      </section>
    </article>
  )
}

/** Création d'une relation depuis la fiche d'un personnage. */
export function NewRelation({ characterId, onDone }: { characterId: string; onDone: () => void }) {
  const kinds = useApi<RelationKinds>('/api/characters/relationships/kinds').data?.relationKinds ?? []
  const people = useApi<CharacterSummary[]>('/api/characters').data ?? []
  const [other, setOther] = useState('')
  const [kind, setKind] = useState('')
  const [custom, setCustom] = useState('')
  const [visibility, setVisibility] = useState('PUBLIQUE')
  const [description, setDescription] = useState('')
  const [from, setFrom] = useState<DateValue>(emptyDate)
  const [error, setError] = useState<string | null>(null)
  const submit = async () => {
    setError(null)
    try {
      await post('/api/characters/relationships', {
        characterAId: characterId, characterBId: other, kind: custom.trim() || kind || kinds[0], visibility, description: description || null, from: valueToDate(from),
      })
      onDone()
    } catch (e) { setError((e as Error).message) }
  }
  return (
    <div className="card grid gap-3 md:grid-cols-2">
      <div><label className="label">Personnage *</label>
        <select className="input" value={other} onChange={(e) => setOther(e.target.value)}>
          <option value="">— choisir —</option>
          {people.filter((p) => p.id !== characterId).map((p) => <option key={p.id} value={p.id}>{p.displayName}</option>)}</select></div>
      <div><label className="label">Type *</label>
        <select className="input" value={kind || kinds[0] || ''} onChange={(e) => setKind(e.target.value)}>{kinds.map((k) => <option key={k} value={k}>{kindLabel(k)}</option>)}</select></div>
      <div><label className="label">Ou un type personnalisé</label><input className="input" value={custom} onChange={(e) => setCustom(e.target.value)} placeholder="Frère d'armes" /></div>
      <div><label className="label">Visibilité</label>
        <select className="input" value={visibility} onChange={(e) => setVisibility(e.target.value)}><option value="PUBLIQUE">Publique</option><option value="SECRETE">Secrète</option></select></div>
      <div className="md:col-span-2"><DateInput value={from} onChange={setFrom} label="Depuis (année)" /></div>
      <div className="md:col-span-2"><label className="label">Description</label><textarea className="input h-16" value={description} onChange={(e) => setDescription(e.target.value)} /></div>
      <div className="flex items-center gap-3 md:col-span-2"><button className="btn" disabled={!other} onClick={submit}>Créer</button>{error && <span className="text-sm text-red-600">{error}</span>}</div>
    </div>
  )
}

function NewSnapshot({ relation, onDone }: { relation: Relation; onDone: () => void }) {
  const [source, setSource] = useState(relation.characterAId)
  const [date, setDate] = useState<DateValue>(emptyDate)
  const [values, setValues] = useState<Record<string, string>>({})
  const [description, setDescription] = useState('')
  const [error, setError] = useState<string | null>(null)
  const submit = async () => {
    setError(null)
    const body: Record<string, unknown> = { sourceId: source, date: valueToDate(date), description: description || null }
    for (const [k] of INDICATORS) body[k] = values[k] === undefined || values[k] === '' ? null : Number(values[k])
    try { await post(`/api/characters/relationships/${relation.id}/snapshots`, body); onDone() } catch (e) { setError((e as Error).message) }
  }
  return (
    <div className="space-y-3 rounded border border-stone-200 p-3 dark:border-stone-800">
      <div><label className="label">Sentiments de</label>
        <select className="input" value={source} onChange={(e) => setSource(e.target.value)}>
          <option value={relation.characterAId}>{relation.characterAName} → {relation.characterBName}</option>
          <option value={relation.characterBId}>{relation.characterBName} → {relation.characterAName}</option></select></div>
      <DateInput value={date} onChange={setDate} />
      <div className="grid grid-cols-[repeat(auto-fill,minmax(8.5rem,1fr))] gap-2">
        {INDICATORS.map(([k, code, name]) => (
          <div key={k}><label className="label" title={name}>{code} <span className="font-normal tracking-normal text-stone-500 normal-case">— {name}</span></label>
            <input className="input" type="number" min={0} max={100} placeholder="?" value={values[k] ?? ''} onChange={(e) => setValues({ ...values, [k]: e.target.value })} /></div>
        ))}
      </div>
      <div><label className="label">Description</label><input className="input" value={description} onChange={(e) => setDescription(e.target.value)} /></div>
      <div className="flex items-center gap-3"><button className="btn" onClick={submit}>Enregistrer le relevé</button>{error && <span className="text-sm text-red-600">{error}</span>}</div>
    </div>
  )
}

function NewRelationEvent({ relation, kinds, onDone }: { relation: Relation; kinds: string[]; onDone: () => void }) {
  const [kind, setKind] = useState(kinds[0] ?? 'REVELATION')
  const [date, setDate] = useState<DateValue>(emptyDate)
  const [description, setDescription] = useState('')
  const [error, setError] = useState<string | null>(null)
  const submit = async () => {
    setError(null)
    try {
      await post('/api/characters/relationships/events', {
        kind, date: valueToDate(date), description: description || null, characterIds: [relation.characterAId, relation.characterBId], relationshipIds: [relation.id],
      })
      onDone()
    } catch (e) { setError((e as Error).message) }
  }
  return (
    <div className="space-y-3 rounded border border-stone-200 p-3 dark:border-stone-800">
      <div><label className="label">Type</label><select className="input" value={kind} onChange={(e) => setKind(e.target.value)}>{kinds.map((k) => <option key={k} value={k}>{kindLabel(k)}</option>)}</select></div>
      <DateInput value={date} onChange={setDate} />
      <div><label className="label">Description</label><input className="input" value={description} onChange={(e) => setDescription(e.target.value)} /></div>
      <div className="flex items-center gap-3"><button className="btn" onClick={submit}>Enregistrer</button>{error && <span className="text-sm text-red-600">{error}</span>}</div>
    </div>
  )
}
