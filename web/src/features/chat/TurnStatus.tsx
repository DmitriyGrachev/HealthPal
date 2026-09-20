import { ApiError, errorMessage } from '../../lib/api'
import { isRunning } from './types'
import type { Turn } from './types'
export function TurnStatus({ turn, onCancel, onRetry, canRetry }: { turn: Turn; onCancel: () => void; onRetry: () => void; canRetry: boolean }) {
  if (isRunning(turn)) return <div className="turn-status"><span role="status">Готовлю ответ…</span><button className="text-button" onClick={onCancel}>Остановить</button></div>
  if (turn.status === 'CANCELLED') return <p className="muted">Подготовка ответа отменена.</p>
  if (turn.redacted) return <p className="muted">Ответ удалён вместе с его основанием.</p>
  if (turn.errorCode === 'EXPLANATION_UNAVAILABLE') return <p className="field-help">Результаты изменений сохранены выше. Пояснение модели сейчас недоступно.</p>
  if (turn.status === 'FAILED') return <div className="turn-status error"><p>{errorMessage(new ApiError({ code: turn.errorCode || 'MODEL_UNAVAILABLE', message: 'Не удалось подготовить ответ.', status: 409 }))}</p>
    <button className="text-button" disabled={!canRetry} onClick={onRetry}>Попробовать снова</button></div>
  return null
}
