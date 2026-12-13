import { useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { del, patch, post } from '../api'
import { useApi } from '../hooks'
import {
  IMPORTANCE_LABELS, LIFE_KINDS, NARRATIVE_STATUS_LABEL, STATUS_LABEL, VALIDATION_STATUSES, when,
  type Book, type CharacterDetail, type LifeEvent, type Membership,
} from '../types'
import CustomFieldsForm from './CustomFieldsForm'
import UniversesPanel from './UniversesPanel'
import DateInput, { emptyDate, valueToDate, type DateValue } from './DateInput'
import EditForm from './EditForm'
import { setting, useFormConfig } from '../useFormConfig'
import NamesEditor, { type NameRow } from './NamesEditor'

const LINK_LABEL: Record<string, string> = { MEMBER: 'Personnage du livre', MENTIONED: 'Simplement mentionné' }

/** Onglet « Identité » : noms, informations, statut narratif daté, parent divin, livres, alias. Toutes les saisies sont ici. */
export default function IdentityTab({ d, narrativeStatus, onChange }: { d: CharacterDetail; narrativeStatus: string; onChange: () => void }) {
  const nav = useNavigate()
  const books = useApi<Book[]>('/api/catalog/books')
  const lifeEvents = useApi<LifeEvent[]>(`/api/characters/${d.id}/life-events`)
  const parents = useApi<Membership[]>(`/api/characters/${d.id}/memberships?kind=PARENT`)
  const [error, setError] = useState<string | null>(null)
  const [editingInfo, setEditingInfo] = useState(false)
  const { cfg } = useFormConfig('CHARACTER', { entityId: d.id })

  const run = async (fn: () => Promise<unknown>) => {
    setError(null)
    try {
      await fn()
      onChange()
      void lifeEvents.reload()
      void parents.reload()
    } catch (e) {
      setError((e as Error).message)
    }
  }
  const bookTitle = (id: string) => books.data?.find((b) => b.id === id)?.title ?? 'Livre supprimé ou inconnu'

  return (
    <div className="grid gap-4 md:grid-cols-2">
      {error && <p className="rounded-md border border-red-300 bg-red-50 p-2 text-sm text-red-700 md:col-span-2 dark:border-red-900 dark:bg-red-950 dark:text-red-300">{error}</p>}

      <NamesSection key={JSON.stringify(d.names)} d={d} run={run} />

      <section className="card space-y-2">
        <div className="flex items-baseline justify-between"><h3 className="font-semibold">Informations</h3>
          <button className="text-xs text-indigo-600 underline" onClick={() => setEditingInfo(!editingInfo)}>Modifier</button></div>
        {editingInfo ? (
          <EditForm form={{ entity: 'CHARACTER', ctx: { entityId: d.id }, extras: false }} initial={{ gender: d.gender, species: d.species, origin: d.origin, birthYear: d.birthYear, importance: String(d.importance), description: d.description, familyNote: d.familyNote }} onCancel={() => setEditingInfo(false)}
            onSave={async (c) => {
              const body: Record<string, unknown> = { ...c }
              if ('importance' in c) body.importance = Number(c.importance)
              await patch(`/api/characters/${d.id}`, body)
              setEditingInfo(false)
              onChange()
            }}
            fields={[
              { key: 'gender', label: 'Genre', suggest: 'characters.gender' }, { key: 'species', label: 'Espèce ou nature', suggest: 'characters.species' }, { key: 'origin', label: 'Nationalité ou origine', suggest: 'characters.origin' },
              { key: 'birthYear', label: 'Année de naissance', type: 'number' },
              { key: 'importance', label: 'Importance', type: 'select', required: true, options: IMPORTANCE_LABELS.map((l, i) => ({ value: String(i), label: `${i} — ${l}` })) },
              { key: 'description', label: 'Description générale', type: 'textarea' }, { key: 'familyNote', label: 'Famille mortelle et fratrie', type: 'textarea' },
            ]} />
        ) : (
          <dl className="grid grid-cols-[auto_1fr] gap-x-3 gap-y-1 text-sm">
            {([['gender', 'Genre', d.gender], ['species', 'Espèce', d.species], ['origin', 'Origine', d.origin], ['birthYear', 'Naissance', d.birthYear],
              ['importance', 'Importance', `${d.importance} — ${IMPORTANCE_LABELS[d.importance] ?? ''}`], ['familyNote', 'Famille', d.familyNote]] as const).map(([key, k, v]) => ({ key, ...setting(cfg, key, k), v }))
              .filter((x) => !x.hidden || x.key === 'importance').map((x) => (
              <div key={x.key} className="contents"><dt className="text-stone-500">{x.label}</dt><dd>{x.v ?? <span className="text-stone-400">—</span>}</dd></div>
            ))}
          </dl>
        )}
      </section>

      <div className="md:col-span-2"><UniversesPanel entity="CHARACTER" entityId={d.id} /></div>
      <div className="md:col-span-2"><CustomFieldsForm entity="CHARACTER" entityId={d.id} /></div>
      <LifeSection d={d} status={narrativeStatus} events={lifeEvents.data ?? []} run={run} />
      {!setting(cfg, 'divineParent', '').hidden && <ParentSection d={d} parents={parents.data ?? []} run={run} />}

      <section className="card space-y-2">
        <h3 className="font-semibold">Livres</h3>
        <ul className="space-y-1 text-sm">
          {d.books.map((l) => (
            <li key={l.bookId} className="flex items-center justify-between gap-2">
              <Link className="text-indigo-600 underline" to={`/books/${l.bookId}`}>{bookTitle(l.bookId)}</Link>
              <span className="flex items-center gap-2">
                <select className="input w-52" value={l.linkType} onChange={(e) => void run(() => post(`/api/characters/${d.id}/books`, { bookId: l.bookId, seriesId: l.seriesId ?? null, linkType: e.target.value }))}>
                  {Object.entries(LINK_LABEL).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
                </select>
                <button className="text-xs text-red-600 underline" onClick={() => void run(() => del(`/api/characters/${d.id}/books/${l.bookId}`))}>détacher</button>
              </span>
            </li>
          ))}
          {d.books.length === 0 && <li className="text-stone-500">Aucun livre.</li>}
        </ul>
        <AttachBook d={d} books={books.data ?? []} run={run} />
      </section>

      <AliasSection d={d} run={run} />

      <section className="card md:col-span-2">
        <h3 className="mb-1 font-semibold text-red-700">Supprimer le personnage</h3>
        <p className="mb-2 text-sm text-stone-500">Le personnage disparaît de l’interface et de la détection ; son historique reste en base.</p>
        <button className="btn-ghost text-red-700" onClick={async () => {
          if (!window.confirm(`Supprimer « ${d.displayName} » ?`)) return
          try { await del(`/api/characters/${d.id}`); nav('/characters') } catch (e) { setError((e as Error).message) }
        }}>Supprimer</button>
      </section>
    </div>
  )
}

type Run = (fn: () => Promise<unknown>) => Promise<void>

function NamesSection({ d, run }: { d: CharacterDetail; run: Run }) {
  const [rows, setRows] = useState<NameRow[]>(d.names as NameRow[])
  return (
    <section className="card space-y-2">
      <h3 className="font-semibold">Noms</h3>
      <NamesEditor rows={rows} onChange={setRows} />
      <button className="btn" onClick={() => void run(() => patch(`/api/characters/${d.id}`, { names: rows.filter((r) => r.value.trim()) }))}>Enregistrer les noms</button>
      <p className="text-xs text-stone-400">Les alias issus des noms sont régénérés ; vos surnoms sont conservés.</p>
    </section>
  )
}

function LifeSection({ d, status, events, run }: { d: CharacterDetail; status: string; events: LifeEvent[]; run: Run }) {
  const [kind, setKind] = useState('DECES')
  const [lifeDate, setLifeDate] = useState<DateValue>(emptyDate)
  const [validation, setValidation] = useState('CONFIRME')
  const [comment, setComment] = useState('')
  return (
    <section className="card space-y-2">
      <h3 className="font-semibold">Statut narratif : {NARRATIVE_STATUS_LABEL[status] ?? status}</h3>
      <p className="text-xs text-stone-500">Le statut se déduit de l’historique ci-dessous, dans l’ordre du récit. Sans événement, le personnage est vivant.</p>
      <ul className="space-y-1 text-sm">
        {events.map((e) => (
          <li key={e.id} className="flex justify-between gap-2">
            <span><span className="text-stone-500">{when(e.date)}</span> — <b>{LIFE_KINDS.find((k) => k.value === e.category)?.label ?? e.category}</b>
              {e.validationStatus !== 'CONFIRME' && <span className="tag ml-1">{STATUS_LABEL[e.validationStatus]}</span>}{e.comment ? ` · ${e.comment}` : ''}</span>
            <button className="text-xs text-red-600 underline" onClick={() => void run(() => del(`/api/characters/${d.id}/life-events/${e.id}`))}>retirer</button>
          </li>
        ))}
        {events.length === 0 && <li className="text-stone-500">Aucun changement de statut.</li>}
      </ul>
      <form className="grid grid-cols-2 gap-2" onSubmit={(e) => {
        e.preventDefault()
        void run(() => post(`/api/characters/${d.id}/events`, { kind, date: valueToDate(lifeDate), status: validation, comment: comment || null })).then(() => { setLifeDate(emptyDate); setComment('') })
      }}>
        <div><label className="label">Changement</label><select className="input" value={kind} onChange={(e) => setKind(e.target.value)}>{LIFE_KINDS.map((k) => <option key={k.value} value={k.value}>{k.label}</option>)}</select></div>
        <div><label className="label">Validation</label><select className="input" value={validation} onChange={(e) => setValidation(e.target.value)}>{VALIDATION_STATUSES.map((v) => <option key={v.value} value={v.value}>{v.label}</option>)}</select></div>
        <div className="col-span-2"><DateInput value={lifeDate} onChange={setLifeDate} required /></div>
        <div className="col-span-2"><label className="label">Commentaire</label><input className="input" value={comment} onChange={(e) => setComment(e.target.value)} /></div>
        <div className="col-span-2"><button className="btn-ghost">Ajouter au statut</button></div>
      </form>
    </section>
  )
}

function ParentSection({ d, parents, run }: { d: CharacterDetail; parents: Membership[]; run: Run }) {
  const [name, setName] = useState('')
  const [validation, setValidation] = useState('CONFIRME')
  return (
    <section className="card space-y-2">
      <h3 className="font-semibold">Parent divin</h3>
      <ul className="space-y-1 text-sm">
        {parents.map((p) => (
          <li key={p.id} className="flex justify-between gap-2">
            <span>{p.organization}{p.validationStatus !== 'CONFIRME' && <span className="tag ml-1">{STATUS_LABEL[p.validationStatus]}</span>}</span>
            <button className="text-xs text-red-600 underline" onClick={() => void run(() => del(`/api/characters/${d.id}/memberships/${p.id}`))}>retirer</button>
          </li>
        ))}
        {parents.length === 0 && <li className="text-stone-500">Aucun parent divin renseigné.</li>}
      </ul>
      <form className="flex flex-wrap items-end gap-2" onSubmit={(e) => {
        e.preventDefault()
        void run(() => post(`/api/characters/${d.id}/memberships`, { organization: name, relationKind: 'PARENT', status: validation })).then(() => setName(''))
      }}>
        <div className="min-w-40 flex-1"><label className="label">Divinité</label><input className="input" value={name} onChange={(e) => setName(e.target.value)} placeholder="Hermès" required /></div>
        <div><label className="label">Validation</label><select className="input" value={validation} onChange={(e) => setValidation(e.target.value)}>{VALIDATION_STATUSES.map((v) => <option key={v.value} value={v.value}>{v.label}</option>)}</select></div>
        <button className="btn-ghost">Ajouter</button>
      </form>
    </section>
  )
}

function AttachBook({ d, books, run }: { d: CharacterDetail; books: Book[]; run: Run }) {
  const free = books.filter((b) => !d.books.some((l) => l.bookId === b.id))
  const [id, setId] = useState('')
  if (free.length === 0) return <p className="text-xs text-stone-400">Tous les livres sont déjà rattachés.</p>
  return (
    <form className="flex gap-2" onSubmit={(e) => {
      e.preventDefault()
      const b = free.find((x) => x.id === id)
      if (b) void run(() => post(`/api/characters/${d.id}/books`, { bookId: b.id, seriesId: b.seriesId ?? null })).then(() => setId(''))
    }}>
      <select className="input" value={id} onChange={(e) => setId(e.target.value)} required>
        <option value="">Rattacher à un livre…</option>
        {free.map((b) => <option key={b.id} value={b.id}>{b.volumeNumber != null ? `T${b.volumeNumber} — ` : ''}{b.title}</option>)}
      </select>
      <button className="btn-ghost">Rattacher</button>
    </form>
  )
}

function AliasSection({ d, run }: { d: CharacterDetail; run: Run }) {
  const [alias, setAlias] = useState('')
  const [category, setCategory] = useState('SURNOM')
  return (
    <section className="card space-y-2">
      <h3 className="font-semibold">Alias (utilisés par la recherche et la détection)</h3>
      <ul className="space-y-1 text-sm">{d.aliases.map((a) => (
        <li key={a.id} className="flex justify-between gap-2"><span>{a.value} <span className="tag">{a.category.toLowerCase().replace('_', ' ')}</span></span>
          {a.source === 'MANUAL' && <button className="text-xs text-red-600 underline" onClick={() => void run(() => del(`/api/characters/${d.id}/aliases/${a.id}`))}>retirer</button>}</li>))}</ul>
      <form className="flex gap-2" onSubmit={(e) => { e.preventDefault(); void run(() => post(`/api/characters/${d.id}/aliases`, { value: alias, category })).then(() => setAlias('')) }}>
        <select className="input w-40" value={category} onChange={(e) => setCategory(e.target.value)}>
          <option value="SURNOM">Surnom</option><option value="NOM_DE_CODE">Nom de code</option><option value="TITRE">Titre</option><option value="ALIAS">Autre</option>
        </select>
        <input className="input" value={alias} onChange={(e) => setAlias(e.target.value)} placeholder="Surnom, nom de code, titre…" required />
        <button className="btn-ghost">Ajouter</button>
      </form>
    </section>
  )
}
