import { useState } from 'react'
import { del, post, put } from '../api'
import { FORMS } from '../formCatalog'
import { useApi } from '../hooks'
import type { ExtraField } from '../useFormConfig'

export type ScopeKind = 'GLOBAL' | 'UNIVERSE' | 'SERIES' | 'BOOK'
type Setting = { hidden: boolean; label: string; options: string[] }
type ScopeConfig = { own: Record<string, Setting>; effective: Record<string, Setting>; extras: ExtraField[] }

const TYPES: Record<string, string> = { TEXT: 'Texte court', LONG_TEXT: 'Texte long', NUMBER: 'Nombre', CHOICE: 'Choix dans une liste', BOOLEAN: 'Oui / non' }
const norm = (s: string) => s.normalize('NFD').replace(/[\u0300-\u036f]/g, '').trim().toLowerCase()
const split = (s: string) => s.split(',').map((o) => o.trim()).filter(Boolean)

/**
 * Mode édition des formulaires à un périmètre (global, univers, série ou tome) : masquer, renommer ou doter d'une liste de propositions
 * chaque champ par défaut, ajouter ou supprimer des champs supplémentaires. Le réglage le plus précis (tome) l'emporte sur le plus large.
 */
export default function FormDesigner({ scopeKind, scopeId, scopeLabel, initialEntity = 'WEAPON' }: {
  scopeKind: ScopeKind; scopeId?: string; scopeLabel: string; initialEntity?: string
}) {
  const [entity, setEntity] = useState(initialEntity)
  const q = `scopeKind=${scopeKind}${scopeId ? `&scopeId=${scopeId}` : ''}`
  const conf = useApi<ScopeConfig>(`/api/characters/forms/${entity}/scope?${q}`, [entity, scopeKind, scopeId])
  const [error, setError] = useState<string | null>(null)
  const form = FORMS[entity]
  const data = conf.data
  const run = async (fn: () => Promise<unknown>) => {
    setError(null)
    try { await fn(); await conf.reload() } catch (e) { setError((e as Error).message); void conf.reload() }
  }
  const put1 = (key: string, body: Record<string, unknown>) => run(() => put(`/api/characters/forms/${entity}/fields/${key}`, { scopeKind, scopeId: scopeId ?? null, ...body }))
  const eff = (key: string): Setting => data?.effective[key] ?? { hidden: false, label: '', options: [] }

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-end gap-3">
        <div><label className="label">Formulaire</label>
          <select className="input" value={entity} onChange={(e) => setEntity(e.target.value)}>{Object.entries(FORMS).map(([k, f]) => <option key={k} value={k}>{f.label}</option>)}</select></div>
        <p className="max-w-xl text-xs text-stone-500">Réglages valables pour : <b>{scopeLabel}</b>. Un réglage plus précis (tome) l’emporte sur un réglage plus large (série, univers, global).</p>
      </div>
      {(error || conf.error) && <p className="text-sm text-red-600">{error ?? conf.error}</p>}
      {!data && !conf.error && <p className="text-sm text-stone-500">Chargement…</p>}
      {data && (
        <>
          <table className="w-full text-sm">
            <thead className="text-left text-stone-500"><tr><th className="py-1">Affiché</th><th>Champ par défaut</th><th>Nom affiché</th><th>Liste de propositions</th><th /></tr></thead>
            <tbody>
              {form.fields.map((f) => {
                const own = data.own[f.key]
                const s = eff(f.key)
                const inherited = !own?.options?.length && s.options.length > 0
                return (
                  <tr key={f.key} className="border-t border-stone-200 align-top dark:border-stone-800">
                    <td className="py-1"><input type="checkbox" checked={!s.hidden || !!f.required} disabled={f.required} title={f.required ? 'Champ obligatoire : on ne peut que le renommer' : 'Afficher ou masquer'}
                      onChange={(e) => void put1(f.key, { hidden: !e.target.checked })} /></td>
                    <td className="py-1">{f.label}{f.note && <span className="block text-xs text-stone-500">{f.note}</span>}</td>
                    <td className="py-1"><input key={`${entity}-${f.key}-${s.label}`} className="input w-44" defaultValue={s.label || f.label}
                      onBlur={(e) => { const v = e.target.value.trim(); if (v !== (s.label || f.label)) void put1(f.key, { label: v === f.label ? '' : v }) }} /></td>
                    <td className="py-1">
                      {f.listable ? (
                        <div className="flex flex-wrap items-center gap-1">
                          {s.options.map((o) => (
                            <span key={o} className="tag">{o} <button className="text-stone-400 hover:text-red-600" title="Retirer de la liste"
                              onClick={() => void put1(f.key, { options: s.options.filter((x) => x !== o) })}>×</button></span>
                          ))}
                          <button className="text-xs text-indigo-600 underline" onClick={() => {
                            const v = window.prompt(`Nouvelle proposition pour « ${f.label} » (plusieurs : séparées par des virgules)`)
                            if (v?.trim()) void put1(f.key, { options: [...new Set([...s.options, ...split(v)])] })
                          }}>+ proposition</button>
                          {inherited && <span className="text-xs text-stone-400">hérité d’un périmètre plus large</span>}
                          {s.options.length === 0 && <span className="text-xs text-stone-400">saisie libre</span>}
                        </div>
                      ) : <span className="text-xs text-stone-400">—</span>}
                    </td>
                    <td className="py-1 text-right">
                      {own && <button className="text-xs text-stone-500 underline" title="Revenir à ce qu’hérite ce champ"
                        onClick={() => { if (window.confirm(`Rétablir « ${f.label} » pour « ${scopeLabel} » ?`)) void run(() => del(`/api/characters/forms/${entity}/fields/${f.key}?${q}`)) }}>Rétablir</button>}
                    </td>
                  </tr>
                )
              })}
            </tbody>
          </table>

          <section className="space-y-2">
            <h3 className="font-semibold">Champs ajoutés à ce niveau</h3>
            <ul className="divide-y divide-stone-200 text-sm dark:divide-stone-800">
              {data.extras.map((x) => (
                <li key={x.id} className="flex flex-wrap items-center justify-between gap-2 py-1">
                  <span><b>{x.label}</b> <span className="tag">{TYPES[x.fieldType]}</span>{x.options.length > 0 && <span className="text-stone-500"> · {x.options.join(', ')}</span>}</span>
                  <button className="text-xs text-red-600 underline" onClick={() => { if (window.confirm(`Supprimer le champ « ${x.label} » et toutes ses valeurs ?`)) void run(() => del(`/api/characters/custom-fields/${x.id}`)) }}>Supprimer</button>
                </li>
              ))}
              {data.extras.length === 0 && <li className="py-1 text-stone-500">Aucun champ ajouté à ce niveau.</li>}
            </ul>
            <QuickAdd entity={entity} scopeKind={scopeKind} scopeId={scopeId} scopeLabel={scopeLabel} existing={form.fields.filter((f) => f.listable).map((f) => ({ ...f, label: eff(f.key).label || f.label, options: eff(f.key).options }))}
              allLabels={form.fields.map((f) => ({ key: f.key, label: eff(f.key).label || f.label, listable: !!f.listable, options: eff(f.key).options }))}
              onSetOptions={(key, options) => put1(key, { options })} onCreated={run} />
          </section>
        </>
      )}
    </div>
  )
}

