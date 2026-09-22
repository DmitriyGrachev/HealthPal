import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { api, errorMessage } from '../../lib/api'
import { ContextDialog } from '../../components/ContextDialog'
import { period } from '../context/types'
import type { Fact } from '../context/types'
import type { ChatSourceRef } from './types'
type Source = { kind: 'FACT'; fact: Fact; changed: boolean } | { kind: 'GOAL'; changed: boolean; goal: { name: string; metric: string; minimum: number | null; maximum: number | null; unit: string; deadline: string | null } }
  | { kind: 'QUESTION'; changed: boolean; question: { id: number; title: string; problemStatement: string; currentDecision: { actionText: string; reason: string | null } | null; activeReview?: { localDate: string; localTime: string; timeZone: string } | null } }
  | { kind: 'JOURNAL_DAY'; changed: boolean; data: { date: string; nutrition: { complete: boolean; meals: { id: string; draft: { title: string } }[] }; workouts: { entries: { key: string; origin: string; draft: { title: string } }[] } } }
  | { kind: 'FOOD_CATALOG'; changed: boolean; data: { foods: { id: string; spec: { name: string } }[] } }
  | { kind: 'JOURNAL_SCOPE'; changed: boolean; data: { fatSecretConnected: boolean } }
  | { kind: 'JOURNAL_PERIOD'; changed: boolean; data: { fromDate: string; toDate: string; timeZone: string; fingerprint: string; summary: { nutrition: { meals: number; completeDays: number }; training: { sessions: number } } } }
export function ChatSourceDrawer({ source: ref, onClose }: { source: ChatSourceRef; onClose: () => void }) {
  const [source, setSource] = useState<Source>(), [error, setError] = useState('')
  useEffect(() => { let live = true
    void api.get<Source>('/conversations/' + ref.conversationId + '/turns/' + ref.turnId + '/sources/' + ref.alias)
      .then(result => { if (live) setSource(result) }).catch(e => { if (live) setError(errorMessage(e)) })
    return () => { live = false }
  }, [ref.conversationId, ref.turnId, ref.alias])
  return <ContextDialog title="Основание ответа" onClose={onClose} drawer>
    {error ? <p role="alert">{error}</p> : !source ? <p>Загружаем источник…</p> : <div className="form-stack">
      {source.changed ? <p className="stale-context">{source.kind === 'FACT' ? 'Запись исправлена. Здесь показана использованная версия.' : 'Сведения изменились. Здесь показано текущее состояние; прежний ответ не переписывался.'}</p> : null}
      {source.kind === 'FACT' ? <><h3>{source.fact.label}</h3><p className="source-value">{source.fact.value}</p>
        <p>{period(source.fact)}</p><p className="muted">Со слов владельца · {source.fact.timeZone}</p></> :
        source.kind === 'QUESTION' ? <><h3>{source.question.title}</h3><p>{source.question.problemStatement}</p>
          {source.question.currentDecision ? <><strong>Собственный выбор</strong><p>{source.question.currentDecision.actionText}</p><p>{source.question.currentDecision.reason}</p></> : null}
          {source.question.activeReview ? <p>Вернуться к вопросу: {source.question.activeReview.localDate} · {source.question.activeReview.localTime.slice(0, 5)} · {source.question.activeReview.timeZone}</p> : null}
          <Link className="text-button" to={'/questions/' + source.question.id}>Открыть вопрос</Link></> :
        source.kind === 'GOAL' ? <><h3>{source.goal.name}</h3><p>{source.goal.metric}: {source.goal.minimum ?? '—'} — {source.goal.maximum ?? '—'} {source.goal.unit}</p>
          {source.goal.deadline ? <p>Срок: {source.goal.deadline}</p> : null}</> :
        source.kind === 'JOURNAL_DAY' ? <><h3>Журналы · {source.data.date}</h3><p>Питание: {source.data.nutrition.complete ? 'день отмечен полным' : 'полнота не подтверждена'}.</p>
          <ul>{source.data.nutrition.meals.map(meal => <li key={meal.id}>{meal.draft.title}</li>)}{source.data.workouts.entries.map(entry => <li key={entry.key}>{entry.draft.title} · {entry.origin}</li>)}</ul>
          <p className="field-help">Отсутствие записи не означает, что еды или тренировки не было.</p><Link to={'/nutrition?date=' + source.data.date}>Открыть питание</Link><Link to={'/workouts?date=' + source.data.date}>Открыть тренировки</Link></> :
        source.kind === 'FOOD_CATALOG' ? <><h3>Собственные продукты</h3><p>Показано до 50 продуктов.</p><ul>{source.data.foods.map(food => <li key={food.id}>{food.spec.name}</li>)}</ul><Link to="/nutrition">Открыть каталог</Link></> :
        source.kind === 'JOURNAL_PERIOD' ? <><h3>Обзор {source.data.fromDate} — {source.data.toDate}</h3><p>Еда: {source.data.summary.nutrition.meals} записей, полных дней: {source.data.summary.nutrition.completeDays}. Тренировок: {source.data.summary.training.sessions}.</p><Link to={'/overview?from=' + source.data.fromDate + '&to=' + source.data.toDate}>Открыть текущий обзор</Link></> :
        <><h3>Внешнее питание</h3><p>{source.data.fatSecretConnected ? 'FatSecret подключён.' : 'FatSecret не подключён.'} Внешний дневник доступен на экране питания.</p><Link to="/nutrition">Открыть питание</Link></>}
      <p className="field-help">Источник показывает сохранённые сведения. Связь между ними и предложением в ответе оценивает модель.</p>
    </div>}
  </ContextDialog>
}
