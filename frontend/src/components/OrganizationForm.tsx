import { useState } from 'react'
import { ORG_TYPE_LABEL, type Organization } from '../types'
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
  const blank = (v: string) => (v.trim() === '' ? null : v.trim())
  return (
    <form className="card grid gap-3 md:grid-cols-2" onSubmit={async (e) => {
      e.preventDefault()
      setError(null)
      try {
        await onSave({ name, orgType, symbol: blank(symbol), description: blank(description), parentOrgId: parent || null, founded: valueToDate(founded), dissolved: valueToDate(dissolved) })
      } catch (err) { setError((err as Error).message) }
    }}>
      <div><label className="label">Nom *</label><input className="input" value={name} onChange={(e) => setName(e.target.value)} required /></div>
      <div><label className="label">Type</label>
        <select className="input" value={orgType} onChange={(e) => setOrgType(e.target.value)}>{Object.entries(ORG_TYPE_LABEL).map(([k, v]) => <option key={k} value={k}>{v}</option>)}</select></div>
      <div><label className="label">Symbole</label><input className="input" value={symbol} onChange={(e) => setSymbol(e.target.value)} placeholder="Caducée, emblème…" /></div>
      <div><label className="label">Organisation parente</label>
        <select className="input" value={parent} onChange={(e) => setParent(e.target.value)}>
          <option value="">—</option>
          {organizations.filter((o) => o.id !== initial?.id).map((o) => <option key={o.id} value={o.id}>{o.name} ({ORG_TYPE_LABEL[o.orgType] ?? o.orgType})</option>)}
        </select></div>
      <div className="md:col-span-2"><label className="label">Description</label><textarea className="input h-20" value={description} onChange={(e) => setDescription(e.target.value)} /></div>
      <div className="md:col-span-2"><DateInput label="Année de création" value={founded} onChange={setFounded} /></div>
      <div className="md:col-span-2"><DateInput label="Année de dissolution" value={dissolved} onChange={setDissolved} /></div>
      <div className="flex items-center gap-2 md:col-span-2">
        <button className="btn">{initial ? 'Enregistrer' : 'Créer l’organisation'}</button>
        <button type="button" className="btn-ghost" onClick={onCancel}>Annuler</button>
        {error && <span className="text-sm text-red-600">{error}</span>}
      </div>
    </form>
  )
}
