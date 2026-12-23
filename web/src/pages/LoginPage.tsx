import { useState } from 'react'
import { Link, Navigate, useNavigate } from 'react-router-dom'
import { ArrowRight, Eye, EyeOff, Landmark, LockKeyhole, ShieldCheck, Sparkles, UserRound } from 'lucide-react'
import { Button, Field } from '../components/ui'
import { useAuth } from '../hooks/useAuth'
import { roleHome } from '../types/bank'
import { dataSource, writesAvailable } from '../services/serviceFactory'
import { readOnlyReportsEnabled } from '../services/readOnly/config'
import { OracleConnectionStatus } from '../components/OracleConnectionStatus'

export function LoginPage() {
  const { authenticated, signIn } = useAuth()
  const navigate = useNavigate()
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [showPassword, setShowPassword] = useState(false)
  const [remember, setRemember] = useState(dataSource === 'mock')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  if (authenticated) return <Navigate to="/dashboard" replace />

  const submit = async (event: React.FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    setError('')
    if (!username.trim() || !password) { setError('Vui lòng nhập đầy đủ tên đăng nhập và mật khẩu.'); return }
    setBusy(true)
    try { const session = await signIn(username, password, remember); navigate(roleHome[session.role], { replace: true }) }
    catch (cause) { setError(cause instanceof Error ? cause.message : 'Không đăng nhập được. Vui lòng thử lại.') }
    finally { setBusy(false) }
  }

  return <div className="login-page">
    <div className="login-side">
      <div className="login-glow login-glow-one" /><div className="login-glow login-glow-two" />
        <Link to="/login" className="login-brand"><span className="brand-mark"><Landmark size={23} /></span><span><strong>bank<span>core</span>-nhom5</strong><small>CORE BANKING PLATFORM</small></span></Link>
      <div className="login-promo"><span className="promo-kicker"><Sparkles size={15} /> VẬN HÀNH NGÂN HÀNG SỐ</span><h1>Mọi con số,<br /><span>trong tầm tay.</span></h1><p>Nền tảng quản trị ngân hàng tinh gọn cho đội ngũ vận hành hiện đại.</p><div className="promo-metrics"><div><strong>24/7</strong><span>Vận hành liên tục</span></div><i /><div><strong>360°</strong><span>Góc nhìn toàn diện</span></div></div></div>
      <div className="login-side-foot"><ShieldCheck size={16} /><span>{dataSource === 'mock' ? 'Phiên đăng nhập mô phỏng · Không kết nối ngân hàng thật' : 'Đăng nhập qua Backend API · Không dùng dữ liệu mô phỏng'}</span></div>
    </div>
    <div className="login-form-side"><div className="login-form-wrap">
      <div className="login-form-heading"><span className="login-lock"><LockKeyhole size={19} /></span><div className="eyebrow">CHÀO MỪNG TRỞ LẠI</div><h2>Đăng nhập hệ thống</h2><p>Nhập thông tin đăng nhập được cấp để tiếp tục.</p></div>
      <form onSubmit={submit} className="login-form">
        <Field label="Tên đăng nhập" name="username" placeholder="Nhập tên đăng nhập" value={username} onChange={(event) => setUsername(event.target.value)} autoComplete="username" required icon={<UserRound size={17} />} />
        <label className="field"><span className="field-label">Mật khẩu <span className="required-mark">*</span></span><span className="input-wrap has-icon password-input"><LockKeyhole size={17} /><input name="password" type={showPassword ? 'text' : 'password'} placeholder="Nhập mật khẩu" value={password} onChange={(event) => setPassword(event.target.value)} autoComplete="current-password" required /><button type="button" className="password-toggle" onClick={() => setShowPassword(!showPassword)} aria-label={showPassword ? 'Ẩn mật khẩu' : 'Hiện mật khẩu'}>{showPassword ? <EyeOff size={17} /> : <Eye size={17} />}</button></span></label>
        <div className="form-options">{dataSource === 'mock'
          ? <label className="checkbox-label"><input type="checkbox" checked={remember} onChange={(event) => setRemember(event.target.checked)} /><span className="fake-checkbox" />Ghi nhớ trên thiết bị</label>
          : <span className="secure-label">Phiên chỉ lưu trong thẻ trình duyệt này</span>}
          <span className="secure-label"><ShieldCheck size={14} /> {dataSource === 'mock' ? 'Phiên mô phỏng' : 'Xác thực qua API'}</span></div>
        {error && <div className="form-alert"><span>!</span>{error}</div>}
        <Button type="submit" busy={busy} className="login-submit" icon={<ArrowRight size={17} />}>Đăng nhập</Button>
      </form>
      {dataSource === 'api' && <OracleConnectionStatus />}
      {dataSource === 'api' && !writesAvailable && <p className="api-mode-note">
        Đăng nhập nghiệp vụ cần Backend được cấu hình bằng tài khoản Oracle DT08_APP và bật chế độ nghiệp vụ.
      </p>}
      {readOnlyReportsEnabled && <p><Link to="/read-only">Đăng nhập báo cáo chỉ đọc</Link></p>}
      <div className="login-bottom"><span>© 2026 Bank Core · Nhóm 5</span><span>Điều khoản demo</span></div>
    </div></div>
  </div>
}
