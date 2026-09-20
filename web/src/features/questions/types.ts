export interface ContextReference { entryId: string; segmentId: string; claimId: number; entryVersion: number; sourceVersion: number; scope: 'NOW' | 'PERIOD'; fromDate: string | null; toDate: string | null }
export interface ReferenceView { reference: ContextReference; label: string | null; value: string | null; state: 'CURRENT' | 'CHANGED' | 'FORGOTTEN' | 'UNAVAILABLE' }
export interface Decision { id: number; questionId: number; actionKind: 'ACTION' | 'NO_CHANGE'; actionText: string; reason: string | null; decisionDate: string; timeZone: string; version: number; supersedesDecisionId: number | null; createdAt: string }
export interface Question { id: number; title: string; problemStatement: string; status: string; version: number; createdAt: string; updatedAt: string; currentDecision: Decision | null }
export interface QuestionDetails { question: Question; decisions: { decision: Decision; references: ReferenceView[] }[]; references: ReferenceView[]; conversations: string[] }
export interface Receipt { commandId: string; action: string; questionId: number; beforeVersion: number; afterVersion: number; decisionId: number | null; committedAt: string }
export const statusLabel: Record<string, string> = { OPEN: 'Открыт', RESOLVED: 'Завершён', ARCHIVED: 'В архиве', DRAFT_EXPERIMENT: 'Подготовка эксперимента', ACTIVE_EXPERIMENT: 'Эксперимент', AWAITING_REVIEW: 'Ждёт пересмотра' }
