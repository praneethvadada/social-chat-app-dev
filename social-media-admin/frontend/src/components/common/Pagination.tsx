export function Pagination({ page, totalPages, totalItems, onPage }: { page: number; totalPages: number; totalItems: number; onPage: (p: number) => void }) {
  const btn = 'rounded-md border border-border px-3 py-1.5 text-sm disabled:opacity-40 hover:bg-surface-muted'
  return (
    <div className="flex items-center justify-between gap-3 border-t border-border px-4 py-3 text-sm text-muted">
      <span>{totalItems.toLocaleString()} result{totalItems === 1 ? '' : 's'}</span>
      <div className="flex items-center gap-2">
        <button className={btn} disabled={page <= 0} onClick={() => onPage(page - 1)}>Previous</button>
        <span>Page {totalPages === 0 ? 0 : page + 1} of {totalPages}</span>
        <button className={btn} disabled={page + 1 >= totalPages} onClick={() => onPage(page + 1)}>Next</button>
      </div>
    </div>
  )
}
