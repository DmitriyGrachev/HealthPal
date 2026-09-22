export interface Nutrient { knownTotal: number; missingLines: number }
export interface Nutrients { kcal: Nutrient; proteinG: Nutrient; fatG: Nutrient; carbsG: Nutrient }
export interface Average { value: number | null; days: number }
export interface FoodSummary { meals: number; lines: number; recordedDays: number; completeDays: number; totals: Nutrients; kcalAverage: Average; proteinAverage: Average; fatAverage: Average; carbsAverage: Average; origins: Record<string, number> }
export interface Exercise { name: string; sets: number; reps: number; knownVolumeKg: number; unknownWeightSets: number }
export interface Training { sessions: number; sets: number; knownVolumeKg: number; unknownWeightSets: number; cardioSeconds: number; nativeSessions: number; importedSessions: number; excluded: number; exercises: Exercise[] }
export interface Overview { fromDate: string; toDate: string; timeZone: string; fingerprint: string; days: number; summary: { nutrition: FoodSummary; training: Training }; dayRows: { date: string; nutrition: { meals: number; lines: number; complete: boolean; values: Nutrients }; training: Training }[] }
export function shiftDate(date: string, days: number) { const value = new Date(date + 'T12:00:00Z'); value.setUTCDate(value.getUTCDate() + days); return value.toISOString().slice(0, 10) }
export function periodReference(data: Overview) { return { kind: 'JOURNAL_PERIOD' as const, entryId: null, segmentId: null, claimId: null, entryVersion: 0, sourceVersion: 0, scope: 'PERIOD' as const, fromDate: data.fromDate, toDate: data.toDate, timeZone: data.timeZone, fingerprint: data.fingerprint } }
