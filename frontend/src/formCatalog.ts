import { TECHNIQUE_CATEGORY_LABEL, type RegistryType } from './types'
import type { Field } from './components/EditForm'

const bool = [{ value: 'false', label: 'Non' }, { value: 'true', label: 'Oui' }]

/** Champs par défaut des registres : source unique, utilisée par les formulaires (Registry) et par l'écran de personnalisation. */
export const REGISTRY_FIELDS: Record<RegistryType, Field[]> = {
  weapons: [
    { key: 'name', label: 'Nom', required: true }, { key: 'weaponType', label: 'Type', suggest: 'weapons.weaponType' }, { key: 'material', label: 'Matériau', suggest: 'weapons.material' }, { key: 'origin', label: 'Origine', suggest: 'weapons.origin' },
    { key: 'creator', label: 'Créateur', suggest: 'weapons.creator' }, { key: 'appearance', label: 'Apparence', type: 'textarea' }, { key: 'description', label: 'Description', type: 'textarea' },
    { key: 'properties', label: 'Propriétés', type: 'textarea' }, { key: 'specialAbilities', label: 'Capacités spéciales', type: 'textarea' }, { key: 'limitations', label: 'Limitations', type: 'textarea' },
  ],
  powers: [
    { key: 'name', label: 'Nom', required: true }, { key: 'domain', label: 'Domaine', suggest: 'powers.domain' }, { key: 'origin', label: 'Origine', suggest: 'powers.origin' },
    { key: 'nature', label: 'Nature', type: 'select', options: [{ value: 'PASSIF', label: 'Passif' }, { value: 'ACTIF', label: 'Actif' }] },
    { key: 'description', label: 'Description', type: 'textarea' }, { key: 'conditions', label: 'Conditions d’utilisation', type: 'textarea' },
    { key: 'limitations', label: 'Limitations', type: 'textarea' }, { key: 'effects', label: 'Effets', type: 'textarea' },
  ],
  techniques: [
    { key: 'name', label: 'Nom', required: true },
    { key: 'category', label: 'Catégorie', type: 'select', options: Object.entries(TECHNIQUE_CATEGORY_LABEL).map(([value, label]) => ({ value, label })) },
    { key: 'dangerLevel', label: 'Dangerosité (0 à 5)', type: 'number' }, { key: 'isUltimate', label: 'Technique ultime', type: 'select', required: true, options: bool },
    { key: 'description', label: 'Description', type: 'textarea' }, { key: 'effects', label: 'Effets', type: 'textarea' }, { key: 'conditions', label: 'Conditions', type: 'textarea' },
    { key: 'limitations', label: 'Limitations', type: 'textarea' }, { key: 'drawbacks', label: 'Contrecoups', type: 'textarea' },
  ],
  specialties: [{ key: 'name', label: 'Nom', required: true }, { key: 'description', label: 'Description', type: 'textarea' }],
}

export const REGISTRY_ENTITY: Record<RegistryType, string> = { weapons: 'WEAPON', powers: 'POWER', techniques: 'TECHNIQUE', specialties: 'SPECIALTY' }

export type CatalogField = { key: string; label: string; required?: boolean; /** accepte une liste de propositions fixes (champ texte libre) */ listable?: boolean; note?: string }
export type FormDef = { label: string; fields: CatalogField[] }

const of = (fields: Field[]): CatalogField[] => fields.map((f) => ({
  key: f.key, label: f.label, required: f.required, listable: (f.type === undefined || f.type === 'text') && f.key !== 'name',
}))

/**
 * Formulaires personnalisables et leurs champs par défaut. Seuls ceux qui lisent réellement la configuration y figurent :
 * ajouter un formulaire ici sans le brancher ferait croire à un réglage sans effet.
 */
export const FORMS: Record<string, FormDef> = {
  WEAPON: { label: 'Armes et objets', fields: of(REGISTRY_FIELDS.weapons) },
  POWER: { label: 'Pouvoirs', fields: of(REGISTRY_FIELDS.powers) },
  TECHNIQUE: { label: 'Techniques', fields: of(REGISTRY_FIELDS.techniques) },
  SPECIALTY: { label: 'Spécialités', fields: of(REGISTRY_FIELDS.specialties) },
  CHARACTER: {
    label: 'Fiche de personnage (informations)',
    fields: [
      { key: 'gender', label: 'Genre', listable: true }, { key: 'species', label: 'Espèce ou nature', listable: true }, { key: 'origin', label: 'Nationalité ou origine', listable: true },
      { key: 'birthYear', label: 'Année de naissance' }, { key: 'importance', label: 'Importance', required: true }, { key: 'description', label: 'Description générale' },
      { key: 'familyNote', label: 'Famille mortelle et fratrie' },
      { key: 'divineParent', label: 'Parent divin (section de la fiche)', note: 'Propre à certains univers : masquez-le là où il n’a pas de sens.' },
    ],
  },
  ORGANIZATION: {
    label: 'Organisations',
    fields: [
      { key: 'name', label: 'Nom', required: true }, { key: 'orgType', label: 'Type', required: true }, { key: 'symbol', label: 'Symbole' }, { key: 'parentOrgId', label: 'Organisation parente' },
      { key: 'description', label: 'Description' }, { key: 'founded', label: 'Année de création' }, { key: 'dissolved', label: 'Année de dissolution' },
    ],
  },
}
