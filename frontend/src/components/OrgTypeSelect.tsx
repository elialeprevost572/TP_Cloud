import { useState } from 'react'
import { useApi } from '../hooks'
import { orgTypeLabel } from '../types'

const NEW_TYPE = '__new__'

/** Choix du type d'organisation : types proposés d'office, types déjà utilisés, ou un nouveau type libre (reproposé ensuite). */
export default function OrgTypeSelect({ value, onChange }: { value: string; onChange: (v: string) => void }) {
  const types = useApi<string[]>('/api/characters/organizations/types')
  const [added, setAdded] = useState<string[]>([])
  const all = [...new Set([...(types.data ?? []), ...added, value])]
  return (
    <select className="input" value={value} onChange={(e) => {
      if (e.target.value !== NEW_TYPE) { onChange(e.target.value); return }
      const n = window.prompt('Nom du nouveau type d’organisation (Guilde des marchands, Secte…)')?.trim()
      if (n) { setAdded((a) => [...a, n]); onChange(n) }
    }}>
      {all.map((t) => <option key={t} value={t}>{orgTypeLabel(t)}</option>)}
      <option value={NEW_TYPE}>+ Nouveau type…</option>
    </select>
  )
}
