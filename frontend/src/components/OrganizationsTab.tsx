import { useState } from 'react'
import { Link } from 'react-router-dom'
import { del, patch, post } from '../api'
import { useApi } from '../hooks'
import { ORG_TYPE_LABEL, STATUS_LABEL, VALIDATION_STATUSES, when, type Command, type Membership, type Organization } from '../types'
import DateInput, { dateToValue, emptyDate, valueToDate, type DateValue } from './DateInput'

const NEW_ORG = '__new__'

/** Onglet « Organisations » : appartenances (bungalows, factions…) et fonctions de commandement, toutes datées. */
export default function OrganizationsTab({ characterId, onChange }: { characterId: string; onChange: () => void }) {
  const memberships = useApi<Membership[]>(`/api/characters/${characterId}/memberships?kind=AFFILIATION`)
  const commands = useApi<Command[]>(`/api/characters/${characterId}/commands`)
  const orgs = useApi<Organization[]>('/api/characters/organizations')
  const [editing, setEditing] = useState<string | null>(null) // « m:new », « m:<id> », « c:new », « c:<id> »
  const [error, setError] = useState<string | null>(null)
  const run = async (fn: () => Promise<unknown>) => {
    setError(null)
    try { await fn(); setEditing(null); void memberships.reload(); void commands.reload(); void orgs.reload(); onChange() } catch (e) { setError((e as Error).message) }
  }
  const period = (f?: Membership['from'], t?: Membership['to']) => `${f ? when(f) : 'début inconnu'} → ${t ? when(t) : 'aujourd’hui'}`
  const base = `/api/characters/${characterId}`

  return (
    <div className="grid gap-4 md:grid-cols-2">
      {error && <p className="rounded-md border border-red-300 bg-red-50 p-2 text-sm text-red-700 md:col-span-2 dark:border-red-900 dark:bg-red-950 dark:text-red-300">{error}</p>}

      <section className="card space-y-3">
        <div className="flex items-baseline justify-between"><h2 className="font-semibold">Appartenances</h2>
          <button className="btn-ghost" onClick={() => setEditing(editing === 'm:new' ? null : 'm:new')}>Ajouter</button></div>
        <p className="text-xs text-stone-500">Un personnage peut appartenir à plusieurs organisations, successivement ou en même temps. <Link className="underline" to="/organizations">Gérer les organisations</Link></p>
        {editing === 'm:new' && <PeriodForm kind="membership" orgs={orgs.data ?? []} onCancel={() => setEditing(null)} onSave={(b) => run(() => post(`${base}/memberships`, b))} />}
        <ul className="space-y-2 text-sm">
          {(memberships.data ?? []).map((m) => (
            <li key={m.id}>
              {editing === `m:${m.id}` ? (
                <PeriodForm kind="membership" orgs={orgs.data ?? []} initial={{ organizationId: m.organizationId, role: m.role, from: m.from, to: m.to, status: m.validationStatus, comment: m.comment }}
                  onCancel={() => setEditing(null)} onSave={(b) => run(() => patch(`${base}/memberships/${m.id}`, b))} />
              ) : (
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <span><Link className="text-indigo-600 underline" to={`/organizations/${m.organizationId}`}>{m.organization}</Link>
                    {' '}<span className="tag">{ORG_TYPE_LABEL[m.orgType] ?? m.orgType}</span>{m.role ? ` — ${m.role}` : ''} <span className="text-stone-500">{period(m.from, m.to)}</span>
                    {m.validationStatus !== 'CONFIRME' && <span className="tag ml-1">{STATUS_LABEL[m.validationStatus]}</span>}{m.comment ? ` · ${m.comment}` : ''}</span>
                  <span className="flex gap-3 text-xs"><button className="text-indigo-600 underline" onClick={() => setEditing(`m:${m.id}`)}>Modifier</button>
                    <button className="text-red-600 underline" onClick={() => { if (window.confirm(`Retirer l’appartenance à « ${m.organization} » ?`)) void run(() => del(`${base}/memberships/${m.id}`)) }}>Retirer</button></span>
                </div>
              )}
            </li>
          ))}
          {(memberships.data ?? []).length === 0 && <li className="text-stone-500">Aucune appartenance.</li>}
        </ul>
      </section>

      <section className="card space-y-3">
        <div className="flex items-baseline justify-between"><h2 className="font-semibold">Commandement et responsabilités</h2>
          <button className="btn-ghost" onClick={() => setEditing(editing === 'c:new' ? null : 'c:new')}>Ajouter</button></div>
        <p className="text-xs text-stone-500">Plusieurs chefs simultanés sont possibles pour une même organisation.</p>
        {editing === 'c:new' && <PeriodForm kind="command" orgs={orgs.data ?? []} onCancel={() => setEditing(null)} onSave={(b) => run(() => post(`${base}/commands`, b))} />}
        <ul className="space-y-2 text-sm">
          {(commands.data ?? []).map((c) => (
            <li key={c.id}>
              {editing === `c:${c.id}` ? (
                <PeriodForm kind="command" orgs={orgs.data ?? []} initial={{ organizationId: c.organizationId, function: c.function, from: c.from, to: c.to, status: c.validationStatus, comment: c.comment }}
                  onCancel={() => setEditing(null)} onSave={(b) => run(() => patch(`${base}/commands/${c.id}`, b))} />
              ) : (
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <span><b>{c.function}</b>{c.organization ? <> — <Link className="text-indigo-600 underline" to={`/organizations/${c.organizationId}`}>{c.organization}</Link></> : ''} <span className="text-stone-500">{period(c.from, c.to)}</span>
                    {c.validationStatus !== 'CONFIRME' && <span className="tag ml-1">{STATUS_LABEL[c.validationStatus]}</span>}{c.comment ? ` · ${c.comment}` : ''}</span>
                  <span className="flex gap-3 text-xs"><button className="text-indigo-600 underline" onClick={() => setEditing(`c:${c.id}`)}>Modifier</button>
                    <button className="text-red-600 underline" onClick={() => { if (window.confirm(`Retirer « ${c.function} » ?`)) void run(() => del(`${base}/commands/${c.id}`)) }}>Retirer</button></span>
                </div>
              )}
            </li>
          ))}
          {(commands.data ?? []).length === 0 && <li className="text-stone-500">Aucune fonction de commandement.</li>}
        </ul>
      </section>
    </div>
  )
}

