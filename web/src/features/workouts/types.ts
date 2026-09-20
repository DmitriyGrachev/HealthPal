export interface StrengthSet { reps: number; weightKg: number | null }
export interface Exercise { name: string; sets: StrengthSet[] }
export interface Cardio { name: string; durationSeconds: number; distance: number | null; distanceUnit: string | null }
export interface WorkoutDraft { date: string; title: string; note: string | null; exercises: Exercise[]; cardio: Cardio[] }
export interface WorkoutEntry { key: string; origin: string; editable: boolean; revision: string; contentVersion: number; draft: WorkoutDraft; counted: boolean; duplicateOf: string | null; reportedCalories: number | null }
export interface WorkoutDay { date: string; entries: WorkoutEntry[]; countedSessions: number; sets: number; knownVolumeKg: number; unknownWeightSets: number; cardioDurationSeconds: number }
export interface WorkoutCommand {
  commandId?: string; action: 'CREATE' | 'UPDATE' | 'DELETE' | 'SET_COUNTED' | 'UNDO'
  targetKey?: string; expectedRevision?: string; draft?: WorkoutDraft; counted?: boolean; duplicateOf?: string | null; undoCommandId?: string
}
export interface WorkoutReceipt { commandId: string; action: WorkoutCommand['action']; targetKey: string; afterRevision: string; appliedAt: string; undoable: boolean }
export interface ImportResult { status: string; importedCount: number; changedCount: number; skippedCount: number; warnings: { section: string; lineNumber: number; reason: string }[] }
export const number = (value: number) => new Intl.NumberFormat('ru-RU', { maximumFractionDigits: 2 }).format(value).replaceAll('\u00a0', ' ')
export function todayIn(zone: string) {
  const parts = new Intl.DateTimeFormat('en', { timeZone: zone, year: 'numeric', month: '2-digit', day: '2-digit' }).formatToParts(new Date())
  return ['year', 'month', 'day'].map(type => parts.find(p => p.type === type)!.value).join('-')
}
