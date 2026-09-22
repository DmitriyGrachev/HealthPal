import { useState } from 'react'
import { useNutritionStorageKey } from './useNutritionCommand'
import { emptyFood, unitNames, numberSources, type Food, type FoodSpec, type Macros, type Unit, type NumberSource } from './types'

const macroLabels: Record<keyof Macros, string> = { kcal: 'Ккал на основание', proteinG: 'Белки, г на основание', fatG: 'Жиры, г на основание', carbsG: 'Углеводы, г на основание' }
export function UnitOptions() { return <>{Object.entries(unitNames).map(([key, label]) => <option key={key} value={key}>{label}</option>)}</> }
export function FoodFields({ value, onChange, suffix = '', hideName = false }: { value: FoodSpec; onChange: (value: FoodSpec) => void; suffix?: string; hideName?: boolean }) {
  return <div className="form-stack">
    {!hideName ? <label>Название продукта{suffix}<input required maxLength={250} value={value.name} onChange={e => onChange({ ...value, name: e.target.value })} /></label> : null}
    <div className="nutrition-fields"><label>Количество основания{suffix}<input type="number" min={0.001} max={100000} step="0.001" required value={value.basisQuantity} onChange={e => onChange({ ...value, basisQuantity: Number(e.target.value) })} /></label>
      <label>Единица основания{suffix}<select value={value.basisUnit} onChange={e => onChange({ ...value, basisUnit: e.target.value as Unit })}><UnitOptions /></select></label>
      <label>Источник чисел{suffix}<select value={value.numberSource} onChange={e => onChange({ ...value, numberSource: e.target.value as NumberSource })}>{Object.entries(numberSources).map(([key, label]) => <option key={key} value={key}>{label}</option>)}</select></label></div>
    <div className="nutrition-fields macros-fields">{(Object.keys(macroLabels) as (keyof Macros)[]).map(key => <label key={key}>{macroLabels[key]}{suffix}
      <input type="number" min={0} max={100000} step="0.001" placeholder="Неизвестно" value={value.macros[key] ?? ''} onChange={e => onChange({ ...value, macros: { ...value.macros, [key]: e.target.value === '' ? null : Number(e.target.value) } })} /></label>)}</div>
    <p className="field-help">Все числа относятся к указанному основанию. Пустое поле означает «неизвестно»; 0 — явно указанное нулевое значение.</p>
    {value.basisUnit !== 'G' ? <label>Масса всего основания, г{suffix}<input type="number" min={0.001} max={100000} step="0.001" placeholder="Если известна" value={value.basisWeightGrams ?? ''} onChange={e => onChange({ ...value, basisWeightGrams: e.target.value === '' ? null : Number(e.target.value) })} /></label> : null}
  </div>
}
export function FoodEditor({ food, busy, onSave, onClose }: { food?: Food; busy: boolean; onSave: (value: FoodSpec, version?: number) => Promise<void>; onClose: () => void }) {
  const key = useNutritionStorageKey() + '.draft.food.' + (food?.id || 'new')
  const initial = () => ({ value: structuredClone(food?.spec || emptyFood()), version: food?.version })
  const [form, setForm] = useState<{ value: FoodSpec; version?: number }>(() => { try { return JSON.parse(sessionStorage.getItem(key) || 'null') || initial() } catch { return initial() } })
  const stale = Boolean(food && form.version !== food.version)
  function change(value: FoodSpec) { const next = { ...form, value }; setForm(next); try { sessionStorage.setItem(key, JSON.stringify(next)) } catch { /* In-memory draft stays editable. */ } }
  return <form className="form-stack" onSubmit={e => { e.preventDefault(); void onSave(form.value, form.version) }}>
    {stale ? <div className="request-status"><p>Продукт изменился. Сравни с актуальной карточкой.</p><button className="text-button" type="button" onClick={() => { setForm(initial()); try { sessionStorage.removeItem(key) } catch { /* Optional storage. */ } }}>Загрузить актуальный продукт</button></div> : null}
    <fieldset className="form-stack" disabled={busy}><FoodFields value={form.value} onChange={change} /><p className="muted">Изменение продукта влияет на новые записи. Сохранённые приёмы пищи останутся прежними.</p>
      <button className="button primary" disabled={stale}>Сохранить продукт</button></fieldset><button className="text-button" type="button" disabled={busy} onClick={onClose}>Закрыть форму</button>
  </form>
}