type Initial = { organizationId?: string; role?: string; function?: string; from?: Membership['from']; to?: Membership['to']; status?: string; comment?: string }

function PeriodForm({ kind, orgs, initial, onSave, onCancel }: {
  kind: 'membership' | 'command'; orgs: Organization[]; initial?: Initial; onSave: (body: Record<string, unknown>) => Promise<void>; onCancel: () => void
}) {
  const [orgId, setOrgId] = useState(initial?.organizationId ?? '')
  const [newName, setNewName] = useState('')
  const [newType, setNewType] = useState('BUNGALOW')
  const [text, setText] = useState((kind === 'membership' ? initial?.role : initial?.function) ?? '')
  const [from, setFrom] = useState<DateValue>(initial?.from ? dateToValue(initial.from) : emptyDate)
  const [to, setTo] = useState<DateValue>(initial?.to ? dateToValue(initial.to) : emptyDate)
  const [status, setStatus] = useState(initial?.status ?? 'CONFIRME')
  const [comment, setComment] = useState(initial?.comment ?? '')
  const creating = orgId === NEW_ORG
  const blank = (v: string) => (v.trim() === '' ? null : v.trim())

  return (
    <form className="grid gap-3 rounded-md border border-stone-200 p-3 md:grid-cols-2 dark:border-stone-800" onSubmit={(e) => {
      e.preventDefault()
      const org: Record<string, unknown> = creating ? { organization: newName.trim(), orgType: newType } : { organizationId: orgId || null }
      const body: Record<string, unknown> = { ...org, from: valueToDate(from), to: valueToDate(to), status, comment: blank(comment) }
      if (kind === 'membership') body.role = blank(text)
      else body.function = text.trim()
      void onSave(body)
    }}>
      <div><label className="label">Organisation{kind === 'membership' ? ' *' : ''}</label>
        <select className="input" value={orgId} onChange={(e) => setOrgId(e.target.value)} required={kind === 'membership'}>
          <option value="">{kind === 'membership' ? 'Choisir…' : 'Aucune (fonction seule)'}</option>
          {orgs.map((o) => <option key={o.id} value={o.id}>{o.name} ({ORG_TYPE_LABEL[o.orgType] ?? o.orgType})</option>)}
          <option value={NEW_ORG}>+ Nouvelle organisation…</option>
        </select></div>
      <div><label className="label">{kind === 'membership' ? 'Rôle' : 'Fonction *'}</label>
        <input className="input" value={text} onChange={(e) => setText(e.target.value)} required={kind === 'command'} placeholder={kind === 'membership' ? 'membre, conseiller…' : 'Chef de bungalow'} /></div>
      {creating && (
        <>
          <div><label className="label">Nom de la nouvelle organisation *</label><input className="input" value={newName} onChange={(e) => setNewName(e.target.value)} required /></div>
          <div><label className="label">Type</label><select className="input" value={newType} onChange={(e) => setNewType(e.target.value)}>{Object.entries(ORG_TYPE_LABEL).map(([k, v]) => <option key={k} value={k}>{v}</option>)}</select></div>
        </>
      )}
      <div className="md:col-span-2"><DateInput label="Depuis (année)" value={from} onChange={setFrom} /></div>
      <div className="md:col-span-2"><DateInput label="Jusqu’à (année)" value={to} onChange={setTo} /></div>
      <div><label className="label">Validation</label><select className="input" value={status} onChange={(e) => setStatus(e.target.value)}>{VALIDATION_STATUSES.map((v) => <option key={v.value} value={v.value}>{v.label}</option>)}</select></div>
      <div><label className="label">Commentaire</label><input className="input" value={comment} onChange={(e) => setComment(e.target.value)} /></div>
      <div className="flex gap-2 md:col-span-2"><button className="btn">Enregistrer</button><button type="button" className="btn-ghost" onClick={onCancel}>Annuler</button></div>
    </form>
  )
}
