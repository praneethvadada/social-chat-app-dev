import { zodResolver } from '@hookform/resolvers/zod'
import type { ReactNode } from 'react'
import { useForm } from 'react-hook-form'
import { z } from 'zod'
import { Modal } from '@/components/common/Modal'

const schema = z.object({ choice: z.string().optional(), reason: z.string().trim().min(3, 'A reason of at least 3 characters is required').max(1000) })
type Values = z.infer<typeof schema>

interface Props {
  title: string
  description?: ReactNode
  choiceLabel?: string
  choices?: { value: string; label: string }[]
  destructive?: boolean
  confirmLabel: string
  onClose: () => void
  onSubmit: (v: { choice?: string; reason: string }) => Promise<void>
}

/** Every moderation action collects a reason; destructive ones are styled and worded as a confirmation. */
export function ActionDialog({ title, description, choiceLabel, choices, destructive, confirmLabel, onClose, onSubmit }: Props) {
  const { register, handleSubmit, setError, formState: { errors, isSubmitting } } = useForm<Values>({ resolver: zodResolver(schema), defaultValues: { choice: choices?.[0]?.value ?? '' } })
  const field = 'mt-1 w-full rounded-md border border-border bg-background px-3 py-2 text-sm outline-none focus:border-primary'
  return (
    <Modal title={title} onClose={onClose}>
      <form noValidate onSubmit={handleSubmit(async (v) => {
        if (choices && !v.choice) { setError('choice', { message: 'Choose an option' }); return }
        try { await onSubmit({ choice: v.choice, reason: v.reason }); onClose() } catch (e) { setError('root', { message: e instanceof Error ? e.message : 'Failed' }) }
      })}>
        {description && <div className="mb-3 text-sm text-muted">{description}</div>}
        {choices && (
          <label className="mb-3 block text-sm">{choiceLabel}
            <select {...register('choice')} className={field}>{choices.map((c) => <option key={c.value} value={c.value}>{c.label}</option>)}</select>
            <span className="text-xs text-danger">{errors.choice?.message}</span>
          </label>
        )}
        <label className="block text-sm">Reason (recorded in the audit log)
          <textarea {...register('reason')} rows={3} className={field} />
          <span className="text-xs text-danger">{errors.reason?.message}</span>
        </label>
        {errors.root && <p role="alert" className="mt-2 text-sm text-danger">{errors.root.message}</p>}
        <div className="mt-4 flex justify-end gap-2">
          <button type="button" onClick={onClose} className="rounded-md border border-border px-3 py-1.5 text-sm">Cancel</button>
          <button disabled={isSubmitting} className={`rounded-md px-3 py-1.5 text-sm font-medium text-white disabled:opacity-60 ${destructive ? 'bg-danger' : 'bg-primary text-primary-foreground'}`}>{confirmLabel}</button>
        </div>
      </form>
    </Modal>
  )
}
