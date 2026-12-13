import { useState } from 'react'
import { Link } from 'react-router-dom'
import { del, patch, post, put } from '../api'
import CustomFieldsForm from '../components/CustomFieldsForm'
import UniversesPanel from '../components/UniversesPanel'
import EditForm from '../components/EditForm'
import { useApi } from '../hooks'
import { setting, useFormConfig } from '../useFormConfig'
import { REGISTRY_ENTITY, REGISTRY_FIELDS } from '../formCatalog'
import { TECHNIQUE_CATEGORY_LABEL, type RegistryItem, type RegistryType } from '../types'

const TABS: { type: RegistryType; label: string; singular: string; newLabel: string }[] = [
  { type: 'weapons', label: 'Armes et objets', singular: 'arme ou objet', newLabel: 'Nouvelle arme ou nouvel objet' }, { type: 'powers', label: 'Pouvoirs', singular: 'pouvoir', newLabel: 'Nouveau pouvoir' },
  { type: 'techniques', label: 'Techniques', singular: 'technique', newLabel: 'Nouvelle technique' }, { type: 'specialties', label: 'Spécialités', singular: 'spécialité', newLabel: 'Nouvelle spécialité' },
]
const FIELDS = REGISTRY_FIELDS
const ENTITY = REGISTRY_ENTITY
type Detail = RegistryItem & {
  holders: { linkId: string; characterId: string; characterName: string }[]
  requiredWeapons?: { id: string; name: string }[]; requiredPowers?: { id: string; name: string }[]
}

/** Registres : armes, pouvoirs, techniques et spécialités existent une seule fois et se rattachent à plusieurs personnages. */
export default function Registry() {
  const [type, setType] = useState<RegistryType>('weapons')
  const [universeId, setUniverseId] = useState('')
  const universes = useApi<{ id: string; name: string }[]>('/api/catalog/universes')
  const list = useApi<RegistryItem[]>(`/api/characters/registry/${type}${universeId ? `?universeId=${universeId}` : ''}`, [type, universeId])
  const [editing, setEditing] = useState<string | 'new' | null>(null)
  const [open, setOpen] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const tab = TABS.find((t) => t.type === type)!
  const base = `/api/characters/registry/${type}`

  // Les sélecteurs oui/non et les nombres arrivent en texte depuis le formulaire : on les remet au bon type
  const body = (c: Record<string, string | number | null>) => {
    const b: Record<string, unknown> = { ...c }
    if ('isUltimate' in c) b.isUltimate = c.isUltimate === 'true'
    return b
  }
  const run = async (fn: () => Promise<unknown>) => {
    setError(null)
    try { await fn(); setEditing(null); void list.reload() } catch (e) { setError((e as Error).message) }
  }
  const initialOf = (it: RegistryItem) => Object.fromEntries(Object.entries(it).map(([k, v]) => [k, typeof v === 'boolean' ? String(v) : (v as string | number | null)]))

  return (
    <div className="space-y-4">
      <header className="flex items-center justify-between">
        <h1 className="text-2xl font-bold">Armes, pouvoirs et techniques</h1>
        <button className="btn" onClick={() => setEditing(editing === 'new' ? null : 'new')}>{tab.newLabel}</button>
      </header>
      <div className="tabs">
        {TABS.map((t) => (
          <button key={t.type} onClick={() => { setType(t.type); setEditing(null); setOpen(null) }}
            className={`-mb-px border-b-2 px-3 py-2 text-sm ${type === t.type ? 'border-indigo-600 font-semibold' : 'border-transparent text-stone-500'}`}>{t.label}</button>
        ))}
      </div>
      <p className="text-sm text-stone-500">Un élément du registre existe une seule fois. Rattachez-le ensuite à des personnages depuis l’onglet « Équipement et pouvoirs » de leur fiche, avec les dates qui conviennent.</p>
      <div className="max-w-xs"><label className="label">Univers</label>
        <select className="input" value={universeId} onChange={(e) => setUniverseId(e.target.value)}><option value="">Tous</option>{(universes.data ?? []).map((u) => <option key={u.id} value={u.id}>{u.name}</option>)}</select></div>
      {(error || list.error) && <p className="text-sm text-red-600">{error ?? list.error}</p>}
      {editing === 'new' && (
        <EditForm key={`new-${type}-${universeId}`} form={{ entity: ENTITY[type], ctx: { universeId: universeId || undefined } }} fields={FIELDS[type]} initial={type === 'techniques' ? { isUltimate: 'false' } : {}} submitLabel="Créer" onCancel={() => setEditing(null)}
          onSave={async (c) => { const r = await post<{ id: string }>(base, body(c)); setEditing(null); void list.reload(); return r?.id }} />
      )}
      <ul className="space-y-2">
        {(list.data ?? []).map((it) => (
          <li key={it.id} className="card space-y-2">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <button className="text-left font-semibold text-indigo-700 underline dark:text-indigo-300" onClick={() => setOpen(open === it.id ? null : it.id)}>{it.name}</button>
              <span className="flex items-center gap-3 text-xs">
                {type === 'techniques' && it.category ? <span className="tag">{TECHNIQUE_CATEGORY_LABEL[String(it.category)] ?? String(it.category)}</span> : null}
                <span className="text-stone-500">{it.usage} rattachement(s)</span>
                <button className="text-indigo-600 underline" onClick={() => setEditing(editing === it.id ? null : it.id)}>Modifier</button>
                <button className="text-red-600 underline" onClick={() => { if (window.confirm(`Supprimer « ${it.name} » du registre ?`)) void run(() => del(`${base}/${it.id}`)) }}>Supprimer</button>
              </span>
            </div>
            {editing === it.id && (
              <EditForm form={{ entity: ENTITY[type], ctx: { entityId: it.id, universeId: universeId || undefined } }} fields={FIELDS[type]} initial={initialOf(it)} onCancel={() => setEditing(null)}
                onSave={async (c) => { await patch(`${base}/${it.id}`, body(c)); setEditing(null); void list.reload() }} />
            )}
            {open === it.id && <DetailPanel type={type} id={it.id} onChanged={() => void list.reload()} />}
          </li>
        ))}
        {list.data && list.data.length === 0 && <li className="text-stone-500">Aucun élément. Créez-en un, ou ajoutez-le directement depuis la fiche d’un personnage.</li>}
      </ul>
    </div>
  )
}

