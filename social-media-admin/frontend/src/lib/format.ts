export const label = (v: string | null | undefined) => (v ? v.replaceAll('_', ' ').toLowerCase().replace(/^\w/, (c) => c.toUpperCase()) : '—')
export const when = (iso: string | null | undefined) => (iso ? new Date(iso).toLocaleString() : '—')
