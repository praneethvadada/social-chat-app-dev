export interface SearchHit { id: string; title: string; subtitle: string | null; status: string | null; link: string }
export interface SearchGroup { key: string; label: string; total: number; items: SearchHit[]; error: string | null }
export interface SearchResult { query: string; groups: SearchGroup[]; totalHits: number }
