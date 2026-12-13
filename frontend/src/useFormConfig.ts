import { useApi } from './hooks'
import type { Field } from './components/EditForm'

export type FormCtx = { entityId?: string; universeId?: string; seriesId?: string; bookId?: string }
export type FieldSetting = { hidden: boolean; label: string; options: string[] }
export type ExtraField = { id: string; entity: string; key: string; label: string; fieldType: 'TEXT' | 'LONG_TEXT' | 'NUMBER' | 'CHOICE' | 'BOOLEAN'; options: string[] }
export type FormConfig = { fields: Record<string, FieldSetting>; extras: ExtraField[] }

export const ctxQuery = (c: FormCtx) => {
  const q = new URLSearchParams()
  if (c.entityId) q.set('entityId', c.entityId)
  if (c.universeId) q.set('universeId', c.universeId)
  if (c.seriesId) q.set('seriesId', c.seriesId)
  if (c.bookId) q.set('bookId', c.bookId)
  const s = q.toString()
  return s ? `?${s}` : ''
}

/** Réglages du formulaire d'un type d'élément dans un contexte (élément édité, univers, série ou tome). `null` tant qu'ils ne sont pas chargés. */
export function useFormConfig(entity: string | null, ctx: FormCtx) {
  const r = useApi<FormConfig>(entity ? `/api/characters/forms/${entity}${ctxQuery(ctx)}` : null, [entity, ctx.entityId, ctx.universeId, ctx.seriesId, ctx.bookId])
  return { cfg: r.data, error: r.error, reload: r.reload }
}

/** Réglage d'un champ : masqué ? nom affiché ? Un champ sans réglage reste tel quel. */
export function setting(cfg: FormConfig | null | undefined, key: string, label: string) {
  const s = cfg?.fields?.[key]
  return { hidden: !!s?.hidden, label: s?.label || label, options: s?.options ?? [] }
}

/**
 * Applique les réglages aux champs par défaut : champ masqué retiré (sauf champ obligatoire), nom remplacé, champ texte libre
 * devenu une liste de propositions si une liste est définie. Un champ à valeurs fixes (genre de technique, nature) ne change que de nom.
 */
export function configure(fields: Field[], cfg: FormConfig | null | undefined): Field[] {
  if (!cfg) return fields
  const out: Field[] = []
  for (const f of fields) {
    const s = cfg.fields[f.key]
    if (!s) { out.push(f); continue }
    if (s.hidden && !f.required) continue
    const next: Field = { ...f, label: s.label || f.label }
    if (s.options.length > 0 && (f.type === undefined || f.type === 'text')) {
      next.type = 'select'
      next.options = s.options.map((o) => ({ value: o, label: o }))
      next.suggest = undefined
      next.addable = true
    }
    out.push(next)
  }
  return out
}

/** Champs supplémentaires sous forme de champs de formulaire (clé « cf:<id> »). */
export function extrasAsFields(extras: ExtraField[]): Field[] {
  return extras.map((x): Field => {
    const base = { key: `cf:${x.id}`, label: x.label }
    switch (x.fieldType) {
      case 'LONG_TEXT': return { ...base, type: 'textarea' }
      case 'NUMBER': return { ...base, type: 'number' }
      case 'BOOLEAN': return { ...base, type: 'select', options: [{ value: 'true', label: 'Oui' }, { value: 'false', label: 'Non' }] }
      case 'CHOICE': return { ...base, type: 'select', options: x.options.map((o) => ({ value: o, label: o })), addable: true, extraId: x.id }
      default: return { ...base, type: 'text' }
    }
  })
}
