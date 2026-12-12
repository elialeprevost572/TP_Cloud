import { createContext, useEffect, useState } from 'react'
import { get, post } from './api'
import type { Book } from './types'

/**
 * Moments de l'année (« Début d'été », « Arrivée au camp »…), propres à chaque tome : « 2007 — Bataille de Manhattan » du tome 1 et celle du
 * tome 2 sont deux dates distinctes. La bibliothèque d'un tome ne contient que des noms ; l'ordre se règle année par année.
 * Un `bookId` vide désigne « sans tome » (la bibliothèque globale des données antérieures).
 */
export type Moment = { id: string; label: string; usage?: number; years?: number }
/** Un moment placé dans une année donnée d'un tome. `ordinal` est sa place dans cette année. */
export type YearMoment = { id: string; year: number; label: string; ordinal: number }
/** « Toute l'année » : borne haute d'une consultation, sans moment précis. */
export const WHOLE_YEAR = 9999

const EVENT = 'lum-moments-changed'
const cache = new Map<string, Promise<Moment[]>>()
const q = (bookId?: string) => (bookId ? `?bookId=${bookId}` : '')

export function invalidateMoments() {
  cache.clear()
  window.dispatchEvent(new Event(EVENT))
}

function load(bookId?: string): Promise<Moment[]> {
  const key = bookId ?? ''
  let p = cache.get(key)
  if (!p) {
    p = get<Moment[]>(`/api/characters/moments${q(bookId)}`).catch((e) => { cache.delete(key); throw e })
    cache.set(key, p)
  }
  return p
}

/** Noms de moments du tome, rechargés dès qu'un nom est créé, renommé ou supprimé. */
export function useMoments(bookId?: string) {
  const [moments, setMoments] = useState<Moment[]>([])
  useEffect(() => {
    let alive = true
    const refresh = () => { load(bookId).then((m) => { if (alive) setMoments(m) }).catch(() => undefined) }
    refresh()
    window.addEventListener(EVENT, refresh)
    return () => { alive = false; window.removeEventListener(EVENT, refresh) }
  }, [bookId])
  return moments
}

/** Moments déjà placés dans une année du tome, dans l'ordre chronologique (vide tant que l'année n'est pas connue). */
export function useYearMoments(year: string | number | null | undefined, bookId?: string, reloadKey = 0) {
  const [rows, setRows] = useState<YearMoment[]>([])
  useEffect(() => {
    const y = Number(year)
    if (!year || Number.isNaN(y)) { setRows([]); return }
    let alive = true
    get<YearMoment[]>(`/api/characters/moments/years/${y}${q(bookId)}`).then((r) => { if (alive) setRows(r) }).catch(() => { if (alive) setRows([]) })
    return () => { alive = false }
  }, [year, bookId, reloadKey])
  return rows
}

export async function createMomentName(label: string, bookId?: string): Promise<Moment> {
  const m = await post<Moment>('/api/characters/moments', { label, bookId: bookId || undefined })
  invalidateMoments()
  return m
}

/** Date narrative d'un chapitre : clé de tri (année × 10 000 + place du moment dans cette année du tome) ; le moment est créé et placé si besoin. */
export async function resolveNarrative(year: string, label: string, bookId: string | undefined, placeAfter?: string, atStart?: boolean): Promise<{ label: string | null; key: number | null }> {
  if (year.trim() === '') return { label: null, key: null }
  const r = await post<{ year: number; label: string | null; sortKey: number }>('/api/characters/moments/resolve', {
    bookId: bookId || undefined, year: Number(year), label: label || null, placeAfter: placeAfter || null, atStart: atStart || undefined,
  })
  invalidateMoments()
  return { label: r.label ? `${r.label} ${r.year}` : String(r.year), key: r.sortKey }
}

/** Moment (nom) d'un chapitre, déduit du libellé de sa date narrative (« Début d'été 2007 »). */
export function momentOfNarrative(narrativeLabel: string | null | undefined, year: string): string {
  if (!narrativeLabel || !year) return ''
  return narrativeLabel.endsWith(year) ? narrativeLabel.slice(0, narrativeLabel.length - year.length).trim() : ''
}

// ---- Tome sélectionné pour saisir une date

const LAST_BOOK = 'lum.lastBook'
/** Dernier tome utilisé pour saisir une date : proposé par défaut au formulaire suivant. */
export const lastBook = () => localStorage.getItem(LAST_BOOK) ?? ''
export const rememberBook = (id: string) => localStorage.setItem(LAST_BOOK, id)

/** Tomes du personnage dont on saisit la fiche : proposés en premier dans le choix du tome. */
export const CharacterBooks = createContext<string[]>([])

let booksCache: Promise<Book[]> | null = null
/** Tous les tomes de la bibliothèque (mis en cache pour tous les formulaires de date). */
export function useAllBooks() {
  const [books, setBooks] = useState<Book[]>([])
  useEffect(() => {
    let alive = true
    if (!booksCache) booksCache = get<Book[]>('/api/catalog/books').catch((e) => { booksCache = null; throw e })
    booksCache.then((b) => { if (alive) setBooks(b) }).catch(() => undefined)
    return () => { alive = false }
  }, [])
  return books
}
