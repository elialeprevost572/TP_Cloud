import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom'
import './index.css'
import Layout from './components/Layout'
import Login from './pages/Login'
import Library from './pages/Library'
import BookPage from './pages/BookPage'
import Reader from './pages/Reader'
import Characters from './pages/Characters'
import CharacterPage from './pages/CharacterPage'
import CharacterNew from './pages/CharacterNew'
import Settings from './pages/Settings'
import Organizations from './pages/Organizations'
import Registry from './pages/Registry'
import CustomFields from './pages/CustomFields'
import Dashboard from './pages/Dashboard'
import Account from './pages/Account'
import Search from './pages/Search'
import World from './pages/World'
import RelationGraph from './pages/RelationGraph'
import OrganizationPage from './pages/OrganizationPage'
import { session } from './api'

function Private({ children }: { children: React.ReactNode }) {
  return session.access ? <>{children}</> : <Navigate to="/login" replace />
}

if (localStorage.getItem('lum.theme') === 'dark') document.documentElement.classList.add('dark')

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <BrowserRouter>
      <Routes>
        <Route path="/login" element={<Login />} />
        <Route element={<Private><Layout /></Private>}>
          <Route path="/" element={<Library />} />
          <Route path="/books/:bookId" element={<BookPage />} />
          <Route path="/chapters/:chapterId" element={<Reader />} />
          <Route path="/characters" element={<Characters />} />
          <Route path="/characters/new" element={<CharacterNew />} />
          <Route path="/characters/:characterId" element={<CharacterPage />} />
          <Route path="/custom-fields" element={<CustomFields />} />
          <Route path="/dashboard" element={<Dashboard />} />
          <Route path="/account" element={<Account />} />
          <Route path="/search" element={<Search />} />
          <Route path="/world" element={<World />} />
          <Route path="/relations" element={<RelationGraph />} />
          <Route path="/registry" element={<Registry />} />
          <Route path="/organizations" element={<Organizations />} />
          <Route path="/organizations/:organizationId" element={<OrganizationPage />} />
          <Route path="/settings" element={<Settings />} />
        </Route>
      </Routes>
    </BrowserRouter>
  </StrictMode>,
)
