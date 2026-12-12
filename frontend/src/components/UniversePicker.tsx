import type { Universe } from '../types'

/** Univers choisis (cases cochées) ; sans choix : déduit automatiquement (AUTO) ou « n'appartient à aucun univers » (NONE). */
export type UniverseChoice = { ids: string[]; mode: 'AUTO' | 'NONE' }
export const noUniverseChoice: UniverseChoice = { ids: [], mode: 'AUTO' }

export default function UniversePicker({ universes, value, onChange, effective, autoHint }: {
  universes: Universe[]; value: UniverseChoice; onChange: (v: UniverseChoice) => void
  /** Univers actuellement retenus (choisis ou déduits), pour l'information de l'utilisateur. */
  effective?: string[]; autoHint?: string
}) {
  const names = (ids: string[]) => ids.map((id) => universes.find((u) => u.id === id)?.name ?? '?').join(', ')
  const toggle = (id: string) => onChange({ mode: 'AUTO', ids: value.ids.includes(id) ? value.ids.filter((x) => x !== id) : [...value.ids, id] })
  return (
    <fieldset className="space-y-2">
      <legend className="label">Univers</legend>
      <div className="flex flex-wrap gap-x-4 gap-y-1">
        {universes.map((u) => (
          <label key={u.id} className="flex items-center gap-1.5 text-sm"><input type="checkbox" checked={value.ids.includes(u.id)} onChange={() => toggle(u.id)} />{u.name}</label>
        ))}
        {universes.length === 0 && <span className="text-sm text-stone-500">Aucun univers créé pour l’instant.</span>}
      </div>
      {value.ids.length === 0 && (
        <div className="flex flex-wrap gap-4 text-sm">
          <label className="flex items-center gap-1.5"><input type="radio" checked={value.mode === 'AUTO'} onChange={() => onChange({ ids: [], mode: 'AUTO' })} />Déduit automatiquement{autoHint ? ` (${autoHint})` : ''}</label>
          <label className="flex items-center gap-1.5"><input type="radio" checked={value.mode === 'NONE'} onChange={() => onChange({ ids: [], mode: 'NONE' })} />N’appartient à aucun univers</label>
        </div>
      )}
      {effective && <p className="text-xs text-stone-500">Univers actuels : {effective.length ? names(effective) : 'aucun'}{value.ids.length === 0 && value.mode === 'AUTO' && effective.length ? ' (déduits)' : ''}</p>}
    </fieldset>
  )
}
