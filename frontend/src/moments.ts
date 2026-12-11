import { useEffect, useState } from 'react'
import { get, post } from './api'

/**
 * Moments de l'année (« Début d'été », « Arrivée au camp »…). La bibliothèque ne contient que des noms ; l'ordre chronologique se règle
 * année par année : en 2006 « Arrivée au camp » peut venir avant la bataille, en 2007 après.
 */
export type Moment = { id: string; label: string; usage?: number; years?: number }
/** Un moment placé dans une année donnée. `ordinal` est sa place dans cette année. */
export type YearMoment = { id: string; year: number; label: string; ordinal: number }
/** « Toute l'année » : borne haute d'une consultation, sans moment précis. */
export const WHOLE_YEAR = 9999

let cache: Promise<Moment[]> | null = null
const EVENT = 'lum-moments-changed'

export function invalidateMoments() {
  cache = null
  window.dispatchEvent(new Event(EVENT))
}

function load(): Promise<Moment[]> {
  if (!cache) cache = get<Moment[]>('/api/characters/moments').catch((e) => { cache = null; throw e })
  return cache
}

/** Noms de moments, partagés par tous les écrans et rechargés dès qu'un nom est créé, renommé ou supprimé. */
export function useMoments() {
  const [moments, setMoments] = useState<Moment[]>([])
  useEffect(() => {
    let alive = true
    const refresh = () => { load().then((m) => { if (alive) setMoments(m) }).catch(() => undefined) }
    refresh()
    window.addEventListener(EVENT, refresh)
    return () => { alive = false; window.removeEventListener(EVENT, refresh) }
  }, [])
  return moments
}

/** Moments déjà placés dans une année, dans l'ordre chronologique (vide tant que l'année n'est pas connue). */
export function useYearMoments(year: string | number | null | undefined, reloadKey = 0) {
  const [rows, setRows] = useState<YearMoment[]>([])
  useEffect(() => {
    const y = Number(year)
    if (!year || Number.isNaN(y)) { setRows([]); return }
    let alive = true
    get<YearMoment[]>(`/api/characters/moments/years/${y}`).then((r) => { if (alive) setRows(r) }).catch(() => { if (alive) setRows([]) })
    return () => { alive = false }
  }, [year, reloadKey])
  return rows
}

export async function createMomentName(label: string): Promise<Moment> {
  const m = await post<Moment>('/api/characters/moments', { label })
  invalidateMoments()
  return m
}

/** Date narrative d'un chapitre : clé de tri (année × 10 000 + place du moment dans cette année) ; le moment est créé et placé si besoin. */
export async function resolveNarrative(year: string, label: string, placeAfter?: string, atStart?: boolean): Promise<{ label: string | null; key: number | null }> {
  if (year.trim() === '') return { label: null, key: null }
  const r = await post<{ year: number; label: string | null; sortKey: number }>('/api/characters/moments/resolve', { year: Number(year), label: label || null, placeAfter: placeAfter || null, atStart: atStart || undefined })
  invalidateMoments()
  return { label: r.label ? `${r.label} ${r.year}` : String(r.year), key: r.sortKey }
}

/** Moment (nom) d'un chapitre, déduit du libellé de sa date narrative (« Début d'été 2007 »). */
export function momentOfNarrative(narrativeLabel: string | null | undefined, year: string): string {
  if (!narrativeLabel || !year) return ''
  return narrativeLabel.endsWith(year) ? narrativeLabel.slice(0, narrativeLabel.length - year.length).trim() : ''
}
