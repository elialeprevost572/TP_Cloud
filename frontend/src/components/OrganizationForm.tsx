import { useState } from 'react'
import { orgTypeLabel, type Organization } from '../types'
import { setting, useFormConfig } from '../useFormConfig'
import OrgTypeSelect from './OrgTypeSelect'
import DateInput, { dateToValue, emptyDate, valueToDate, type DateValue } from './DateInput'

/** Création et modification d'une organisation : bungalow, faction, armée, équipe, alliance, famille, institution, unité, divinité. */
export default function OrganizationForm({ initial, organizations, onSave, onCancel }: {
  initial?: Organization; organizations: Organization[]; onSave: (body: Record<string, unknown>) => Promise<void>; onCancel: () => void
}) {
  const [name, setName] = useState(initial?.name ?? '')
  const [orgType, setOrgType] = useState(initial?.orgType ?? 'BUNGALOW')
  const [symbol, setSymbol] = useState(initial?.symbol ?? '')
  const [description, setDescription] = useState(initial?.description ?? '')
  const [parent, setParent] = useState(initial?.parentId ?? '')
  const [founded, setFounded] = useState<DateValue>(initial?.founded ? dateToValue(initial.founded) : emptyDate)
  const [dissolved, setDissolved] = useState<DateValue>(initial?.dissolved ? dateToValue(initial.dissolved) : emptyDate)
  const [error, setError] = useState<string | null>(null)
  const { cfg } = useFormConfig('ORGANIZATION', { entityId: initial?.id })
  const f = (key: string, label: string) => setting(cfg, key, label)
  const blank = (v: string) => (v.trim() === '' ? null : v.trim())
  return (
    <form className="card grid gap-3 md:grid-cols-2" onSubmit={async (e) => {
      e.preventDefault()
      setError(null)
      try {
        await onSave({ name, orgType, symbol: blank(symbol), description: blank(description), parentOrgId: parent || null, founded: valueToDate(founded), dissolved: valueToDate(dissolved) })
      } catch (err) { setError((err as Error).message) }
    }}>
      <div><label className="label">{f('name', 'Nom').label} *</label><input className="input" value={name} onChange={(e) => setName(e.target.value)} required /></div>
      <div><label className="label">{f('orgType', 'Type').label}</label>
        <OrgTypeSelect value={orgType} onChange={setOrgType} /></div>
      {!f('symbol', '').hidden && <div><label className="label">{f('symbol', 'Symbole').label}</label><input className="input" value={symbol} onChange={(e) => setSymbol(e.target.value)} placeholder="Caducée, emblème…" /></div>}
      {!f('parentOrgId', '').hidden && <div><label className="label">{f('parentOrgId', 'Organisation parente').label}</label>
        <select className="input" value={parent} onChange={(e) => setParent(e.target.value)}>
          <option value="">—</option>
          {organizations.filter((o) => o.id !== initial?.id).map((o) => <option key={o.id} value={o.id}>{o.name} ({orgTypeLabel(o.orgType)})</option>)}
        </select></div>}
      {!f('description', '').hidden && <div className="md:col-span-2"><label className="label">{f('description', 'Description').label}</label><textarea className="input h-20" value={description} onChange={(e) => setDescription(e.target.value)} /></div>}
      {!f('founded', '').hidden && <div className="md:col-span-2"><DateInput label={f('founded', 'Année de création').label} value={founded} onChange={setFounded} /></div>}
      {!f('dissolved', '').hidden && <div className="md:col-span-2"><DateInput label={f('dissolved', 'Année de dissolution').label} value={dissolved} onChange={setDissolved} /></div>}
      <div className="flex items-center gap-2 md:col-span-2">
        <button className="btn">{initial ? 'Enregistrer' : 'Créer l’organisation'}</button>
        <button type="button" className="btn-ghost" onClick={onCancel}>Annuler</button>
        {error && <span className="text-sm text-red-600">{error}</span>}
      </div>
    </form>
  )
}
