import { useEffect, useState } from 'react'
import { NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom'
import { session } from '../api'
import { useApi } from '../hooks'
import type { Me } from '../types'

const link = ({ isActive }: { isActive: boolean }) => `nav-link ${isActive ? 'nav-link-active' : ''}`

const ITEMS: { to: string; icon: string; label: string; end?: boolean }[] = [
  { to: '/dashboard', icon: '🏠', label: 'Tableau de bord' },
  { to: '/', icon: '📚', label: 'Bibliothèque', end: true },
  { to: '/characters', icon: '🧑‍🤝‍🧑', label: 'Personnages' },
  { to: '/relations', icon: '🕸️', label: 'Relations' },
  { to: '/world', icon: '🗺️', label: 'Lieux et intrigues' },
  { to: '/organizations', icon: '🏛️', label: 'Organisations' },
  { to: '/registry', icon: '⚔️', label: 'Armes, pouvoirs, techniques' },
  { to: '/settings', icon: '📊', label: 'Rangs et statistiques' },
  { to: '/custom-fields', icon: '🧩', label: 'Champs personnalisés' },
  { to: '/account', icon: '👥', label: 'Compte et équipe' },
]

/** Fenêtre étroite : le menu devient un tiroir qu'on ouvre avec le bouton ☰ et qui se referme après chaque navigation. */
export default function Layout() {
  const nav = useNavigate()
  const location = useLocation()
  const [open, setOpen] = useState(false)
  const { data: me } = useApi<Me>('/api/catalog/auth/me')
  useEffect(() => { setOpen(false) }, [location.pathname])
  const toggleTheme = () => {
    const dark = document.documentElement.classList.toggle('dark')
    localStorage.setItem('lum.theme', dark ? 'dark' : 'light')
  }
  const logout = () => {
    session.clear()
    nav('/login')
  }
  return (
    <div className="flex min-h-screen">
      <header className="fixed inset-x-0 top-0 z-30 flex items-center gap-3 bg-gradient-to-r from-indigo-700 to-violet-800 px-3 py-2 text-white shadow-md lg:hidden">
        <button className="cursor-pointer rounded-lg border border-white/30 px-2.5 py-1 text-lg leading-none" aria-label="Ouvrir le menu" aria-expanded={open} onClick={() => setOpen(!open)}>☰</button>
        <span className="font-extrabold tracking-wide">LUM</span>
      </header>
      {open && <div className="fixed inset-0 z-40 bg-black/40 lg:hidden" onClick={() => setOpen(false)} aria-hidden />}
      <aside className={`fixed inset-y-0 left-0 z-50 flex w-64 shrink-0 flex-col gap-4 overflow-y-auto bg-gradient-to-b from-indigo-700 via-indigo-800 to-violet-900 p-4 text-white shadow-xl transition-transform lg:sticky lg:top-0 lg:z-auto lg:h-screen lg:w-60 lg:translate-x-0 ${open ? 'translate-x-0' : '-translate-x-full'}`}>
        <div className="flex items-center gap-3">
          <div className="flex h-10 w-10 items-center justify-center rounded-xl bg-white/20 text-xl shadow-inner">📖</div>
          <div>
            <div className="text-lg leading-tight font-extrabold tracking-wide">LUM</div>
            <div className="text-[11px] leading-tight text-indigo-200">Literary Universe Manager</div>
          </div>
        </div>
        {me && (
          <div>
            <label className="mb-1 block text-xs font-semibold tracking-wide text-indigo-200 uppercase">Espace de travail</label>
            <select className="input text-stone-800" value={session.workspace ?? ''} onChange={(e) => { session.setWorkspace(e.target.value); window.location.href = '/' }}>
              {me.workspaces.map((w) => <option key={w.id} value={w.id}>{w.name}</option>)}
            </select>
          </div>
        )}
        <form onSubmit={(e) => { e.preventDefault(); const q = String(new FormData(e.currentTarget).get('q') ?? '').trim(); if (q) nav(`/search?q=${encodeURIComponent(q)}`) }}>
          <input name="q" className="input text-stone-800" placeholder="🔍 Rechercher…" aria-label="Recherche globale" />
        </form>
        <nav className="space-y-1">
          {ITEMS.map((i) => (
            <NavLink key={i.to} to={i.to} end={i.end} className={link}><span aria-hidden>{i.icon}</span>{i.label}</NavLink>
          ))}
        </nav>
        <div className="mt-auto space-y-2 text-sm">
          <button className="w-full cursor-pointer rounded-lg border border-white/30 px-3 py-1.5 text-sm text-white transition hover:bg-white/10" onClick={toggleTheme}>🌓 Mode clair / sombre</button>
          {me && <div className="text-xs break-all text-indigo-200">{me.displayName}<br />{me.email}</div>}
          <button className="cursor-pointer text-xs text-indigo-200 underline hover:text-white" onClick={logout}>Se déconnecter</button>
        </div>
      </aside>
      <main className="min-w-0 flex-1 p-3 pt-16 sm:p-5 sm:pt-16 lg:p-8"><Outlet /></main>
    </div>
  )
}
