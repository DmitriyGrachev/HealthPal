import type { MealDraft, Meal, Food } from '../nutrition/types'
import type { WorkoutDraft, WorkoutEntry } from '../workouts/types'
export type Template = { id: string; version: number; name: string; meal: Omit<MealDraft, 'date'> | null; workout: Omit<WorkoutDraft, 'date'> | null }
export type Draft = { meal: MealDraft | null; workout: WorkoutDraft | null }
export type FavoriteFood = { food: Food; favorite: boolean }
export type Recent = { meals: Meal[]; workouts: WorkoutEntry[]; fromDate: string; toDate: string }
export type ShortcutCommand = { action: 'SAVE_TEMPLATE' | 'DELETE_TEMPLATE' | 'SET_FAVORITE'; targetId?: string; expectedVersion?: number; name?: string; meal?: Omit<MealDraft, 'date'>; workout?: Omit<WorkoutDraft, 'date'>; foodId?: string; favorite?: boolean }
