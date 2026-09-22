import { useState } from 'react'
import { api, errorMessage } from '../../lib/api'
import { format, type Confirmation, type Preview } from './types'
const header = 'date,source,external_id,meal,name,quantity,unit,basis_quantity,basis_unit,basis_weight_g,unit_weight_g,kcal,protein_g,fat_g,carbs_g,number_source,note'
export function NutritionImport({ blocked, onConfirm, open }: { blocked: boolean; onConfirm: (value: Confirmation) => Promise<void>; open?: boolean }) {
  const [csv, setCsv] = useState(''), [preview, setPreview] = useState<Preview>(), [error, setError] = useState(''), [loading, setLoading] = useState(false)
  const [mode, setMode] = useState<'ADD' | 'REPLACE' | ''>(''), [replacement, setReplacement] = useState('')
  async function inspect() {
    setLoading(true); setError(''); setPreview(undefined)
    try { const result = await api.post<Preview>('/nutrition/imports/preview', { csv }); setPreview(result); setMode(result.needsDecision ? '' : 'ADD'); setReplacement('') }
    catch (e) { setError(errorMessage(e)) } finally { setLoading(false) }
  }
  return <details className="panel nutrition-import" open={open || undefined}><summary>Импорт своего CSV</summary><div className="form-stack">
    <p className="muted">Контракт HealthPal CSV v1 для собственных записей. Одна строка — один продукт и отдельная запись. Файл FatSecret здесь не сохраняется.</p>
    <a className="text-button" download="healthpal-nutrition.csv" href={'data:text/csv;charset=utf-8,' + encodeURIComponent(header + '\n')}>Скачать заголовки CSV</a>
    <label>Файл питания CSV<input type="file" accept=".csv,text/csv" disabled={blocked || loading} onChange={async e => {
      const file = e.target.files?.[0]; setPreview(undefined); setError(''); setCsv('')
      if (!file) return
      if (!file.size || file.size > 1_048_576) { setError('Нужен непустой CSV до 1 МБ.'); return }
      try { setCsv(new TextDecoder('utf-8', { fatal: true }).decode(await file.arrayBuffer())) } catch { setError('Не удалось прочитать UTF-8 файл.') }
    }} /></label>
    <button className="button" disabled={!csv || blocked || loading} onClick={() => void inspect()}>{loading ? 'Читаем файл…' : 'Предварительный просмотр'}</button>
    {error ? <p className="request-status error" role="alert">{error}</p> : null}
    {preview ? <div className="form-stack"><p>Строк: {preview.rows.length}. {preview.identified ? 'Обновление по внешним ID.' : 'Пакет без внешних ID.'}</p>
      {preview.errors.length ? <ul className="request-status error" role="alert">{preview.errors.map((e, i) => <li key={i}>Строка {e.number}: {e.message}</li>)}</ul> : null}
      {preview.alreadyImported ? <p className="request-status">Этот файл уже был импортирован. Повтор не создаст записей и не восстановит заменённый пакет.</p> : null}
      <div className="nutrition-preview"><table><thead><tr><th>День</th><th>Продукт</th><th>Ккал</th></tr></thead><tbody>{preview.rows.map(r => <tr key={r.number}><td>{r.draft.date}</td><td>{r.draft.lines[0].food.name}</td><td>{format(r.totals.kcal)}</td></tr>)}</tbody></table></div>
      {preview.needsDecision && !preview.alreadyImported ? <><label>Как добавить пакет<select value={mode} onChange={e => setMode(e.target.value as typeof mode)} disabled={blocked}><option value="">Выбери действие</option><option value="ADD">Добавить отдельный пакет</option><option value="REPLACE">Заменить прежний пакет</option></select></label>
        {mode === 'REPLACE' ? <><label>Заменяемый пакет<select value={replacement} disabled={blocked} onChange={e => setReplacement(e.target.value)}><option value="">Выбери пакет</option>{preview.batches.filter(b => b.active && !b.identified).map(b => <option key={b.id} value={b.id}>{new Date(b.createdAt).toLocaleString('ru-RU')} · {b.rowCount} строк</option>)}</select></label>
          {replacement ? <p className="request-status">Будут заменены {preview.batches.find(b => b.id === replacement)?.rowCount} строк выбранного пакета. Ручные записи сохранятся.</p> : null}</> : <p className="field-help">Похожие строки не объединяются автоматически. Отдельный пакет может содержать дубли.</p>}</> : null}
      <button className="button primary" disabled={blocked || preview.alreadyImported || preview.errors.length > 0 || !mode || mode === 'REPLACE' && !replacement}
        onClick={() => void onConfirm({ csv, stateHash: preview.stateHash, mode: mode || null, replaceImportId: mode === 'REPLACE' ? replacement : null })}>Подтвердить импорт</button>
    </div> : null}
  </div></details>
}
