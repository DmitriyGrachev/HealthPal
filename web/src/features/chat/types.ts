export interface ChatScope { scope: 'NOW' | 'PERIOD'; fromDate: string | null; toDate: string | null }
export interface Submission { clientRequestId: string; text: string; context: ChatScope }
export interface Conversation { id: string; title: string; archivedAt: string | null; createdAt: string; updatedAt: string }
export interface ConversationPage { items: Conversation[]; nextCursor: string | null }
export interface Answer { blocks: { kind: string; text: string; sourceAliases: string[] }[]; usedSourceAliases: string[] }
export interface ActionCard {
  id: string; tool: string; status: string; label: string; value: string | null; fromDate: string | null
  untilDateExclusive: string | null; timeZone: string | null; details: string[]; errorCode: string | null; canUndo: boolean; needsClarification: boolean
  resource?: { kind: 'QUESTION'; id: number } | { kind: 'MEAL' | 'WORKOUT'; key: string; date: string } | null
}
export interface Turn {
  id: string; conversationId: string; ordinal: number; clientRequestId: string
  status: 'QUEUED' | 'RUNNING' | 'WAITING_INPUT' | 'COMPLETED' | 'FAILED' | 'CANCELLED'
  text: string; answer: Answer | null; context: ChatScope; timeZone: string; errorCode: string | null
  createdAt: string; finishedAt: string | null; freshness: 'CURRENT' | 'STALE' | 'REDACTED'
  sources: { alias: string; kind: string; label: string }[]; contextOmitted: boolean; redacted: boolean; historyOmitted: boolean
  continuationVersion: number; pendingPrompt: string | null; actions: ActionCard[]; clarifications: string[]
}
export interface ChatSourceRef { conversationId: string; turnId: string; alias: string }
export const currentScope: ChatScope = { scope: 'NOW', fromDate: null, toDate: null }
export function isRunning(turn: Turn) { return turn.status === 'QUEUED' || turn.status === 'RUNNING' }
export function isActive(turn: Turn) { return isRunning(turn) || turn.status === 'WAITING_INPUT' }
export function clearChatDrafts() {
  try { for (const key of Object.keys(sessionStorage)) if (key.startsWith('healthpal.chat.v1.') || key.startsWith('healthpal.questions.v1.') || key.startsWith('healthpal.workouts.v1.') || key.startsWith('healthpal.nutrition.v1.') || key.startsWith('healthpal.routines.v1.')) sessionStorage.removeItem(key) }
  catch { /* Storage can be unavailable; logout must still complete. */ }
}
