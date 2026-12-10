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
import Settings from './pages/Settings'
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
          <Route path="/characters/:characterId" element={<CharacterPage />} />
          <Route path="/settings" element={<Settings />} />
        </Route>
      </Routes>
    </BrowserRouter>
  </StrictMode>,
)
