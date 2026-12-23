import { useEffect, useState } from 'react'
import { EmptyState, LoadingBlock } from '../components/ui'
import { useBankData } from '../hooks/useBankData'
import { branchOptions as mockBranchOptions } from '../constants/branches'
import { dataSource, writesAvailable } from '../services/serviceFactory'
import type { AccountTypeConfig, InterestRate } from '../types/bank'
import { formatCurrency } from '../utils/format'

type AccountTypeLimitField = 'minimumBalance' | 'transactionLimit' | 'dailyLimit' | 'transferFee'

const accountTypeFieldLabels: Record<AccountTypeLimitField, string> = {
  minimumBalance: 'Số dư tối thiểu',
  transactionLimit: 'Hạn mức mỗi giao dịch',
  dailyLimit: 'Hạn mức mỗi ngày',
  transferFee: 'Phí chuyển tiền',
}

const accountTypeFieldOrder: AccountTypeLimitField[] = ['minimumBalance', 'transactionLimit', 'dailyLimit', 'transferFee']

function formatVnd(value: number | null) {
  return value === null ? '' : new Intl.NumberFormat('vi-VN').format(value)
}

export function AdminSettingsPage() {
  const { services, branches, notify } = useBankData()
  const branchChoices = branches.length
    ? branches.map((b) => [b.id, b.name] as const)
    : dataSource === 'mock' ? mockBranchOptions : []

  const [types, setTypes] = useState<AccountTypeConfig[]>([])
  const [rates, setRates] = useState<InterestRate[]>([])
  const [term, setTerm] = useState<1 | 3 | 6 | 12>(12)
  const [rate, setRate] = useState(0)
  const [date, setDate] = useState('')
  const [fundBranchId, setFundBranchId] = useState('')
  const [fundAmount, setFundAmount] = useState(0)
  const [error, setError] = useState('')
  const [loading, setLoading] = useState(true)
  const [saving, setSaving] = useState(false)
  const [focusedLimit, setFocusedLimit] = useState<string | null>(null)

  useEffect(() => {
    if (!fundBranchId && branchChoices.length > 0) {
      setFundBranchId(branchChoices[0][0])
    }
  }, [branchChoices, fundBranchId])

  useEffect(() => {
    let active = true
    setLoading(true)
    setError('')
    void Promise.all([services.reports.accountTypes(), services.reports.interestRates()])
      .then(([accountTypes, interestRates]) => { if (active) { setTypes(accountTypes); setRates(interestRates) } })
      .catch((cause: unknown) => { if (active) setError(cause instanceof Error ? cause.message : 'Không tải được cấu hình.') })
      .finally(() => { if (active) setLoading(false) })
    return () => { active = false }
  }, [services])

  async function save(config: AccountTypeConfig) {
    if (!window.confirm('Xác nhận lưu hạn mức và phí đã chỉnh sửa?')) return
    setError('')
    setSaving(true)
    try {
      await services.admin.updateAccountType(config)
      notify(dataSource === 'api' ? 'Đã cập nhật cấu hình' : 'Đã cập nhật cấu hình demo', config.name)
    }
    catch (cause) { setError(cause instanceof Error ? cause.message : 'Lỗi lưu cấu hình.') }
    finally { setSaving(false) }
  }

  async function add(event: React.FormEvent) {
    event.preventDefault()
    if (!window.confirm('Xác nhận thêm biểu lãi suất mới?')) return
    setError('')
    setSaving(true)
    try {
      const added = await services.admin.addInterestRate({ termMonths: term, annualRate: rate, effectiveFrom: date })
      setRates((current) => [...current, added])
      notify('Đã thêm biểu lãi suất', `${term} tháng`)
      setDate('')
    } catch (cause) { setError(cause instanceof Error ? cause.message : 'Lỗi thêm lãi suất.') }
    finally { setSaving(false) }
  }

  async function fund(event: React.FormEvent) {
    event.preventDefault()
    if (!window.confirm('Xác nhận cấp quỹ mô phỏng cho chi nhánh?')) return
    setError('')
    setSaving(true)
    try {
      const res = await services.admin.fundBranch(fundBranchId, Number(fundAmount), crypto.randomUUID())
      notify('Đã cấp quỹ tiền mặt', `${formatCurrency(fundAmount)} · GD #${res.transactionId}`)
      setFundAmount(0)
    } catch (cause) { setError(cause instanceof Error ? cause.message : 'Lỗi cấp quỹ chi nhánh.') }
    finally { setSaving(false) }
  }

  return <section className="page-stack">
    <h1>Cấu hình nghiệp vụ</h1>
    {error && <p role="alert">{error}</p>}
    {loading ? <LoadingBlock label="Đang tải cấu hình…" /> : <>
      {types.filter((item) => item.code !== 'NOI_BO').map((config) => <div className="panel account-type-config-grid" key={config.id}>
        <h2>{config.name}</h2>
        {accountTypeFieldOrder.filter((key) => key !== 'transferFee' || config.code === 'THANH_TOAN').map((key) => {
          const focusKey = `${config.id}:${key}`
          const value = config[key]
          const readOnlyMinimum = dataSource === 'api' && key === 'minimumBalance'
          return <label className="account-type-config-field" key={key}>
            <span>{accountTypeFieldLabels[key]}{readOnlyMinimum ? ' (chỉ đọc theo quyền Oracle)' : ''}</span>
            <span className="account-type-config-input-wrap">
              <input
                type="text"
                inputMode="numeric"
                aria-label={accountTypeFieldLabels[key]}
                placeholder={value === null ? 'Không giới hạn' : 'Nhập số tiền'}
                value={focusedLimit === focusKey ? (value ?? '') : formatVnd(value)}
                disabled={!writesAvailable || saving || readOnlyMinimum}
                onFocus={() => setFocusedLimit(focusKey)}
                onBlur={() => setFocusedLimit((current) => current === focusKey ? null : current)}
                onChange={(event) => {
                  const digits = event.target.value.replace(/\D/g, '')
                  const nextValue = digits === '' ? null : Number(digits)
                  setTypes((current) => current.map((item) => item.id === config.id ? { ...item, [key]: nextValue } : item))
                }}
              />
              <span className="account-type-config-unit">VNĐ</span>
            </span>
          </label>
        })}
        <button type="button" disabled={!writesAvailable || saving} onClick={() => void save(config)}>{saving ? 'Đang lưu…' : config.code === 'THANH_TOAN' ? 'Lưu hạn mức và phí' : 'Lưu hạn mức'}</button>
      </div>)}
      {types.length === 0 && <EmptyState title="Chưa có loại tài khoản" text="Không có dữ liệu cấu hình để hiển thị." />}

      <form className="panel form-grid" onSubmit={fund}>
        <h2>Cấp quỹ tiền mặt chi nhánh</h2>
        <label>Chi nhánh<select required disabled={saving} value={fundBranchId} onChange={(event) => setFundBranchId(event.target.value)}>
          {branchChoices.map(([id, name]) => <option key={id} value={id}>{name}</option>)}
        </select></label>
        <label>Số tiền VND<input type="number" min="1" step="1" required disabled={saving} value={fundAmount || ''} onChange={(event) => setFundAmount(Number(event.target.value))} /></label>
        <button className="button button-primary" disabled={!writesAvailable || saving || !fundBranchId}>{saving ? 'Đang cấp quỹ…' : 'Cấp quỹ'}</button>
      </form>

      <form className="panel form-grid" onSubmit={add}>
        <h2>Thêm lãi suất (biểu cũ chỉ đọc)</h2>
        <label>Kỳ hạn<select value={term} disabled={saving} onChange={(event) => setTerm(Number(event.target.value) as typeof term)}>{[1, 3, 6, 12].map((months) => <option key={months} value={months}>{months}</option>)}</select></label>
        <label>Lãi suất %/năm<input type="number" min="0" step="0.01" required value={rate} disabled={saving} onChange={(event) => setRate(Number(event.target.value))} /></label>
        <label>Ngày hiệu lực<input type="date" required value={date} disabled={saving} onChange={(event) => setDate(event.target.value)} /></label>
        <button disabled={!writesAvailable || saving}>{saving ? 'Đang lưu…' : 'Thêm biểu mới'}</button>
      </form>
      {rates.length === 0 ? <EmptyState title="Chưa có biểu lãi suất" text="Chưa có dữ liệu lãi suất để hiển thị." /> : <div className="panel table-scroll">
        <table className="data-table"><thead><tr><th>Kỳ hạn</th><th>Lãi suất</th><th>Hiệu lực từ</th></tr></thead>
          <tbody>{rates.map((item) => <tr key={item.id}><td>{item.termMonths} tháng</td><td>{item.annualRate}%</td><td>{item.effectiveFrom}</td></tr>)}</tbody>
        </table>
      </div>}
    </>}
  </section>
}