/** Ajout rapide : un nouveau champ, ou une liste de propositions fixes pour un champ existant du formulaire. */
export function QuickAdd({ entity, scopeKind, scopeId, scopeLabel, existing, allLabels, onSetOptions, onCreated }: {
  entity: string; scopeKind: ScopeKind; scopeId?: string; scopeLabel: string
  existing: { key: string; label: string; options: string[] }[]
  allLabels: { key: string; label: string; listable: boolean; options: string[] }[]
  onSetOptions: (key: string, options: string[]) => Promise<void>
  onCreated: (fn: () => Promise<unknown>) => Promise<void>
}) {
  const [target, setTarget] = useState('__new__')
  const [label, setLabel] = useState('')
  const [type, setType] = useState('TEXT')
  const [options, setOptions] = useState('')
  const existingTarget = existing.find((e) => e.key === target)

  const submit = async (e: React.FormEvent) => {
    e.preventDefault()
    if (existingTarget) {
      await onSetOptions(existingTarget.key, [...new Set([...existingTarget.options, ...split(options)])])
      setOptions('')
      return
    }
    const clash = allLabels.find((f) => norm(f.label) === norm(label))
    if (clash) {
      const listable = clash.listable
      if (window.confirm(`Le formulaire a déjà un champ « ${clash.label} ».${listable ? ' OK : lui ajouter ces propositions. Annuler : créer quand même un champ supplémentaire du même nom.' : ' OK : créer quand même un champ supplémentaire du même nom. Annuler : ne rien faire.'}`)) {
        if (listable) { await onSetOptions(clash.key, [...new Set([...clash.options, ...split(options)])]); setLabel(''); setOptions(''); return }
      } else if (!listable) return
    }
    await onCreated(async () => {
      await post('/api/characters/custom-fields', {
        entity, label, fieldType: type, options: type === 'CHOICE' ? split(options) : [],
        universeId: scopeKind === 'UNIVERSE' ? scopeId : null, seriesId: scopeKind === 'SERIES' ? scopeId : null, bookId: scopeKind === 'BOOK' ? scopeId : null,
      })
      setLabel(''); setOptions('')
    })
  }
  return (
    <form className="grid gap-3 rounded-md border border-stone-200 p-3 md:grid-cols-4 dark:border-stone-800" onSubmit={(e) => void submit(e)}>
      <div className="md:col-span-4 text-xs text-stone-500">Ajout rapide pour <b>{scopeLabel}</b>. Il apparaît dans les formulaires de ce type d’élément, pour les éléments de ce périmètre.</div>
      <div><label className="label">Où</label>
        <select className="input" value={target} onChange={(e) => setTarget(e.target.value)}>
          <option value="__new__">Nouveau champ supplémentaire</option>
          {existing.map((x) => <option key={x.key} value={x.key}>Propositions du champ « {x.label} »</option>)}
        </select></div>
      {!existingTarget && <div><label className="label">Nom du champ *</label><input className="input" value={label} onChange={(e) => setLabel(e.target.value)} required placeholder="Poids (kg), Serment…" /></div>}
      {!existingTarget && <div><label className="label">Type</label>
        <select className="input" value={type} onChange={(e) => setType(e.target.value)}>{Object.entries(TYPES).map(([k, l]) => <option key={k} value={k}>{l}</option>)}</select></div>}
      {(existingTarget || type === 'CHOICE') && <div className="md:col-span-2"><label className="label">Propositions (séparées par des virgules)</label>
        <input className="input" value={options} onChange={(e) => setOptions(e.target.value)} placeholder="Bronze céleste, Fer Stygien" required={!!existingTarget} /></div>}
      <div className="flex items-end"><button className="btn">{existingTarget ? 'Ajouter les propositions' : 'Créer le champ'}</button></div>
    </form>
  )
}
