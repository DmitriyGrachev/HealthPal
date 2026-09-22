export type Unit = 'G' | 'ML' | 'PIECE' | 'SERVING'
export type NumberSource = 'LABEL' | 'MANUAL' | 'ESTIMATE'
export interface Macros { kcal: number | null; proteinG: number | null; fatG: number | null; carbsG: number | null }
export interface FoodSpec { name: string; basisQuantity: number; basisUnit: Unit; basisWeightGrams: number | null; macros: Macros; numberSource: NumberSource }
export interface MealLine { food: FoodSpec; quantity: number; unit: Unit; unitWeightGrams: number | null }
export interface MealDraft { date: string; title: string; note: string | null; lines: MealLine[] }
export interface Food { id: string; version: number; spec: FoodSpec }
export interface Meal { id: string; version: number; origin: 'HEALTHPAL' | 'USER_FILE'; importId: string | null; externalId: string | null; draft: MealDraft; lineTotals: Macros[] }
export interface Nutrient { knownTotal: number; missingLines: number }
export interface NutritionDay { date: string; version: number; complete: boolean; meals: Meal[]; totals: { kcal: Nutrient; proteinG: Nutrient; fatG: Nutrient; carbsG: Nutrient; mealCount: number; lineCount: number } }
export interface Command { commandId?: string; action: 'CREATE_MEAL' | 'UPDATE_MEAL' | 'DELETE_MEAL' | 'CREATE_FOOD' | 'UPDATE_FOOD' | 'DELETE_FOOD' | 'SET_COMPLETE' | 'UNDO'; targetId?: string; expectedVersion?: number; meal?: MealDraft; food?: FoodSpec; date?: string; complete?: boolean; undoCommandId?: string }
export interface Receipt { commandId: string; action: string; targetId: string | null; afterVersion: number; date: string | null; undoable: boolean }
export interface Batch { id: string; version: number; active: boolean; identified: boolean; rowCount: number; createdAt: string }
export interface Preview { fileHash: string; stateHash: string; identified: boolean; alreadyImported: boolean; needsDecision: boolean; rows: { number: number; externalId: string | null; draft: MealDraft; totals: Macros }[]; errors: { number: number; message: string }[]; batches: Batch[] }
export interface Confirmation { commandId?: string; csv: string; stateHash: string; mode: 'ADD' | 'REPLACE' | null; replaceImportId: string | null }
export type Pending = { path: '/commands'; body: Command } | { path: '/imports/confirm'; body: Confirmation }
export const unitNames: Record<Unit, string> = { G: 'г', ML: 'мл', PIECE: 'шт.', SERVING: 'порц.' }
export const numberSources: Record<NumberSource, string> = { LABEL: 'Этикетка', MANUAL: 'Свой ввод', ESTIMATE: 'Оценка' }
export const format = (value: number | null) => value == null ? 'не указано' : new Intl.NumberFormat('ru-RU', { maximumFractionDigits: 3 }).format(value)
export const emptyFood = (): FoodSpec => ({ name: '', basisQuantity: 100, basisUnit: 'G', basisWeightGrams: null, macros: { kcal: null, proteinG: null, fatG: null, carbsG: null }, numberSource: 'MANUAL' })
export const emptyLine = (): MealLine => ({ food: emptyFood(), quantity: 100, unit: 'G', unitWeightGrams: null })
export function todayIn(zone: string) { const parts = new Intl.DateTimeFormat('en', { timeZone: zone, year: 'numeric', month: '2-digit', day: '2-digit' }).formatToParts(new Date()); return ['year', 'month', 'day'].map(type => parts.find(p => p.type === type)!.value).join('-') }
