import { render, screen } from '@testing-library/react'
import { MemoryRouter, Route, Routes, Link, useLocation } from 'react-router-dom'
import { describe, expect, it, vi } from 'vitest'
import { ErrorBoundary } from './ErrorBoundary'

function Bomb(): never { throw new Error('boom: null.length') }

function Shell() {
  const loc = useLocation()
  return (
    <div>
      <nav><Link to="/ok">go ok</Link></nav>
      <ErrorBoundary resetKey={loc.pathname}>
        <Routes><Route path="/bad" element={<Bomb />} /><Route path="/ok" element={<p>healthy page</p>} /></Routes>
      </ErrorBoundary>
    </div>
  )
}

describe('ErrorBoundary', () => {
  it('shows a recoverable message instead of a blank screen, and keeps navigation alive', async () => {
    vi.spyOn(console, 'error').mockImplementation(() => undefined)
    render(<MemoryRouter initialEntries={['/bad']}><Shell /></MemoryRouter>)
    expect(screen.getByRole('alert')).toHaveTextContent('This page hit a problem')
    expect(screen.getByRole('link', { name: 'go ok' })).toBeInTheDocument() // the layout around the page is still there
    screen.getByRole('link', { name: 'go ok' }).click()
    expect(await screen.findByText('healthy page')).toBeInTheDocument()      // and moving to another route recovers it
  })
})
