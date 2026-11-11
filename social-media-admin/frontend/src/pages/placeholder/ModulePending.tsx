import { Card } from '@/components/common/StateViews'

/** Honest placeholder: this module is scheduled for a later phase and has no data yet. */
export default function ModulePending({ title, phase }: { title: string; phase: string }) {
  return (
    <div>
      <h1 className="text-xl font-semibold">{title}</h1>
      <Card className="mt-4 p-8 text-center text-sm text-muted">Not implemented yet — scheduled for Phase {phase}. No data is shown until the backend API exists.</Card>
    </div>
  )
}
