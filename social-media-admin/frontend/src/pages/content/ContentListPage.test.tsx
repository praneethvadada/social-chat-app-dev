import { render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { describe, expect, it, vi } from 'vitest'
import ContentListPage from './ContentListPage'

// Regression: a story or image-only post has no caption (content is null). The list used to call .length on it,
// which crashed React and left a blank page with a dead Back button.
vi.mock('@/services/content/contentService', () => ({
  contentService: {
    list: () => Promise.resolve({
      items: [{ id: 77, userId: 1, username: 'alice', content: null, moderationStatus: 'VISIBLE', reportCount: 0, reviewed: false, storyType: 'TEXT', viewCount: 0,
        createdAt: '2026-11-09T00:00:00Z', expiresAt: '2026-11-10T00:00:00Z', expired: false, deletedByOwner: false }],
      page: 0, size: 25, totalItems: 1, totalPages: 1,
    }),
  },
}))

describe('ContentListPage', () => {
  it('renders a story with no caption instead of crashing', async () => {
    render(<MemoryRouter><ContentListPage kind="stories" /></MemoryRouter>)
    expect(await screen.findByText('No caption')).toBeInTheDocument()
  })
  it('renders an image-only post with no text', async () => {
    render(<MemoryRouter><ContentListPage kind="posts" /></MemoryRouter>)
    expect(await screen.findByText('No text')).toBeInTheDocument()
  })
})
