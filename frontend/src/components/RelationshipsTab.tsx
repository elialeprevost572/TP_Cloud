import { useState } from 'react'
import { Link } from 'react-router-dom'
import { del, patch, post } from '../api'
import { useApi } from '../hooks'
import { INDICATORS, STATE_LABEL, indicatorText, kindLabel, type Relation, type RelationEvent, type RelationKinds } from '../relations'
import { when, type CharacterSummary } from '../types'
import DateInput, { emptyDate, valueToDate, type DateValue } from './DateInput'

/** Onglet « Relations » d'un personnage : relations communes, relevés dirigés dans chaque sens, événements relationnels. */
export default function RelationshipsTab({ characterId, query, readonly, onChange }: { characterId: string; query: string; readonly: boolean; onChange: () => void }) {
  const q = query ? `${query}&characterId=${characterId}` : `?characterId=${characterId}`
  const rels = useApi<Relation[]>(`/api/characters/relationships${q}`, [q])
  const events = useApi<RelationEvent[]>(`/api/characters/relationships/events${q}`, [q])
  const kinds = useApi<RelationKinds>('/api/characters/relationships/kinds')
  const people = useApi<CharacterSummary[]>('/api/characters')
  const [error, setError] = useState<string | null>(null)
  const [adding, setAdding] = useState(false)
  const [snapFor, setSnapFor] = useState<string | null>(null)
  const [eventForm, setEventForm] = useState(false)
  const reload = () => { void rels.reload(); void events.reload(); onChange() }
  const run = async (f: () => Promise<unknown>) => {
    setError(null)
    try { await f(); reload() } catch (e) { setError((e as Error).message) }
  }
  if (rels.error) return <p className="text-red-600">{rels.error}</p>

  return (
    <div className="space-y-4">
      {error && <p className="text-sm text-red-600">{error}</p>}
      <div className="flex items-center justify-between">
        <p className="text-sm text-stone-500">Chaque relation n'existe qu'une fois ; les sentiments de chacun envers l'autre sont des relevés séparés. Un indicateur vide est « inconnu », pas zéro.</p>
        {!readonly && <button className="btn" onClick={() => setAdding(!adding)}>{adding ? 'Fermer' : 'Nouvelle relation'}</button>}
      </div>
      {adding && kinds.data && people.data && (
        <NewRelation characterId={characterId} kinds={kinds.data.relationKinds} people={people.data} onDone={() => { setAdding(false); reload() }} />
      )}
      {(rels.data ?? []).length === 0 && <p className="card text-sm text-stone-500">Aucune relation connue{query ? ' à cette date' : ''}.</p>}
      {(rels.data ?? []).map((r) => {
        const otherId = r.characterAId === characterId ? r.characterBId : r.characterAId
        const otherName = r.characterAId === characterId ? r.characterBName : r.characterAName
        const mine = r.characterAId === characterId ? r.latest.aToB : r.latest.bToA
        const theirs = r.characterAId === characterId ? r.latest.bToA : r.latest.aToB
        return (
          <article key={r.id} className="card space-y-2">
            <header className="flex flex-wrap items-center justify-between gap-2">
              <div>
                <Link className="font-semibold text-indigo-600 underline" to={`/characters/${otherId}?tab=relations`}>{otherName}</Link>{' '}
                <span className="tag">{kindLabel(r.kind)}</span> <span className="tag">{STATE_LABEL[r.state] ?? r.state}</span>
                {r.visibility === 'SECRETE' && <span className="tag bg-amber-100 dark:bg-amber-900">secrète</span>}
                {r.validationStatus !== 'CONFIRME' && <span className="tag">{r.validationStatus.toLowerCase()}</span>}
                <span className="text-xs text-stone-500"> {r.from ? `depuis ${when(r.from)}` : ''}{r.to ? ` jusqu’à ${when(r.to)}` : ''}</span>
              </div>
              {!readonly && (
                <div className="flex gap-2">
                  <select className="input w-36" value={r.state} onChange={(e) => void run(() => patch(`/api/characters/relationships/${r.id}`, { state: e.target.value }))}>
                    {Object.entries(STATE_LABEL).map(([k, l]) => <option key={k} value={k}>{l}</option>)}</select>
                  <button className="btn-ghost" onClick={() => setSnapFor(snapFor === r.id ? null : r.id)}>Ajouter un relevé</button>
                  <button className="btn-ghost" onClick={() => { if (confirm(`Supprimer la relation avec ${otherName} ?`)) void run(() => del(`/api/characters/relationships/${r.id}`)) }}>Supprimer</button>
                </div>
              )}
            </header>
            {r.description && <p className="text-sm">{r.description}</p>}
            <div className="grid gap-2 text-sm md:grid-cols-2">
              <div><span className="label">Lui/elle → {otherName}</span><div>{indicatorText(mine)}</div></div>
              <div><span className="label">{otherName} → lui/elle</span><div>{indicatorText(theirs)}</div></div>
            </div>
            {snapFor === r.id && <NewSnapshot relation={r} onDone={() => { setSnapFor(null); reload() }} />}
            {r.snapshots.length > 0 && (
              <details>
                <summary className="cursor-pointer text-sm text-stone-500">Historique ({r.snapshots.length} relevé(s))</summary>
                <ul className="mt-2 space-y-1 text-sm">
                  {r.snapshots.map((s) => {
                    const from = s.sourceId === r.characterAId ? r.characterAName : r.characterBName
                    const to = s.sourceId === r.characterAId ? r.characterBName : r.characterAName
                    return (
                      <li key={s.id}>
                        <b>{s.date ? when(s.date) : 'date inconnue'}</b>{s.eventName ? ` (${s.eventName})` : ''} — {from} → {to} : {indicatorText(s)}
                        {s.description && <span className="block text-stone-500">{s.description}</span>}
                        {!readonly && <button className="ml-2 text-xs text-stone-500 underline" onClick={() => void run(() => del(`/api/characters/relationships/snapshots/${s.id}`))}>retirer</button>}
                      </li>
                    )
                  })}
                </ul>
              </details>
            )}
          </article>
        )
      })}

      <section className="card space-y-2">
        <div className="flex items-center justify-between">
          <h3 className="font-semibold">Événements relationnels</h3>
          {!readonly && <button className="btn-ghost" onClick={() => setEventForm(!eventForm)}>{eventForm ? 'Fermer' : 'Ajouter'}</button>}
        </div>
        {eventForm && kinds.data && people.data && (
          <NewEvent characterId={characterId} kinds={kinds.data.eventKinds} people={people.data} relations={rels.data ?? []} onDone={() => { setEventForm(false); reload() }} />
        )}
        <ul className="space-y-1 text-sm">
          {(events.data ?? []).map((e) => (
            <li key={e.id}>
              <b>{e.date ? when(e.date) : 'date inconnue'}</b> <span className="tag">{kindLabel(e.kind)}</span> {e.characters.map((c) => c.name).join(', ')}
              {e.description && <span className="text-stone-500"> — {e.description}</span>}
              {!readonly && <button className="ml-2 text-xs text-stone-500 underline" onClick={() => void run(() => del(`/api/characters/relationships/events/${e.id}`))}>retirer</button>}
            </li>
          ))}
          {(events.data ?? []).length === 0 && <li className="text-stone-500">Aucun événement.</li>}
        </ul>
      </section>
    </div>
  )
}

