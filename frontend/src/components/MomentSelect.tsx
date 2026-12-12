import { WHOLE_YEAR, useYearMoments } from '../moments'

/**
 * Choix d'un moment pour consulter à une date : « Toute l'année » ou un moment déjà placé dans l'année choisie du tome
 * (valeur = sa place dans cette année). L'ordre étant propre à chaque tome et à chaque année, la liste en dépend.
 */
export default function MomentSelect({ year, bookId, value, onChange, disabled, className = 'input' }: {
  year: string | number; bookId?: string; value: string; onChange: (ordinal: string) => void; disabled?: boolean; className?: string
}) {
  const rows = useYearMoments(year, bookId || undefined)
  return (
    <select className={className} value={value} disabled={disabled} onChange={(e) => onChange(e.target.value)}>
      <option value={WHOLE_YEAR}>Toute l’année</option>
      {rows.map((m) => <option key={m.id} value={m.ordinal}>{m.label}</option>)}
    </select>
  )
}
