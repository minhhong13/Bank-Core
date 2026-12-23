import { ChevronLeft, ChevronRight, Search, SlidersHorizontal } from 'lucide-react'
import type { PropsWithChildren } from 'react'

export function TableToolbar({ query, setQuery, placeholder, children }: PropsWithChildren<{ query: string; setQuery: (value: string) => void; placeholder: string }>) {
  return <div className="table-toolbar"><label className="table-search"><Search size={16} /><input aria-label={placeholder} placeholder={placeholder} value={query} onChange={(event) => setQuery(event.target.value)} />{query && <button onClick={() => setQuery('')} aria-label="Xóa"><span>×</span></button>}</label><div className="table-filters"><SlidersHorizontal size={15} /><span>Bộ lọc</span>{children}</div></div>
}

export function Pagination({ page, pages, total, pageSize, onChange }: { page: number; pages: number; total: number; pageSize: number; onChange: (page: number) => void }) {
  const start = total === 0 ? 0 : (page - 1) * pageSize + 1
  const end = Math.min(page * pageSize, total)
  return <div className="pagination"><span>Hiển thị <strong>{start}–{end}</strong> trong <strong>{total.toLocaleString('vi-VN')}</strong> kết quả</span><div className="pagination-controls"><button className="page-button" disabled={page <= 1} onClick={() => onChange(page - 1)} aria-label="Trang trước"><ChevronLeft size={16} /></button>{Array.from({ length: Math.max(1, pages) }, (_, index) => index + 1).filter((item) => item === 1 || item === pages || Math.abs(item - page) <= 1).map((item, index, visible) => <span className="page-group" key={item}>{index > 0 && item - visible[index - 1] > 1 && <span className="page-ellipsis">…</span>}<button className={`page-button ${item === page ? 'page-current' : ''}`} onClick={() => onChange(item)}>{item}</button></span>)}<button className="page-button" disabled={page >= pages || total === 0} onClick={() => onChange(page + 1)} aria-label="Trang sau"><ChevronRight size={16} /></button></div></div>
}
