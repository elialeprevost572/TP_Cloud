export type NameKind = 'PRENOM' | 'DEUXIEME_PRENOM' | 'NOM'
export type NameRow = { kind: NameKind; value: string }

const KIND_LABEL: Record<NameKind, string> = { PRENOM: 'Prénom', DEUXIEME_PRENOM: 'Deuxième prénom', NOM: 'Nom' }

/** Nom affiché : premier prénom, premier deuxième prénom, premier nom (même règle que le service). */
export function displayOf(rows: NameRow[]): string {
  const first = (k: NameKind) => rows.find((r) => r.kind === k && r.value.trim())?.value.trim()
  return [first('PRENOM'), first('DEUXIEME_PRENOM'), first('NOM')].filter(Boolean).join(' ')
}

/** Liste de noms : plusieurs prénoms et plusieurs noms sont possibles ; chacun devient un alias de recherche et de détection. */
export default function NamesEditor({ rows, onChange }: { rows: NameRow[]; onChange: (rows: NameRow[]) => void }) {
  const set = (i: number, patch: Partial<NameRow>) => onChange(rows.map((r, j) => (j === i ? { ...r, ...patch } : r)))
  return (
    <div className="space-y-2">
      {rows.map((r, i) => (
        <div key={i} className="flex gap-2">
          <select className="input w-44" value={r.kind} onChange={(e) => set(i, { kind: e.target.value as NameKind })}>
            {(Object.keys(KIND_LABEL) as NameKind[]).map((k) => <option key={k} value={k}>{KIND_LABEL[k]}</option>)}
          </select>
          <input className="input" value={r.value} onChange={(e) => set(i, { value: e.target.value })} placeholder={KIND_LABEL[r.kind]} />
          <button type="button" className="btn-ghost" onClick={() => onChange(rows.filter((_, j) => j !== i))} title="Retirer ce nom">✕</button>
        </div>
      ))}
      <div className="flex flex-wrap items-center gap-2">
        {(Object.keys(KIND_LABEL) as NameKind[]).map((k) => (
          <button key={k} type="button" className="btn-ghost" onClick={() => onChange([...rows, { kind: k, value: '' }])}>+ {KIND_LABEL[k]}</button>
        ))}
        <span className="text-sm text-stone-500">Nom affiché : <b>{displayOf(rows) || '—'}</b></span>
      </div>
    </div>
  )
}
