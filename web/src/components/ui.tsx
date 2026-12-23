import type { ButtonHTMLAttributes, InputHTMLAttributes, PropsWithChildren, ReactNode, SelectHTMLAttributes, TextareaHTMLAttributes } from 'react'
import { AlertCircle, CheckCircle2, Info, LoaderCircle, X } from 'lucide-react'
import type { CustomerStatus, AccountStatus, TransactionStatus } from '../types/bank'

type ButtonProps = ButtonHTMLAttributes<HTMLButtonElement> & { variant?: 'primary' | 'secondary' | 'outline' | 'ghost' | 'danger'; icon?: ReactNode; busy?: boolean }
export function Button({ variant = 'primary', icon, busy, children, className = '', disabled, ...props }: ButtonProps) {
  return <button className={`button button-${variant} ${className}`} disabled={disabled || busy} {...props}>
    {busy ? <LoaderCircle className="spin" size={16} /> : icon}{children}
  </button>
}

interface FieldProps extends InputHTMLAttributes<HTMLInputElement> { label: string; hint?: string; error?: string; icon?: ReactNode }
export function Field({ label, hint, error, icon, id, className = '', ...props }: FieldProps) {
  const fieldId = id ?? props.name ?? label.toLowerCase().replace(/\s+/g, '-')
  return <label className={`field ${className}`} htmlFor={fieldId}>
    <span className="field-label">{label}{props.required && <span className="required-mark"> *</span>}</span>
    <span className={`input-wrap ${icon ? 'has-icon' : ''} ${error ? 'input-error' : ''}`}>{icon}<input id={fieldId} {...props} /></span>
    {error ? <span className="field-error">{error}</span> : hint ? <span className="field-hint">{hint}</span> : null}
  </label>
}

interface SelectFieldProps extends SelectHTMLAttributes<HTMLSelectElement> { label: string; hint?: string; error?: string; children: ReactNode }
export function SelectField({ label, hint, error, id, className = '', children, ...props }: SelectFieldProps) {
  const fieldId = id ?? props.name ?? label.toLowerCase().replace(/\s+/g, '-')
  return <label className={`field ${className}`} htmlFor={fieldId}>
    <span className="field-label">{label}{props.required && <span className="required-mark"> *</span>}</span>
    <span className={`select-wrap ${error ? 'input-error' : ''}`}><select id={fieldId} {...props}>{children}</select></span>
    {error ? <span className="field-error">{error}</span> : hint ? <span className="field-hint">{hint}</span> : null}
  </label>
}

interface TextareaFieldProps extends TextareaHTMLAttributes<HTMLTextAreaElement> { label: string; hint?: string; error?: string }
export function TextareaField({ label, hint, error, id, className = '', ...props }: TextareaFieldProps) {
  const fieldId = id ?? props.name ?? label.toLowerCase().replace(/\s+/g, '-')
  return <label className={`field ${className}`} htmlFor={fieldId}>
    <span className="field-label">{label}{props.required && <span className="required-mark"> *</span>}</span>
    <textarea id={fieldId} className={`textarea ${error ? 'input-error' : ''}`} {...props} />
    {error ? <span className="field-error">{error}</span> : hint ? <span className="field-hint">{hint}</span> : null}
  </label>
}

export function PageTitle({ eyebrow, title, subtitle, action }: { eyebrow?: string; title: string; subtitle?: string; action?: ReactNode }) {
  return <div className="page-title-row"><div><div className="eyebrow">{eyebrow}</div><h1>{title}</h1>{subtitle && <p>{subtitle}</p>}</div>{action && <div className="page-title-action">{action}</div>}</div>
}

export function Modal({ title, subtitle, onClose, children, size = 'medium' }: PropsWithChildren<{ title: string; subtitle?: string; onClose: () => void; size?: 'medium' | 'large' }>) {
  return <div className="modal-backdrop" onMouseDown={(event) => { if (event.target === event.currentTarget) onClose() }}>
    <section className={`modal modal-${size}`} role="dialog" aria-modal="true" aria-label={title}>
      <div className="modal-header"><div><h2>{title}</h2>{subtitle && <p>{subtitle}</p>}</div><button className="icon-button" aria-label="Đóng" onClick={onClose}><X size={18} /></button></div>
      <div className="modal-content">{children}</div>
    </section>
  </div>
}

export function StatusPill({ status }: { status: CustomerStatus | AccountStatus | TransactionStatus }) {
  const labels: Record<string, string> = { HOAT_DONG: 'Hoạt động', TAM_KHOA: 'Tạm khóa', KHOA: 'Đã khóa', PHONG_TOA: 'Phong tỏa', DONG: 'Đã đóng', THANH_CONG: 'Thành công', DA_HOAN_TAC: 'Đã hoàn tác' }
  const tone = status === 'HOAT_DONG' || status === 'THANH_CONG' ? 'status-green' : status === 'DA_HOAN_TAC' || status === 'TAM_KHOA' || status === 'KHOA' ? 'status-amber' : 'status-slate'
  return <span className={`status-pill ${tone}`}><span />{labels[status]}</span>
}

export function Avatar({ name, size = 'normal' }: { name: string; size?: 'normal' | 'small' | 'large' }) {
  const initials = name.trim().split(/\s+/).slice(-2).map((part) => part[0]).join('').toUpperCase()
  const color = ['avatar-coral', 'avatar-blue', 'avatar-purple', 'avatar-teal'][name.length % 4]
  return <span className={`avatar ${color} avatar-${size}`}>{initials}</span>
}

export function EmptyState({ icon, title, text, action }: { icon?: ReactNode; title: string; text: string; action?: ReactNode }) {
  return <div className="empty-state"><div className="empty-icon">{icon}</div><strong>{title}</strong><p>{text}</p>{action}</div>
}

export function ToastViewport({ toasts, dismiss }: { toasts: Array<{ id: number; title: string; message: string; tone: 'success' | 'error' | 'info' }>; dismiss: (id: number) => void }) {
  const icons = { success: <CheckCircle2 size={18} />, error: <AlertCircle size={18} />, info: <Info size={18} /> }
  return <div className="toast-viewport" aria-live="polite">{toasts.map((toast) => <div className={`toast toast-${toast.tone}`} key={toast.id}>
    {icons[toast.tone]}<div><strong>{toast.title}</strong><p>{toast.message}</p></div><button className="icon-button" aria-label="Đóng thông báo" onClick={() => dismiss(toast.id)}><X size={16} /></button>
  </div>)}</div>
}

export function LoadingBlock({ label = 'Đang tải dữ liệu…' }: { label?: string }) {
  return <div className="loading-block"><span className="spinner" /><span>{label}</span></div>
}
