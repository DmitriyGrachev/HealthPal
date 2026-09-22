import { useCallback, useEffect, useRef, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { journalDate } from '../../lib/journalDate'
import { Link } from 'react-router-dom'
import { useSession } from '../../app/SessionProvider'
import { ContextDialog } from '../../components/ContextDialog'
import { api, errorMessage } from '../../lib/api'
import { usePersonalRefresh } from '../../lib/personalRefresh'
import { useShortcuts } from '../routines/useShortcuts'
import { ShortcutsPanel, ShortcutStatus, SaveTemplateDialog } from '../routines/ShortcutsPanel'
import { FoodEditor } from './FoodEditor'
import { MealEditor } from './MealEditor'
import { NutritionImport } from './NutritionImport'
import { FatSecretPanel } from './FatSecretPanel'
import { useNutritionCommand } from './useNutritionCommand'
import { emptyLine, format, numberSources, todayIn, unitNames, type Command, type Food, type Meal, type MealDraft, type NutritionDay, type Receipt } from './types'
import '../../styles/nutrition.css'

export function NutritionPage() {
  const { settings, session } = useSession()
  return <Journal key={session!.owner.id + '.' + session!.owner.lifecycleEpoch} zone={settings!.timeZone} />
}
function Journal({ zone }: { zone: string }) {
  const [params] = useSearchParams()
  const [date, setDate] = useState(() => journalDate(params.get('date'), todayIn(zone))), [day, setDay] = useState<NutritionDay>(), [foods, setFoods] = useState<Food[]>([])
  const [query, setQuery] = useState(''), [catalog, setCatalog] = useState<Food[]>([]), [loadError, setLoadError] = useState(''), [catalogError, setCatalogError] = useState('')
  const [editor, setEditor] = useState<{ draft: MealDraft; meal?: Meal } | undefined>(() => params.get('action') === 'add' ? { draft: { date, title: 'Приём пищи', note: null, lines: [emptyLine()] } } : undefined), [foodEditor, setFoodEditor] = useState<{ food?: Food }>()
  const shortcuts = useShortcuts(), [template, setTemplate] = useState<MealDraft>()
  const [deleting, setDeleting] = useState<{ meal?: Meal; food?: Food }>(), [receipt, setReceipt] = useState<Receipt>()
  const command = useNutritionCommand(), generation = useRef(0)
  const refresh = useCallback(async () => {
    const current = ++generation.current
    try { const [nextDay, nextFoods] = await Promise.all([api.get<NutritionDay>('/nutrition/days/' + date), api.get<Food[]>('/nutrition/foods')]); if (current === generation.current) { setDay(nextDay); setFoods(nextFoods); setLoadError('') } }
    catch (e) { if (current === generation.current) setLoadError(errorMessage(e)) }
  }, [date])
  useEffect(() => { void refresh(); return () => { generation.current++ } }, [refresh])
  usePersonalRefresh(refresh)
  useEffect(() => {
    let active = true
    const timer = setTimeout(() => { void api.get<Food[]>('/nutrition/foods?q=' + encodeURIComponent(query)).then(value => { if (active) { setCatalog(value); setCatalogError('') } }).catch(e => { if (active) setCatalogError(errorMessage(e)) }) }, query ? 200 : 0)
    return () => { active = false; clearTimeout(timer) }
  }, [query, foods])
  const blocked = command.busy || Boolean(command.pending) || shortcuts.busy || Boolean(shortcuts.pending), visible = day?.date === date ? day : undefined
  async function saved(value: Receipt | undefined) {
    if (value) { setReceipt(value); setEditor(undefined); setFoodEditor(undefined); setDeleting(undefined); if (value.date) setDate(value.date) }
    await refresh()
  }
  async function submit(value: Command) { await saved(await command.submit(value)) }
  function close() { if (!command.busy) { setEditor(undefined); setFoodEditor(undefined); setDeleting(undefined) } }
  const feedback = <>{command.error ? <p className="request-status error" role="alert">{command.error}</p> : null}
    {command.pending ? <div className="request-status" role="status"><p>Сохранение пока не подтверждено. Проверка повторит ту же команду без дублей.</p><button className="button" disabled={command.busy} onClick={() => void savedFromRetry()}>Проверить сохранение</button></div> : null}</>
  async function savedFromRetry() { await saved(await command.retry()) }
  const currentMeal = editor?.meal ? visible?.meals.find(m => m.id === editor.meal!.id) ?? editor.meal : undefined
  const currentFood = foodEditor?.food ? foods.find(f => f.id === foodEditor.food!.id) ?? catalog.find(f => f.id === foodEditor.food!.id) ?? foodEditor.food : undefined
  return <section className="page nutrition-page">
    <Link className="text-button" to="/today">← Мой день</Link>
    <div className="context-heading"><div className="heading"><p className="eyebrow">Внимание к своему дню</p><h1>Питание</h1><p className="muted">Свои записи, понятные порции и честные итоги.</p></div>
      <button className="button primary" disabled={blocked} onClick={() => setEditor({ draft: { date, title: 'Приём пищи', note: null, lines: [emptyLine()] } })}>Добавить еду</button></div>
    <div className="nutrition-date"><label>День питания<input type="date" min="1900-01-01" max={todayIn(zone)} value={date} onChange={e => { if (e.target.value && e.target.validity.valid) setDate(e.target.value) }} /></label><button className="text-button" onClick={() => setDate(todayIn(zone))}>Сегодня</button></div>
    {!editor && !foodEditor && !deleting ? feedback : null}
    {!template ? <ShortcutStatus value={shortcuts} /> : null}
    {receipt ? <div className="request-status nutrition-feedback" role="status"><span>{receipt.action === 'UNDO' ? 'Изменение отменено.' : 'Изменение сохранено.'}</span>{receipt.undoable ? <button className="text-button" disabled={blocked} onClick={() => void submit({ action: 'UNDO', undoCommandId: receipt.commandId })}>Отменить изменение</button> : null}</div> : null}
    {loadError ? <div className="request-status error" role="alert"><p>{loadError}</p><button className="text-button" onClick={() => void refresh()}>Повторить загрузку</button></div> : null}
    {!visible ? <p role="status">Открываем дневник…</p> : <>
      <div className="nutrition-totals" aria-label="Итоги питания">{(['kcal', 'proteinG', 'fatG', 'carbsG'] as const).map(key => <div key={key}><span>{{ kcal: 'Ккал', proteinG: 'Белки, г', fatG: 'Жиры, г', carbsG: 'Углеводы, г' }[key]}</span><strong>{visible.totals.lineCount === visible.totals[key].missingLines ? '—' : format(visible.totals[key].knownTotal)}</strong><small>{visible.totals[key].missingLines ? 'Сумма известных · Неизвестно: ' + visible.totals[key].missingLines + ' из ' + visible.totals.lineCount : visible.totals.lineCount ? 'По записанным продуктам' : 'Нет записанных продуктов'}</small></div>)}</div>
      <div className="nutrition-complete"><p className="muted">{visible.complete ? 'Ты отметил день как полностью записанный.' : 'День записан частично. Итоги относятся только к внесённой еде.'}</p><button className="text-button" disabled={blocked || Boolean(loadError)} onClick={() => void submit({ action: 'SET_COMPLETE', date, complete: !visible.complete, expectedVersion: visible.version })}>{visible.complete ? 'Снять отметку полноты' : 'День записан полностью'}</button></div>
      {!visible.meals.length ? <div className="context-empty"><h2>Здесь появятся приёмы пищи</h2><p className="muted">Добавь продукт с этикетки, свою оценку или запись из личного CSV.</p></div> : <div className="meal-list">{visible.meals.map(meal => <article className="panel meal-card" key={meal.id}>
        <p className="eyebrow">{meal.origin === 'HEALTHPAL' ? 'HealthPal · своя запись' : 'Личный CSV · импорт'}</p><h2>{meal.draft.title}</h2>
        {meal.draft.lines.map((line, i) => <div className="meal-line" key={i}><div><strong>{line.food.name}</strong><p>{format(line.quantity)} {unitNames[line.unit]} · {numberSources[line.food.numberSource]}</p></div><span>{meal.lineTotals[i].kcal == null ? 'Ккал неизвестны' : format(meal.lineTotals[i].kcal) + ' ккал'}</span></div>)}
        {meal.draft.note ? <p className="meal-note">{meal.draft.note}</p> : null}
        <div className="actions"><button className="text-button" disabled={blocked} onClick={() => setEditor({ draft: { ...structuredClone(meal.draft), date } })}>Повторить</button><button className="text-button" disabled={blocked} onClick={() => setTemplate(meal.draft)}>Сохранить шаблон</button>
          {meal.origin === 'HEALTHPAL' ? <><button className="text-button" disabled={blocked || Boolean(loadError)} onClick={() => setEditor({ draft: meal.draft, meal })}>Изменить</button><button className="text-button danger" disabled={blocked} onClick={() => setDeleting({ meal })}>Удалить</button></> : <span className="field-help">Изменения — через обновление исходного CSV.</span>}</div>
      </article>)}</div>}
    </>}
    <FatSecretPanel date={date} ownVersion={visible?.version} />
    <ShortcutsPanel value={shortcuts} kind="meal" today={todayIn(zone)} open={params.get('action') === 'repeat'} onApply={value => { if (value.meal) setEditor({ draft: value.meal }) }} />
    <details className="panel nutrition-catalog"><summary>Мои продукты</summary><div className="form-stack"><p className="muted">Сохрани часто используемые продукты. В приём пищи копируется состав на момент записи.</p><label>Поиск своих продуктов<input type="search" maxLength={100} value={query} onChange={e => setQuery(e.target.value)} /></label>
      <button className="button" disabled={blocked} onClick={() => setFoodEditor({})}>Добавить продукт</button>
      {catalogError ? <p className="request-status error" role="alert">{catalogError}</p> : null}
      {catalog.length ? catalog.map(food => <div className="food-row" key={food.id}><div><strong>{food.spec.name}</strong><p className="field-help">{format(food.spec.macros.kcal)} ккал / {format(food.spec.basisQuantity)} {unitNames[food.spec.basisUnit]}</p></div><div className="actions"><button className="text-button" disabled={blocked} onClick={() => void shortcuts.submit({ action: 'SET_FAVORITE', foodId: food.id, favorite: !shortcuts.foods.some(f => f.food.id === food.id && f.favorite) })}>{shortcuts.foods.some(f => f.food.id === food.id && f.favorite) ? 'Убрать из избранного ' : 'В избранное '}{food.spec.name}</button><button className="text-button" disabled={blocked} onClick={() => setFoodEditor({ food })}>Изменить {food.spec.name}</button><button className="text-button danger" disabled={blocked} onClick={() => setDeleting({ food })}>Удалить {food.spec.name}</button></div></div>) : <p className="muted">Продуктов пока нет или они не найдены.</p>}
      <p className="field-help">Показаны до 50 последних подходящих продуктов.</p></div></details>
    <NutritionImport key={receipt?.action === 'IMPORT' ? receipt.commandId : 'import'} open={params.get('action') === 'import'} blocked={blocked} onConfirm={async value => { await saved(await command.importFile(value)) }} />
    {template ? <SaveTemplateDialog value={shortcuts} meal={template} onClose={() => setTemplate(undefined)} /> : null}
    {editor ? <ContextDialog title={editor.meal ? 'Изменить еду' : 'Добавить еду'} onClose={close}>{feedback}<MealEditor initial={currentMeal?.draft || editor.draft} meal={currentMeal} foods={[...new Map([...shortcuts.foods.map(f => f.food), ...foods].map(f => [f.id, f])).values()]} favoriteIds={shortcuts.foods.filter(f => f.favorite).map(f => f.food.id)} busy={blocked} onClose={close} onSave={async (meal, version) => { await submit({ action: editor.meal ? 'UPDATE_MEAL' : 'CREATE_MEAL', ...(editor.meal ? { targetId: editor.meal.id, expectedVersion: version } : {}), meal }) }} /></ContextDialog> : null}
    {foodEditor ? <ContextDialog title={foodEditor.food ? 'Изменить продукт' : 'Добавить продукт'} onClose={close}>{feedback}<FoodEditor food={currentFood} busy={blocked} onClose={close} onSave={async (food, version) => { await submit({ action: foodEditor.food ? 'UPDATE_FOOD' : 'CREATE_FOOD', ...(foodEditor.food ? { targetId: foodEditor.food.id, expectedVersion: version } : {}), food }) }} /></ContextDialog> : null}
    {deleting ? <ContextDialog title="Удалить запись?" onClose={close}><div className="form-stack">{feedback}<p>{deleting.food ? 'Продукт исчезнет из каталога. Сохранённые приёмы пищи останутся прежними.' : 'Приём пищи исчезнет из дневника и итогов дня.'} Изменение можно отменить.</p><button className="button danger" disabled={blocked} onClick={() => void submit({ action: deleting.food ? 'DELETE_FOOD' : 'DELETE_MEAL', targetId: (deleting.food || deleting.meal)!.id, expectedVersion: (deleting.food || deleting.meal)!.version })}>Подтвердить удаление</button></div></ContextDialog> : null}
  </section>
}