function DetailPanel({ type, id, onChanged }: { type: RegistryType; id: string; onChanged: () => void }) {
  const detail = useApi<Detail>(`/api/characters/registry/${type}/${id}`, [type, id])
  const weapons = useApi<RegistryItem[]>(type === 'techniques' ? '/api/characters/registry/weapons' : null)
  const powers = useApi<RegistryItem[]>(type === 'techniques' ? '/api/characters/registry/powers' : null)
  const { cfg } = useFormConfig(ENTITY[type], { entityId: id })
  const [error, setError] = useState<string | null>(null)
  if (!detail.data) return <p className="text-sm">Chargement…</p>
  const d = detail.data
  const toggle = async (kind: 'weaponIds' | 'powerIds', itemId: string, on: boolean) => {
    setError(null)
    const current = (kind === 'weaponIds' ? d.requiredWeapons : d.requiredPowers) ?? []
    const ids = on ? [...current.map((x) => x.id), itemId] : current.filter((x) => x.id !== itemId).map((x) => x.id)
    try { await put(`/api/characters/registry/techniques/${id}/requirements`, { [kind]: ids }); void detail.reload(); onChanged() } catch (e) { setError((e as Error).message) }
  }
  const details = Object.entries(d).filter(([k, v]) => !['id', 'name', 'usage', 'holders', 'requiredWeapons', 'requiredPowers'].includes(k) && v != null && v !== '' && !setting(cfg, k, k).hidden)
  return (
    <div className="space-y-3 border-t border-stone-200 pt-2 text-sm dark:border-stone-800">
      {details.length > 0 && <dl className="grid grid-cols-[auto_1fr] gap-x-3 gap-y-1">{details.map(([k, v]) => <div key={k} className="contents"><dt className="text-stone-500">{setting(cfg, k, FIELDS[type].find((f) => f.key === k)?.label ?? k).label}</dt><dd className="whitespace-pre-line">{String(v)}</dd></div>)}</dl>}
      <div><b>Personnages concernés :</b>{' '}
        {d.holders.length ? d.holders.map((h, i) => <span key={h.linkId}>{i > 0 ? ', ' : ''}<Link className="text-indigo-600 underline" to={`/characters/${h.characterId}`}>{h.characterName}</Link></span>) : <span className="text-stone-500">aucun</span>}</div>
      {type === 'techniques' && (
        <div className="grid gap-3 md:grid-cols-2">
          <fieldset><legend className="label">Armes exigées</legend>
            {(weapons.data ?? []).map((w) => <label key={w.id} className="flex items-center gap-2"><input type="checkbox" checked={!!d.requiredWeapons?.some((x) => x.id === w.id)} onChange={(e) => void toggle('weaponIds', w.id, e.target.checked)} />{w.name}</label>)}
            {(weapons.data ?? []).length === 0 && <p className="text-stone-500">Aucune arme au registre.</p>}</fieldset>
          <fieldset><legend className="label">Pouvoirs exigés</legend>
            {(powers.data ?? []).map((p) => <label key={p.id} className="flex items-center gap-2"><input type="checkbox" checked={!!d.requiredPowers?.some((x) => x.id === p.id)} onChange={(e) => void toggle('powerIds', p.id, e.target.checked)} />{p.name}</label>)}
            {(powers.data ?? []).length === 0 && <p className="text-stone-500">Aucun pouvoir au registre.</p>}</fieldset>
        </div>
      )}
      <UniversesPanel entity={ENTITY[type]} entityId={id} />
      <CustomFieldsForm entity={ENTITY[type]} entityId={id} onSaved={onChanged} />
      {error && <p className="text-red-600">{error}</p>}
    </div>
  )
}
