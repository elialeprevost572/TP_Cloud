import { useState } from 'react'
import { del, patch, post } from '../api'
import { useApi } from '../hooks'
import { STATUS_LABEL, VALIDATION_STATUSES, when, type Holding, type NarrativeDate, type RegistryItem, type RegistryType } from '../types'
import SuggestInput from './SuggestInput'
import DateInput, { dateToValue, emptyDate, valueToDate, type DateValue } from './DateInput'

type DateField = { key: 'from' | 'to' | 'awakened' | 'firstUse'; label: string }
type TextField = { key: 'acquisitionMode' | 'masteryLevel' | 'restrictions' | 'comment'; label: string }
const SECTIONS: { type: RegistryType; title: string; hint: string; dates: DateField[]; texts: TextField[]; status: boolean }[] = [
  { type: 'weapons', title: 'Armes et équipements', hint: 'Une arme peut avoir plusieurs propriétaires successifs. L’acquérir ne modifie jamais les statistiques.', status: true,
    dates: [{ key: 'from', label: 'Acquisition' }, { key: 'to', label: 'Perte' }],
    texts: [{ key: 'acquisitionMode', label: 'Mode d’acquisition' }, { key: 'masteryLevel', label: 'Niveau de maîtrise' }, { key: 'comment', label: 'Commentaire' }] },
  { type: 'powers', title: 'Pouvoirs spéciaux', hint: 'Un même pouvoir peut être partagé par plusieurs personnages.', status: true,
    dates: [{ key: 'from', label: 'Acquisition' }, { key: 'awakened', label: 'Éveil' }, { key: 'to', label: 'Perte' }],
    texts: [{ key: 'masteryLevel', label: 'Niveau de maîtrise' }, { key: 'restrictions', label: 'Restrictions individuelles' }, { key: 'comment', label: 'Commentaire' }] },
  { type: 'techniques', title: 'Techniques secrètes', hint: 'Une technique peut être utilisée par plusieurs personnages (technique combinée).', status: true,
    dates: [{ key: 'from', label: 'Première maîtrise' }, { key: 'firstUse', label: 'Première utilisation' }], texts: [{ key: 'comment', label: 'Commentaire' }] },
  { type: 'specialties', title: 'Spécialités', hint: '', status: false, dates: [], texts: [] },
]

/** Onglet « Équipement et pouvoirs » : ce que le personnage possède ou maîtrise, avec les dates propres à chaque lien. */
export default function HoldingsTab({ characterId, onChange }: { characterId: string; onChange: () => void }) {
  return (
    <div className="grid gap-4 md:grid-cols-2">
      {SECTIONS.map((s) => <Section key={s.type} section={s} characterId={characterId} onChange={onChange} />)}
    </div>
  )
}

function Section({ section: s, characterId, onChange }: { section: (typeof SECTIONS)[number]; characterId: string; onChange: () => void }) {
  const holdings = useApi<Holding[]>(`/api/characters/${characterId}/holdings/${s.type}`)
  const items = useApi<RegistryItem[]>(`/api/characters/registry/${s.type}`)
  const [editing, setEditing] = useState<string | 'new' | null>(null)
  const [error, setError] = useState<string | null>(null)
  const base = `/api/characters/${characterId}/holdings/${s.type}`
  const run = async (fn: () => Promise<unknown>) => {
    setError(null)
    try { await fn(); setEditing(null); void holdings.reload(); void items.reload(); onChange() } catch (e) { setError((e as Error).message) }
  }
  const period = (h: Holding) => s.dates.map((d) => (h[d.key] ? `${d.label.toLowerCase()} : ${when(h[d.key] as NarrativeDate)}` : null)).filter(Boolean).join(' · ')

  return (
    <section className="card space-y-3">
      <div className="flex items-baseline justify-between"><h2 className="font-semibold">{s.title}</h2>
        <button className="btn-ghost" onClick={() => setEditing(editing === 'new' ? null : 'new')}>Ajouter</button></div>
      {s.hint && <p className="text-xs text-stone-500">{s.hint}</p>}
      {error && <p className="text-sm text-red-600">{error}</p>}
      {editing === 'new' && <HoldingForm section={s} items={items.data ?? []} onCancel={() => setEditing(null)} onSave={(b) => run(() => post(base, b))} />}
      <ul className="space-y-2 text-sm">
        {(holdings.data ?? []).map((h) => (
          <li key={h.id}>
            {editing === h.id ? (
              <HoldingForm section={s} items={items.data ?? []} initial={h} onCancel={() => setEditing(null)} onSave={(b) => run(() => patch(`${base}/${h.id}`, b))} />
            ) : (
              <div className="flex flex-wrap items-center justify-between gap-2">
                <span><b>{h.name}</b>{h.masteryLevel ? ` — ${h.masteryLevel}` : ''}{h.acquisitionMode ? ` (${h.acquisitionMode})` : ''}
                  {period(h) ? <span className="text-stone-500"> · {period(h)}</span> : null}
                  {h.validationStatus && h.validationStatus !== 'CONFIRME' && <span className="tag ml-1">{STATUS_LABEL[h.validationStatus]}</span>}
                  {h.restrictions ? <span className="text-stone-500"> · restrictions : {h.restrictions}</span> : null}{h.comment ? ` · ${h.comment}` : ''}</span>
                <span className="flex gap-3 text-xs">
                  {s.dates.length + s.texts.length > 0 && <button className="text-indigo-600 underline" onClick={() => setEditing(h.id)}>Modifier</button>}
                  <button className="text-red-600 underline" onClick={() => { if (window.confirm(`Retirer « ${h.name} » de ce personnage ?`)) void run(() => del(`${base}/${h.id}`)) }}>Retirer</button>
                </span>
              </div>
            )}
          </li>
        ))}
        {(holdings.data ?? []).length === 0 && <li className="text-stone-500">Aucun élément.</li>}
      </ul>
    </section>
  )
}

