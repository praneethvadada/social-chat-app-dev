import { label } from '@/lib/format'
import type { Field } from '@/pages/users/FormModal'
import { POLICY_ACTIONS, POLICY_SEVERITIES, type PolicyContent } from '@/types/policies'

export const contentFields = (withKey: boolean): Field[] => [
  ...(withKey ? [{ name: 'key', label: 'Key (lowercase letters, digits, hyphens)', kind: 'text', required: true, min: 4 } as Field] : []),
  { name: 'title', label: 'Title', kind: 'text', required: true, min: 3 },
  { name: 'category', label: 'Category (e.g. Safety, Spam)', kind: 'text', required: true },
  { name: 'summary', label: 'Summary shown to reviewers', kind: 'textarea', required: true },
  { name: 'body', label: 'Full policy text', kind: 'textarea', required: true, min: 20 },
  { name: 'defaultAction', label: 'Recommended action', kind: 'select', options: POLICY_ACTIONS.map((a) => ({ value: a, label: label(a) })) },
  { name: 'severity', label: 'Severity', kind: 'select', options: POLICY_SEVERITIES.map((a) => ({ value: a, label: label(a) })) },
  { name: 'changeNote', label: 'What changed and why', kind: 'textarea', required: true, min: 3 },
]

const s = (v: string | string[] | undefined) => (Array.isArray(v) ? v.join(',') : v ?? '')
export const toContent = (v: Record<string, string | string[]>): PolicyContent => ({
  title: s(v.title), category: s(v.category), summary: s(v.summary), body: s(v.body), defaultAction: s(v.defaultAction), severity: s(v.severity), changeNote: s(v.changeNote),
})
