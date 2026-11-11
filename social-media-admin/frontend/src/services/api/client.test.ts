import { describe, expect, it } from 'vitest'
import { AxiosError } from 'axios'
import { toApiError } from './client'

describe('toApiError', () => {
  it('maps network failures', () => {
    expect(toApiError(new AxiosError('x', 'ERR_NETWORK')).message).toBe('Cannot reach the server.')
  })
  it('maps timeouts', () => {
    expect(toApiError(new AxiosError('x', 'ECONNABORTED')).message).toBe('The request timed out.')
  })
  it('uses 403 fallback', () => {
    const e = new AxiosError('x', 'ERR_BAD_REQUEST', undefined, undefined, { status: 403, data: {} } as never)
    expect(toApiError(e).message).toMatch(/permission/)
  })
})