const NEW_ITEM = '__new__'

function HoldingForm({ section: s, items, initial, onSave, onCancel }: {
  section: (typeof SECTIONS)[number]; items: RegistryItem[]; initial?: Holding; onSave: (body: Record<string, unknown>) => Promise<void>; onCancel: () => void
}) {
  const [itemId, setItemId] = useState(initial?.itemId ?? '')
  const [name, setName] = useState('')
  const [dates, setDates] = useState<Record<string, DateValue>>(Object.fromEntries(s.dates.map((d) => [d.key, initial?.[d.key] ? dateToValue(initial[d.key]) : emptyDate])))
  const [texts, setTexts] = useState<Record<string, string>>(Object.fromEntries(s.texts.map((t) => [t.key, (initial?.[t.key] as string | undefined) ?? ''])))
  const [status, setStatus] = useState(initial?.validationStatus ?? 'CONFIRME')
  const creating = itemId === NEW_ITEM
  return (
    <form className="grid gap-3 rounded-md border border-stone-200 p-3 md:grid-cols-2 dark:border-stone-800" onSubmit={(e) => {
      e.preventDefault()
      const body: Record<string, unknown> = {}
      if (!initial) { if (creating) body.name = name.trim(); else body.itemId = itemId }
      for (const d of s.dates) body[d.key] = valueToDate(dates[d.key])
      for (const t of s.texts) body[t.key] = texts[t.key].trim() || null
      if (s.status) body.status = status
      void onSave(body)
    }}>
      {!initial && (
        <>
          <div><label className="label">Élément du registre *</label>
            <select className="input" value={itemId} onChange={(e) => setItemId(e.target.value)} required>
              <option value="">Choisir…</option>{items.map((i) => <option key={i.id} value={i.id}>{i.name}</option>)}<option value={NEW_ITEM}>+ Nouveau…</option>
            </select></div>
          {creating && <div><label className="label">Nom du nouvel élément *</label><input className="input" value={name} onChange={(e) => setName(e.target.value)} required /></div>}
        </>
      )}
      {s.dates.map((d) => <div key={d.key} className="md:col-span-2"><DateInput label={`${d.label} (année)`} value={dates[d.key]} onChange={(v) => setDates({ ...dates, [d.key]: v })} /></div>)}
      {s.texts.map((t) => {
        const suggest = `holdings-${s.type}.${t.key}`
        const known = ['holdings-weapons.acquisitionMode', 'holdings-weapons.masteryLevel', 'holdings-powers.masteryLevel', 'holdings-powers.restrictions'].includes(suggest)
        return <div key={t.key}><label className="label">{t.label}</label>
          {known ? <SuggestInput suggest={suggest} value={texts[t.key]} onChange={(v) => setTexts({ ...texts, [t.key]: v })} />
            : <input className="input" value={texts[t.key]} onChange={(e) => setTexts({ ...texts, [t.key]: e.target.value })} />}</div>
      })}
      {s.status && <div><label className="label">Validation</label><select className="input" value={status} onChange={(e) => setStatus(e.target.value)}>{VALIDATION_STATUSES.map((v) => <option key={v.value} value={v.value}>{v.label}</option>)}</select></div>}
      <div className="flex gap-2 md:col-span-2"><button className="btn">Enregistrer</button><button type="button" className="btn-ghost" onClick={onCancel}>Annuler</button></div>
    </form>
  )
}
