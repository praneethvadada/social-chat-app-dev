import { Component, type ErrorInfo, type ReactNode } from 'react'

interface Props { children: ReactNode; /** When this changes (e.g. the URL), a crashed boundary tries again. */ resetKey?: string; fullPage?: boolean }
interface State { error: Error | null; key?: string }

/**
 * Without this, one render error blanks the whole app and the browser Back button appears dead, because the crashed
 * tree can no longer react to navigation. Placed inside the layout it keeps the sidebar and top bar alive, and it resets
 * itself whenever the route changes, so Back/Forward and the menu always work.
 */
export class ErrorBoundary extends Component<Props, State> {
  state: State = { error: null, key: this.props.resetKey }

  static getDerivedStateFromError(error: Error): Partial<State> { return { error } }

  static getDerivedStateFromProps(props: Props, state: State): Partial<State> | null {
    return props.resetKey !== state.key ? { error: null, key: props.resetKey } : null
  }

  componentDidCatch(error: Error, info: ErrorInfo) { console.error('Page crashed:', error, info.componentStack) }

  render() {
    if (!this.state.error) return this.props.children
    return (
      <div role="alert" className={`${this.props.fullPage ? 'grid min-h-screen place-items-center p-4' : 'py-12'} text-center`}>
        <div className="mx-auto max-w-md rounded-xl border border-border bg-surface p-6">
          <h1 className="text-lg font-semibold">This page hit a problem</h1>
          <p className="mt-1 text-sm text-muted">The rest of the app is fine. You can go back, open the dashboard, or reload this page.</p>
          <p className="mt-3 break-words rounded-md bg-surface-muted p-2 text-left text-xs text-muted">{this.state.error.message}</p>
          <div className="mt-4 flex flex-wrap justify-center gap-2 text-sm">
            <button className="rounded-md border border-border px-3 py-1.5 hover:bg-surface-muted" onClick={() => window.history.back()}>Go back</button>
            <a className="rounded-md border border-border px-3 py-1.5 hover:bg-surface-muted" href="/">Dashboard</a>
            <button className="rounded-md bg-primary px-3 py-1.5 font-medium text-primary-foreground" onClick={() => window.location.reload()}>Reload</button>
          </div>
        </div>
      </div>
    )
  }
}
