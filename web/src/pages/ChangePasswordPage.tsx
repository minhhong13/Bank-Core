import { useState } from 'react'
import { useBankData } from '../hooks/useBankData'
import { writesAvailable } from '../services/serviceFactory'

export function ChangePasswordPage() {
  const { services } = useBankData()
  const [oldPass, setOld] = useState('')
  const [next, setNext] = useState('')
  const [again, setAgain] = useState('')
  const [error, setError] = useState('')
  const [success, setSuccess] = useState(false)
  const [busy, setBusy] = useState(false)

  async function submit(e: React.FormEvent) {
    e.preventDefault()
    setError('')
    setSuccess(false)
    if (next.length < 8 || !/[A-Za-z]/.test(next) || !/\d/.test(next)) {
      setError('Mật khẩu mới phải có ít nhất 8 ký tự, gồm chữ và số.')
      return
    }
    if (next === oldPass) {
      setError('Mật khẩu mới phải khác mật khẩu hiện tại.')
      return
    }
    if (next !== again) {
      setError('Mật khẩu nhập lại chưa khớp.')
      return
    }
    setBusy(true)
    try {
      await services.auth.changePassword(oldPass, next)
      setSuccess(true)
      setOld(''); setNext(''); setAgain('')
    } catch (x) {
      setError(x instanceof Error ? x.message : 'Không đổi được mật khẩu.')
    } finally {
      setBusy(false)
    }
  }

  return <section className="page-stack">
    <h1>Đổi mật khẩu</h1>
    {!writesAvailable && <p role="status">Đổi mật khẩu cần quyền cập nhật phiên được Backend phê duyệt.</p>}
    {success && <p role="status">Đã đổi mật khẩu. Phiên đăng nhập cũ đã hết hiệu lực.</p>}
    <form className="panel form-grid" onSubmit={submit}>
      <label>Mật khẩu hiện tại<input type="password" required disabled={busy} value={oldPass} onChange={(e) => setOld(e.target.value)} /></label>
      <label>Mật khẩu mới<input type="password" minLength={8} required disabled={busy} value={next} onChange={(e) => setNext(e.target.value)} /></label>
      <label>Nhập lại mật khẩu mới<input type="password" required disabled={busy} value={again} onChange={(e) => setAgain(e.target.value)} /></label>
      <small>Tối thiểu 8 ký tự, gồm chữ và số; phải khác mật khẩu hiện tại.</small>
      {error && <p role="alert">{error}</p>}
      <button className="button button-primary" disabled={busy || !writesAvailable}>{busy ? 'Đang cập nhật…' : 'Đổi mật khẩu'}</button>
    </form>
  </section>
}
