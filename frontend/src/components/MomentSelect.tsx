import { WHOLE_YEAR, useYearMoments } from '../moments'

/**
 * Choix d'un moment pour consulter à une date : « Toute l'année » ou un moment déjà placé dans l'année choisie (valeur = sa place dans cette année).
 * L'ordre étant propre à chaque année, la liste dépend de l'année.
 */
export default function MomentSelect({ year, value, onChange, disabled, className = 'input' }: {
  year: string | number; value: string; onChange: (ordinal: string) => void; disabled?: boolean; className?: string
}) {
  const rows = useYearMoments(year)
  return (
    <select className={className} value={value} disabled={disabled} onChange={(e) => onChange(e.target.value)}>
      <option value={WHOLE_YEAR}>Toute l’année</option>
      {rows.map((m) => <option key={m.id} value={m.ordinal}>{m.label}</option>)}
    </select>
  )
}
