import { useState, type ReactNode } from 'react'

/** Cadre repliable : le titre reste visible, le contenu se replie d'un clic ; l'état est retenu par identifiant. */
export default function Collapsible({ id, title, hint, className = '', children }: { id: string; title: string; hint?: string; className?: string; children: ReactNode }) {
  const key = `lum.section.${id}`
  const [open, setOpen] = useState(() => localStorage.getItem(key) !== '0')
  const toggle = () => { localStorage.setItem(key, open ? '0' : '1'); setOpen(!open) }
  return (
    <section className={`card space-y-3 ${className}`}>
      <button type="button" className="flex w-full cursor-pointer items-center gap-2 text-left" aria-expanded={open} onClick={toggle}>
        <span aria-hidden className={`inline-block text-indigo-600 transition-transform ${open ? 'rotate-90' : ''}`}>▶</span>
        <h2 className="text-lg font-bold">{title}</h2>
        {!open && hint && <span className="ml-2 truncate text-xs text-stone-500">{hint}</span>}
        <span className="ml-auto text-xs text-stone-500">{open ? 'Replier' : 'Déplier'}</span>
      </button>
      {open && <div className="space-y-3">{children}</div>}
    </section>
  )
}
