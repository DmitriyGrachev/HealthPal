export interface Review {
  id: number; questionId: number; questionTitle: string; questionStatus: string; questionVersion: number; decisionId: number | null
  dueAt: string; localDate: string; localTime: string; timeZone: string; utcOffset: string; status: 'SCHEDULED' | 'COMPLETED' | 'CANCELLED'
  dueState: 'UPCOMING' | 'DUE' | 'OVERDUE' | 'COMPLETED' | 'CANCELLED'; version: number; resultNote: string | null; createdAt: string; updatedAt: string; completedAt: string | null
}
export interface Today { asOf: string; timeZone: string; dueReview: Review | null; nextReview: Review | null; openQuestion: import('../questions/types').Question | null; scheduledCount: number }
