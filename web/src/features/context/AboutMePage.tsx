import { useState } from 'react'
import { Link } from 'react-router-dom'
import { useSession } from '../../app/SessionProvider'
import { errorMessage } from '../../lib/api'
import { ContextDialog } from '../../components/ContextDialog'
import { SourceDrawer } from '../../components/SourceDrawer'
import { FactEditor } from './FactEditor'
import { FactHistory } from './FactHistory'
import { FactCatalog } from './FactCatalog'
import { GoalEditor } from './GoalEditor'
import { GoalHistory } from './GoalHistory'
import { LegacyNotePicker } from './LegacyNotePicker'
import { usePersonalContext } from './usePersonalContext'
import { dayInZone, period } from './types'
import type { Action, Fact, Goal, Note } from './types'

type Panel = { type: 'source' | 'history' | 'forget'; fact: Fact; commandId: string }
  | { type: 'notes' | 'goals' | 'catalog' } | { type: 'complete'; goal: Goal; commandId: string }

export function AboutMePage() {
  const { session, settings } = useSession()
  const zone = settings!.timeZone, today = dayInZone(zone)
  const [tab, setTab] = useState<'now' | 'planned' | 'past'>('now')
  const [from, setFrom] = useState(today), [to, setTo] = useState(today)
  const [editor, setEditor] = useState<{ action: Action; fact?: Fact; note?: Note; append?: boolean }>()
  const [goalEditor, setGoalEditor] = useState<{ goal?: Goal }>()
  const [panel, setPanel] = useState<Panel>(), [panelError, setPanelError] = useState('')
  const context = usePersonalContext(session!.owner.id, zone, tab === 'past' ? '?fromDate=' + from + '&toDate=' + to : '')
  const { data, definitions, loading, error, notice, busy, pending, submit } = context
  const facts = data ? tab === 'planned' ? data.plannedChanges.filter(f => f.kind !== 'EVENT') : [...data.requiredConstraints, ...data.facts] : []
  const events = data ? tab === 'planned' ? data.plannedChanges.filter(f => f.kind === 'EVENT') : data.events : []
  const goal = data?.goals.find(g => g.primary && g.status === 'ACTIVE')
  const locked = busy || Boolean(pending)
  const open = (value: Panel) => { setPanelError(''); setPanel(value) }
  const card = (fact: Fact) => <article className="panel fact-card" data-testid="fact-card" key={fact.segmentId}>
    <span className="fact-kicker">{fact.label}</span><h3>{fact.value}</h3>
    <p className="fact-period">{fact.kind === 'EVENT' ? fact.fromDate : period(fact)}</p>
    <p className="fact-provenance">Со слов владельца{fact.timeZone !== zone || fact.untilTimeZone !== zone ? ' · начало: ' + fact.timeZone + ', окончание: ' + fact.untilTimeZone : ''}</p>
    <div className="actions">{fact.kind !== 'EVENT' ? <button className="text-button" disabled={locked} onClick={() => setEditor({ action: 'CHANGE', fact })}>Изменилось с даты</button> : null}
      <button className="text-button" onClick={() => open({ type: 'source', fact, commandId: '' })}>Источник</button>
      <button className="text-button" onClick={() => open({ type: 'history', fact, commandId: '' })}>История</button></div>
    <details className="fact-more"><summary>Ещё действия</summary><div className="actions subtle-actions">
      <button className="text-button" disabled={locked} onClick={() => setEditor({ action: 'CORRECT', fact })}>Исправить ошибку</button>
      {fact.kind !== 'EVENT' ? <button className="text-button" disabled={locked} onClick={() => setEditor({ action: 'RETIRE', fact })}>Больше не актуально</button> : null}
      <button className="text-button danger" disabled={locked} onClick={() => open({ type: 'forget', fact, commandId: crypto.randomUUID() })}>Удалить из памяти</button>
    </div></details>
  </article>
  return <section className="page context-page">
    <div className="context-heading"><div className="heading"><span className="eyebrow">Личная память</span><h1>Обо мне</h1><p className="muted">Что важно учитывать сейчас — и как это менялось.</p></div>
      <button className="button primary" disabled={!definitions.length || locked} onClick={() => setEditor({ action: 'CREATE' })}>Добавить сведения</button></div>
    {notice ? <p className="request-status" role="status">{notice}</p> : null}
    {pending ? <div className="request-status">{busy ? 'Сохраняем изменение…' : 'Результат последнего сохранения пока неизвестен.'}<div className="actions"><button className="text-button" disabled={busy} onClick={() => void context.checkPending()}>Проверить сохранение</button>{context.canRetry ? <button className="text-button" disabled={busy} onClick={() => void context.retryPending()}>Повторить ту же команду</button> : null}</div></div> : null}
    <div className="section-heading"><h2>Личные сведения</h2><div className="context-tabs" aria-label="Период сведений">
      {([['now', 'Сейчас'], ['planned', 'Запланировано'], ['past', 'Прошлое']] as const).map(([value, label]) => <button key={value} aria-pressed={tab === value} onClick={() => setTab(value)}>{label}</button>)}
    </div></div>
    {tab === 'past' ? <div className="date-fields period-filter"><label>Начало периода<input type="date" required value={from} onChange={e => setFrom(e.target.value)} /></label><label>Конец периода<input type="date" required min={from} value={to} onChange={e => setTo(e.target.value)} /></label></div> : null}
    {error ? <div className="request-status error" role="alert">{error} <button className="text-button" onClick={() => void context.reload()}>Повторить загрузку</button></div> : null}
    {loading ? <p className="muted">Загружаем сведения…</p> : null}
    {!loading && !error && data ? <>
      <section className="panel goal-panel"><div className="section-heading"><h2>{tab === 'past' ? 'Цели в выбранном периоде' : 'Основная цель'}</h2><button className="text-button" onClick={() => open({ type: 'goals' })}>История целей</button></div>
        {tab === 'past' ? data.goals.length ? data.goals.map((g, i) => <div className="historical-goal" key={g.id + ':' + i}><strong>{g.name}</strong><p className="muted">{g.validFrom ? 'С ' + new Date(g.validFrom).toLocaleString('ru-RU', { timeZone: zone }) : 'Начало неизвестно'}{g.validUntil ? ' до ' + new Date(g.validUntil).toLocaleString('ru-RU', { timeZone: zone }) : ' · действует'} · {zone}{!g.startKnown ? ' · точное начало неизвестно' : ''}</p></div>) : <p className="muted">В этом периоде нет сведений о цели.</p> : goal ? <>
          <h3>{goal.name}</h3>{goal.minimum !== null || goal.maximum !== null ? <p>{goal.minimum ?? '…'} — {goal.maximum ?? '…'} {goal.unit}</p> : null}
          {goal.deadline ? <p className="muted">Ориентир по сроку: {goal.deadline}</p> : null}
          <div className="actions"><button className="text-button" disabled={locked} onClick={() => setGoalEditor({ goal })}>Изменить цель</button><button className="text-button" disabled={locked} onClick={() => open({ type: 'complete', goal, commandId: crypto.randomUUID() })}>Завершить цель</button></div>
        </> : <><p className="muted">Выбери направление, которое сейчас для тебя важно.</p><button className="text-button" disabled={locked} onClick={() => setGoalEditor({})}>Выбрать цель</button></>}
        {data.missingness.includes('HISTORICAL_GOALS_INCOMPLETE') ? <p className="field-help">История старых целей неполная: точное начало их действия неизвестно.</p> : null}
      </section>
      {facts.length ? <div className="facts-grid">{facts.map(card)}</div> : <div className="context-empty"><h3>{tab === 'planned' ? 'Изменения пока не запланированы' : tab === 'past' ? 'В этом периоде сведений нет' : 'Начни с того, что важно сейчас'}</h3><p className="muted">Расписание, предпочтения, ограничения или обстоятельства жизни.</p></div>}
      <button className="text-button" onClick={() => open({ type: 'catalog' })}>Все записи и история</button>
      {tab === 'now' && data.plannedChanges.length ? <button className="upcoming" onClick={() => setTab('planned')}>Дальше: {data.plannedChanges[0].fromDate} · {data.plannedChanges[0].value} <span aria-hidden="true">→</span></button> : null}
      <div className="section-heading"><h2>{tab === 'now' ? 'События сегодня' : 'События периода'}</h2>{tab !== 'past' ? <button className="text-button" onClick={() => setTab('past')}>Выбрать период</button> : null}</div>
      {events.length ? <div className="facts-grid">{events.map(card)}</div> : <p className="muted">Событий нет.</p>}
      <details className="legacy-context"><summary>Ранее сохранённые данные</summary><div className="form-stack">
        <p className="muted">Актуальность старого профиля неизвестна. Эти данные показаны отдельно.</p>
        {data.legacyProfile ? <dl className="detail-list">
          <div><dt>Рост</dt><dd>{data.legacyProfile.heightCm ?? 'Не указан'}{data.legacyProfile.heightCm ? ' см' : ''}</dd></div>
          <div><dt>Последний вес</dt><dd>{data.legacyProfile.weightKg ?? 'Не указан'}{data.legacyProfile.weightKg ? ' кг' : ''}{data.legacyProfile.weightDate ? ' · ' + data.legacyProfile.weightDate : ''}</dd></div>
          <div><dt>Возраст в старом профиле</dt><dd>{data.legacyProfile.age ?? 'Не указан'}</dd></div>
          <div><dt>Пол в старом профиле</dt><dd>{data.legacyProfile.gender ?? 'Не указан'}</dd></div>
          {data.legacyProfile.previousGoal ? <div><dt>Прежняя цель</dt><dd>{data.legacyProfile.previousGoal}</dd></div> : null}
        </dl> : <p className="muted">Старый профиль не заполнен.</p>}
        <button className="text-button" disabled={locked} onClick={() => open({ type: 'notes' })}>Добавить из заметки</button>
      </div></details>
    </> : null}
    <div className="context-account"><span>{session!.owner.username} · {zone}</span><Link className="text-button" to="/settings">Настройки</Link></div>
    {editor ? <FactEditor {...editor} definitions={definitions} zone={zone} submit={submit} onClose={() => setEditor(undefined)} /> : null}
    {goalEditor ? <GoalEditor {...goalEditor} submit={submit} onClose={() => setGoalEditor(undefined)} /> : null}
    {panel?.type === 'source' ? <SourceDrawer fact={panel.fact} onClose={() => setPanel(undefined)} /> : null}
    {panel?.type === 'history' ? <FactHistory fact={panel.fact} submit={submit} onClose={() => setPanel(undefined)} /> : null}
    {panel?.type === 'goals' ? <GoalHistory submit={submit} onClose={() => setPanel(undefined)} /> : null}
    {panel?.type === 'catalog' ? <FactCatalog locked={locked} onClose={() => setPanel(undefined)} onHistory={fact => open({ type: 'history', fact, commandId: '' })} onResume={fact => { setPanel(undefined); setEditor({ action: 'CHANGE', fact, append: true }) }} onForget={fact => open({ type: 'forget', fact, commandId: crypto.randomUUID() })} /> : null}
    {panel?.type === 'notes' ? <LegacyNotePicker onClose={() => setPanel(undefined)} onSelect={note => { setPanel(undefined); setEditor({ action: 'CREATE', note }) }} /> : null}
    {panel?.type === 'forget' ? <ContextDialog title="Удалить из памяти" onClose={() => setPanel(undefined)}><div className="form-stack">
      <p>Будут удалены все периоды записи «{panel.fact.value}», история её изменений, поисковые копии и ответы AI, которые опирались на эту запись. Отменить удаление нельзя.</p><p className="muted">Твои сообщения, исходная заметка и уже созданные резервные копии останутся отдельно. Переписку можно удалить в разделе «Диалог».</p>
      {panelError ? <p className="request-status error" role="alert">{panelError}</p> : null}
      <button className="button danger" disabled={busy} onClick={async () => { try { await submit('fact', '/facts/' + panel.fact.entryId, { commandId: panel.commandId }, { id: panel.fact.entryId, version: panel.fact.entryVersion }); setPanel(undefined) } catch (e) { setPanelError(errorMessage(e)) } }}>Удалить все версии</button>
    </div></ContextDialog> : null}
    {panel?.type === 'complete' ? <ContextDialog title="Завершить цель" onClose={() => setPanel(undefined)}><div className="form-stack"><p>{panel.goal.name}</p><p className="muted">Цель останется в истории. Новую можно будет выбрать отдельно.</p>
      {panelError ? <p className="request-status error" role="alert">{panelError}</p> : null}<div className="actions">{([['ACHIEVED', 'Цель достигнута'], ['ABANDONED', 'Больше не следую']] as const).map(([outcome, label]) => <button key={outcome} className="button" disabled={busy || Boolean(pending)} onClick={async () => { try { await submit('goal', '/goals/' + panel.goal.id + '/completion', { commandId: panel.commandId, expectedGoalVersion: panel.goal.version, outcome }); setPanel(undefined) } catch (e) { setPanelError(errorMessage(e)) } }}>{label}</button>)}</div>
    </div></ContextDialog> : null}
  </section>
}