function NewRelation({ characterId, kinds, people, onDone }: { characterId: string; kinds: string[]; people: CharacterSummary[]; onDone: () => void }) {
  const [other, setOther] = useState('')
  const [kind, setKind] = useState(kinds[0] ?? 'AMITIE')
  const [custom, setCustom] = useState('')
  const [visibility, setVisibility] = useState('PUBLIQUE')
  const [description, setDescription] = useState('')
  const [from, setFrom] = useState<DateValue>(emptyDate)
  const [error, setError] = useState<string | null>(null)
  const submit = async () => {
    setError(null)
    try {
      await post('/api/characters/relationships', {
        characterAId: characterId, characterBId: other, kind: custom.trim() || kind, visibility, description: description || null, from: valueToDate(from),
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
        <select className="input" value={kind} onChange={(e) => setKind(e.target.value)}>{kinds.map((k) => <option key={k} value={k}>{kindLabel(k)}</option>)}</select></div>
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
      <div className="grid gap-3 md:grid-cols-2">
        <div><label className="label">Sentiments de</label>
          <select className="input" value={source} onChange={(e) => setSource(e.target.value)}>
            <option value={relation.characterAId}>{relation.characterAName} → {relation.characterBName}</option>
            <option value={relation.characterBId}>{relation.characterBName} → {relation.characterAName}</option></select></div>
        <DateInput value={date} onChange={setDate} />
      </div>
      <div className="grid grid-cols-4 gap-2">
        {INDICATORS.map(([k, code, name]) => (
          <div key={k}><label className="label" title={name}>{code}</label>
            <input className="input" type="number" min={0} max={100} placeholder="?" value={values[k] ?? ''} onChange={(e) => setValues({ ...values, [k]: e.target.value })} /></div>
        ))}
      </div>
      <div><label className="label">Description</label><input className="input" value={description} onChange={(e) => setDescription(e.target.value)} /></div>
      <div className="flex items-center gap-3"><button className="btn" onClick={submit}>Enregistrer le relevé</button>{error && <span className="text-sm text-red-600">{error}</span>}</div>
    </div>
  )
}

function NewEvent({ characterId, kinds, people, relations, onDone }: {
  characterId: string; kinds: string[]; people: CharacterSummary[]; relations: Relation[]; onDone: () => void
}) {
  const [kind, setKind] = useState(kinds[0] ?? 'REVELATION')
  const [date, setDate] = useState<DateValue>(emptyDate)
  const [description, setDescription] = useState('')
  const [others, setOthers] = useState<string[]>([])
  const [error, setError] = useState<string | null>(null)
  const submit = async () => {
    setError(null)
    try {
      await post('/api/characters/relationships/events', {
        kind, date: valueToDate(date), description: description || null, characterIds: [characterId, ...others],
        relationshipIds: relations.filter((r) => others.includes(r.characterAId) || others.includes(r.characterBId)).map((r) => r.id),
      })
      onDone()
    } catch (e) { setError((e as Error).message) }
  }
  return (
    <div className="space-y-3 rounded border border-stone-200 p-3 dark:border-stone-800">
      <div className="grid gap-3 md:grid-cols-2">
        <div><label className="label">Type</label><select className="input" value={kind} onChange={(e) => setKind(e.target.value)}>{kinds.map((k) => <option key={k} value={k}>{kindLabel(k)}</option>)}</select></div>
        <DateInput value={date} onChange={setDate} />
      </div>
      <div><label className="label">Autres personnages concernés</label>
        <select className="input h-28" multiple value={others} onChange={(e) => setOthers([...e.target.selectedOptions].map((o) => o.value))}>
          {people.filter((p) => p.id !== characterId).map((p) => <option key={p.id} value={p.id}>{p.displayName}</option>)}</select></div>
      <div><label className="label">Description</label><input className="input" value={description} onChange={(e) => setDescription(e.target.value)} /></div>
      <div className="flex items-center gap-3"><button className="btn" onClick={submit}>Enregistrer</button>{error && <span className="text-sm text-red-600">{error}</span>}</div>
    </div>
  )
}
