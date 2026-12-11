import { useState } from 'react'
import { api } from '../api'
import type { Part } from '../types'

type Line = { file: string; displayNumber?: string; title: string; words: number; conflict: boolean; action: string }
type Report = { dryRun: boolean; created: number; newVersions: number; skipped: number; chapters: Line[] }

const ACTION_LABEL: Record<string, string> = { CREATE: 'Nouveau chapitre', NEW_VERSION: 'Nouvelle version', SKIP: 'Ignoré (existe déjà)' }

/** Import de plusieurs fichiers, d'une archive ZIP ou d'un livre complet : aperçu d'abord, import ensuite. */
export default function FilesImport({ bookId, parts, onDone }: { bookId: string; parts: Part[]; onDone: () => void }) {
  const [files, setFiles] = useState<File[]>([])
  const [partId, setPartId] = useState('')
  const [split, setSplit] = useState(true)
  const [onConflict, setOnConflict] = useState('SKIP')
  const [report, setReport] = useState<Report | null>(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const send = async (dryRun: boolean) => {
    setError(null)
    setBusy(true)
    try {
      const form = new FormData()
      files.forEach((f) => form.append('files', f))
      if (partId) form.append('partId', partId)
      form.append('split', String(split))
      form.append('dryRun', String(dryRun))
      form.append('onConflict', onConflict)
      const r = await api<Report>(`/api/catalog/books/${bookId}/import-files`, { method: 'POST', body: form })
      setReport(r)
      if (!dryRun) { setFiles([]); onDone() }
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="card space-y-4">
      <p className="text-sm text-stone-500">Formats : TXT, Markdown, HTML, DOCX, ou une archive ZIP de ces fichiers (un chapitre par fichier, triés par nom). Un fichier contenant plusieurs titres « Chapitre N » est découpé. Les PDF et EPUB ne sont pas pris en charge : exportez-les en DOCX ou en texte. Un aperçu s’affiche avant tout import.</p>
      <div className="grid gap-3 md:grid-cols-2">
        <div className="md:col-span-2"><label className="label">Fichiers</label>
          <input type="file" multiple accept=".txt,.md,.markdown,.html,.htm,.docx,.zip" onChange={(e) => { setFiles([...(e.target.files ?? [])]); setReport(null) }} /></div>
        <div><label className="label">Partie</label>
          <select className="input" value={partId} onChange={(e) => setPartId(e.target.value)}><option value="">Aucune</option>{parts.map((p) => <option key={p.id} value={p.id}>{p.title}</option>)}</select></div>
        <div><label className="label">Si un chapitre de même numéro existe</label>
          <select className="input" value={onConflict} onChange={(e) => { setOnConflict(e.target.value); setReport(null) }}>
            <option value="SKIP">L’ignorer</option><option value="NEW_VERSION">Ajouter une nouvelle version (l’ancienne est conservée)</option><option value="NEW_CHAPTER">Créer un chapitre de plus</option></select></div>
        <label className="flex items-center gap-2 text-sm md:col-span-2"><input type="checkbox" checked={split} onChange={(e) => { setSplit(e.target.checked); setReport(null) }} /> Découper un fichier aux titres « Chapitre N » (livre complet)</label>
      </div>
      <div className="flex items-center gap-3">
        <button className="btn-ghost" disabled={busy || files.length === 0} onClick={() => void send(true)}>Aperçu</button>
        <button className="btn" disabled={busy || !report || !report.dryRun || report.created + report.newVersions === 0} onClick={() => void send(false)}>Importer {report && report.dryRun ? `${report.created + report.newVersions} chapitre(s)` : ''}</button>
        {error && <span className="text-sm text-red-600">{error}</span>}
      </div>
      {report && (
        <div className="space-y-2 text-sm">
          <p className="font-semibold">{report.dryRun ? 'Aperçu' : 'Import terminé'} : {report.created} nouveau(x), {report.newVersions} nouvelle(s) version(s), {report.skipped} ignoré(s).</p>
          <table className="w-full">
            <thead className="text-left text-stone-500"><tr><th>N°</th><th>Titre</th><th>Mots</th><th>Fichier</th><th>Action</th></tr></thead>
            <tbody>{report.chapters.map((c, i) => (
              <tr key={i} className="border-t border-stone-200 dark:border-stone-800">
                <td className="py-1">{c.displayNumber ?? '—'}</td><td>{c.title}</td><td>{c.words}</td><td className="text-stone-500">{c.file}</td>
                <td className={c.conflict ? 'text-orange-700' : ''}>{ACTION_LABEL[c.action] ?? c.action}</td>
              </tr>))}</tbody>
          </table>
        </div>
      )}
    </div>
  )
}
