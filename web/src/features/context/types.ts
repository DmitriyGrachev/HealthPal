export interface Definition { key: string; label: string; kind: string; multiple: boolean; maxLength: number }
export interface Fact {
  entryId: string; entryVersion: number; key: string; label: string; kind: string; segmentId: string
  claimId: number; sourceVersion: number; value: string; fromDate: string; untilDateExclusive: string | null
  timeZone: string; untilTimeZone: string; validFrom: string; validUntil: string | null; recordedAt: string
  origin: string; originNoteId: number | null
}
export interface Goal { id: number; name: string; type: string; metric: string; minimum: number | null; maximum: number | null
  unit: string | null; deadline: string | null; status: string; primary: boolean; version: number; supersededGoalId: number | null
  validFrom: string | null; validUntil: string | null; startKnown: boolean }
export interface Receipt { operationId: string; commandId: string; entryId?: string; action: string; outcome?: string
  beforeVersion: number; afterVersion: number; committedAt: string; undoEligibleAtCommit: boolean; beforeClaims?: number[]
  afterClaims?: number[]; goalId?: number; previousGoalId?: number }
export interface Note { id: number; content: string; relatedDate: string; recordedAt: string | null }
export interface Snapshot { scope: string; timeZone: string; assembledAt: string; fromDate: string; toDate: string
  facts: Fact[]; requiredConstraints: Fact[]; events: Fact[]; plannedChanges: Fact[]; goals: Goal[]
  nextValidityBoundary: string | null; snapshotVersion: string; missingness: string[]
  legacyProfile: { heightCm: number | null; weightKg: number | null; weightDate: string | null; age: number | null; gender: string | null; previousGoal: string | null } | null }
export interface Details { id: string; version: number; segments: Fact[]; latestOperation: Receipt | null }
export interface History { operations: Receipt[]; revisions: Fact[]; nextCursor: number | null }
export type Action = 'CREATE' | 'CHANGE' | 'CORRECT' | 'RETIRE'
export type Submit = (kind: 'fact' | 'goal', path: string, body: Record<string, unknown>, remove?: { id: string; version: number }) => Promise<Receipt>
export function dayInZone(zone: string) {
  return new Intl.DateTimeFormat('en-CA', { timeZone: zone, year: 'numeric', month: '2-digit', day: '2-digit' }).format(new Date())
}
export function shiftDay(day: string, amount: number) {
  const date = new Date(day + 'T12:00:00Z'); date.setUTCDate(date.getUTCDate() + amount); return date.toISOString().slice(0, 10)
}
export function period(f: Pick<Fact, 'fromDate' | 'untilDateExclusive'>) {
  return 'С ' + f.fromDate + (f.untilDateExclusive ? ' по ' + shiftDay(f.untilDateExclusive, -1) : ' · без даты окончания')
}
export const actionLabels: Record<string, string> = { CREATE: 'Добавлено', CHANGE: 'Изменилось с даты', CORRECT: 'Исправление ошибки', RETIRE: 'Завершено', UNDO: 'Отмена изменения', CHOOSE: 'Выбрана цель', REPLACE: 'Замена цели', COMPLETE: 'Цель завершена' }
