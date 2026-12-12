import { useEffect, useState } from 'react'
import { put } from '../api'
import { useApi } from '../hooks'
import type { Universe } from '../types'
import UniversePicker, { noUniverseChoice, type UniverseChoice } from './UniversePicker'

type Info = { mode: 'AUTO' | 'NONE'; explicit: string[]; derived: string[]; effective: string[]; structureAvailable: boolean }

/**
 * Univers d'un personnage, d'une organisation, d'une arme, d'un pouvoir… Sans choix, ils sont déduits des livres où l'élément apparaît
 * (et, pour une arme ou une organisation, de la période où un personnage la possède ou en fait partie). Les choix de l'utilisateur
 * l'emportent toujours, y compris « n'appartient à aucun univers ».
 */
export default function UniversesPanel({ entity, entityId, onSaved }: { entity: string; entityId: string; onSaved?: () => void }) {
  const info = useApi<Info>(`/api/characters/universes/of?entity=${entity}&entityId=${entityId}`, [entity, entityId])
  const universes = useApi<Universe[]>('/api/catalog/universes')
  const [choice, setChoice] = useState<UniverseChoice>(noUniverseChoice)
  const [open, setOpen] = useState(false)
  const [error, setError] = useState<string | null>(null)
  useEffect(() => { if (info.data) setChoice({ ids: info.data.explicit, mode: info.data.mode }) }, [info.data])
  const all = universes.data ?? []
  const name = (id: string) => all.find((u) => u.id === id)?.name ?? '?'
  if (!info.data) return null
  const d = info.data
  const chosen = d.explicit.length > 0 || d.mode === 'NONE'
  const save = async () => {
    setError(null)
    try {
      await put('/api/characters/universes/of', { entity, entityId, universeIds: choice.ids, mode: choice.mode })
      setOpen(false)
      await info.reload()
      onSaved?.()
    } catch (e) {
      setError((e as Error).message)
    }
  }
  return (
    <section className="card space-y-2">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h3 className="font-semibold">Univers</h3>
        <button className="text-xs text-indigo-600 underline" onClick={() => setOpen(!open)}>{open ? 'Fermer' : 'Modifier'}</button>
      </div>
      <div className="flex flex-wrap items-center gap-1 text-sm">
        {d.effective.map((id) => <span key={id} className="tag">{name(id)}</span>)}
        {d.effective.length === 0 && <span className="text-stone-500">{d.mode === 'NONE' ? 'N’appartient à aucun univers (choix)' : 'Aucun univers déduit'}</span>}
        {d.effective.length > 0 && <span className="text-xs text-stone-500">{chosen ? 'choisi' : 'déduit des livres'}</span>}
      </div>
      {!d.structureAvailable && <p className="text-xs text-amber-700">Le service des livres ne répond pas : la déduction est indisponible pour l’instant.</p>}
      {open && (
        <div className="space-y-3 rounded-md border border-stone-200 p-3 dark:border-stone-800">
          <UniversePicker universes={all} value={choice} onChange={setChoice} effective={d.effective} autoHint={d.derived.length ? d.derived.map(name).join(', ') : 'aucun pour l’instant'} />
          <div className="flex items-center gap-3"><button className="btn" onClick={() => void save()}>Enregistrer</button>{error && <span className="text-sm text-red-600">{error}</span>}</div>
        </div>
      )}
    </section>
  )
}
