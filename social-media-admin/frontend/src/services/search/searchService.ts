import { api } from '@/services/api/client'
import type { SearchResult } from '@/types/search'

export const searchService = { search: (q: string) => api.get<SearchResult>('/search', { params: { q } }).then((r) => r.data) }
