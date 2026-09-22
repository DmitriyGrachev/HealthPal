import { useState } from 'react'
import { useNutritionStorageKey } from './useNutritionCommand'
import { FoodFields, UnitOptions } from './FoodEditor'
import { emptyLine, format, unitNames, numberSources, type MealDraft, type MealLine, type Meal, type Food, type Unit } from './types'
export function MealEditor({ initial, meal, foods, favoriteIds = [], busy, onSave, onClose }: {
  initial: MealDraft; meal?: Meal; foods: Food[]; favoriteIds?: string[]; busy: boolean; onSave: (value: MealDraft, version?: number) => Promise<void>; onClose: () => void
}) {
  const key = useNutritionStorageKey() + '.draft.meal.' + (meal?.id || 'new')
  const fresh = () => ({ draft: structuredClone(initial), version: meal?.version })
  const [form, setForm] = useState<{ draft: MealDraft; version?: number }>(() => { try { return JSON.parse(sessionStorage.getItem(key) || 'null') || fresh() } catch { return fresh() } })
  const draft = form.draft, stale = Boolean(meal && meal.version !== form.version)
  function change(value: MealDraft) { const next = { ...form, draft: value }; setForm(next); try { sessionStorage.setItem(key, JSON.stringify(next)) } catch { /* Draft remains in memory. */ } }
  function line(index: number, update: Partial<MealLine>) { change({ ...draft, lines: draft.lines.map((l, i) => i === index ? { ...l, ...update } : l) }) }
  function reset() { setForm(fresh()); try { sessionStorage.removeItem(key) } catch { /* Optional storage. */ } }
  return <form className="form-stack meal-editor" onSubmit={e => { e.preventDefault(); void onSave(draft, form.version) }}>
    {stale ? <div className="request-status"><p>Приём пищи уже изменился. Твой черновик сохранён.</p><button className="text-button" type="button" onClick={reset}>Загрузить актуальную запись</button></div> : null}
    {!meal ? <p className="field-help">Незавершённый ввод сохраняется в этой вкладке. Если здесь прежний черновик, кнопка ниже заменит его выбранной записью или шаблоном. <button className="text-button" type="button" disabled={busy} onClick={reset}>Начать новый черновик</button></p> : null}
    <fieldset className="form-stack" disabled={busy}>
      <div className="nutrition-fields"><label>Дата приёма пищи<input type="date" required value={draft.date} onChange={e => change({ ...draft, date: e.target.value })} /></label>
        <label>Название приёма пищи<input required maxLength={160} value={draft.title} onChange={e => change({ ...draft, title: e.target.value })} /></label></div>
      {draft.lines.map((l, index) => <section className="meal-line-editor form-stack" key={index}>
        <label>Из моих продуктов {index + 1}<select value="" onChange={e => { const selected = foods.find(f => f.id === e.target.value); if (selected) line(index, { food: structuredClone(selected.spec), quantity: selected.spec.basisQuantity, unit: selected.spec.basisUnit, unitWeightGrams: null }) }}>
          <option value="">Избранные, затем недавние продукты</option>{foods.map(f => <option key={f.id} value={f.id}>{favoriteIds.includes(f.id) ? '★ ' : ''}{f.spec.name}</option>)}</select></label>
        <label>Продукт {index + 1}<input required maxLength={250} value={l.food.name} onChange={e => line(index, { food: { ...l.food, name: e.target.value } })} /></label>
        <div className="nutrition-fields"><label>Количество {index + 1}<input type="number" required min={0.001} max={100000} step="0.001" value={l.quantity} onChange={e => line(index, { quantity: Number(e.target.value) })} /></label>
          <label>Единица порции {index + 1}<select value={l.unit} onChange={e => line(index, { unit: e.target.value as Unit, unitWeightGrams: null })}><UnitOptions /></select></label></div>
        <p className="field-help">На {format(l.food.basisQuantity)} {unitNames[l.food.basisUnit]}: {l.food.macros.kcal == null ? 'ккал не указаны' : format(l.food.macros.kcal) + ' ккал'} · {numberSources[l.food.numberSource]}.</p>
        <details><summary>Состав и основание расчёта {index + 1}</summary><FoodFields hideName suffix={' ' + (index + 1)} value={l.food} onChange={food => line(index, { food })} /></details>
        {l.unit !== l.food.basisUnit && l.unit !== 'G' ? <label>Вес одной единицы порции, г {index + 1}<input type="number" min={0.001} max={100000} step="0.001" placeholder="Если известен" value={l.unitWeightGrams ?? ''} onChange={e => line(index, { unitWeightGrams: e.target.value === '' ? null : Number(e.target.value) })} /></label> : null}
        {l.unit !== l.food.basisUnit ? <p className="field-help">Для разных единиц нужна явно заданная масса. Без неё итог этой строки останется неизвестным.</p> : null}
        <button type="button" className="text-button danger" disabled={draft.lines.length === 1} onClick={() => change({ ...draft, lines: draft.lines.filter((_, i) => i !== index) })}>Убрать строку {index + 1}</button>
      </section>)}
      <button className="button" type="button" disabled={draft.lines.length >= 50} onClick={() => change({ ...draft, lines: [...draft.lines, emptyLine()] })}>Добавить строку</button>
      <label>Заметка<textarea maxLength={2000} value={draft.note || ''} onChange={e => change({ ...draft, note: e.target.value })} /></label>
      <button className="button primary" disabled={stale}>Сохранить еду</button>
    </fieldset><button className="text-button" type="button" disabled={busy} onClick={onClose}>Закрыть форму</button>
  </form>
}
