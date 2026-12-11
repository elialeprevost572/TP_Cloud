import { useId, useRef, useState } from 'react'
import { get } from '../api'

/** Champ texte qui propose les valeurs déjà saisies ailleurs (matériau d'une arme, domaine d'un pouvoir…). La saisie reste libre. */
export default function SuggestInput({ suggest, value, onChange, className = 'input', ...rest }: {
  suggest: string; value: string; onChange: (v: string) => void; className?: string
} & Omit<React.InputHTMLAttributes<HTMLInputElement>, 'value' | 'onChange' | 'list'>) {
  const id = useId()
  const [options, setOptions] = useState<string[]>([])
  const loaded = useRef(false)
  const load = () => {
    if (loaded.current) return
    loaded.current = true
    get<string[]>(`/api/characters/suggestions?key=${encodeURIComponent(suggest)}`).then(setOptions).catch(() => { loaded.current = false })
  }
  return (
    <>
      <input {...rest} className={className} list={id} value={value} onFocus={load} onChange={(e) => onChange(e.target.value)} autoComplete="off" />
      <datalist id={id}>{options.map((o) => <option key={o} value={o} />)}</datalist>
    </>
  )
}
