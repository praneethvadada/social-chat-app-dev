import { useState } from 'react'
import { toast } from 'sonner'
import { Card, ErrorState, LoadingState } from '@/components/common/StateViews'
import { useApiQuery } from '@/hooks/useApiQuery'
import { when } from '@/lib/format'
import { toApiError } from '@/services/api/client'
import { settingsService } from '@/services/settings/settingsService'
import { FormModal } from '@/pages/users/FormModal'
import type { SettingItem } from '@/types/notifications'

export default function SettingsPage() {
  const { state, refetch } = useApiQuery(() => settingsService.list(), [])
  const [edit, setEdit] = useState<SettingItem | null>(null)
  if (state.status === 'loading') return <LoadingState />
  if (state.status === 'error') return <ErrorState error={state.error} onRetry={refetch} />
  return (
    <div className="space-y-4">
      <h1 className="text-xl font-semibold">Settings</h1>
      <p className="text-sm text-muted">These limits apply immediately. Every change is recorded in the audit log with the old value, the new value and your reason.</p>
      <Card className="divide-y divide-border">
        {state.data.map((s) => (
          <div key={s.key} className="flex flex-wrap items-center justify-between gap-3 p-4 text-sm">
            <div className="min-w-0"><div className="font-medium">{s.label}</div><div className="text-muted">{s.description}</div>
              <div className="text-xs text-muted">Allowed {s.min}–{s.max} {s.unit} · default {s.defaultValue}{s.updatedAt ? ` · changed ${when(s.updatedAt)} by ${s.updatedBy ?? 'unknown'}` : ''}</div></div>
            <div className="flex items-center gap-3"><span className="text-lg font-semibold tabular-nums">{s.value} <span className="text-xs font-normal text-muted">{s.unit}</span></span>
              <button className="rounded-md border border-border px-3 py-1.5 hover:bg-surface-muted" onClick={() => setEdit(s)}>Change</button></div>
          </div>))}
      </Card>
      {edit && <FormModal title={edit.label} description={`Currently ${edit.value} ${edit.unit}. Allowed ${edit.min}–${edit.max}.`} initial={{ value: String(edit.value) }}
        fields={[{ name: 'value', label: `New value (${edit.unit})`, kind: 'text', required: true }, { name: 'reason', label: 'Reason (recorded in the audit log)', kind: 'textarea', required: true, min: 3 }]}
        confirmLabel="Save setting" onClose={() => setEdit(null)}
        onSubmit={async (v) => {
          const n = Number(String(v.value).trim())
          if (!Number.isInteger(n)) throw new Error('Enter a whole number')
          try { await settingsService.set(edit.key, n, String(v.reason)); toast.success('Setting saved'); refetch() } catch (e) { throw new Error(toApiError(e).message) }
        }} />}
    </div>
  )
}
