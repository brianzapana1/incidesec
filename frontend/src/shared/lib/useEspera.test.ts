import { act, renderHook } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '@/shared/api/http'
import { formatearEspera } from './errores'
import { useEspera } from './useEspera'

describe('formatearEspera', () => {
  it('segundos y minutos', () => {
    expect(formatearEspera(42)).toBe('42 s')
    expect(formatearEspera(60)).toBe('1 min 0 s')
    expect(formatearEspera(872)).toBe('14 min 32 s')
    expect(formatearEspera(0.2)).toBe('1 s')
  })
})

describe('useEspera', () => {
  beforeEach(() => vi.useFakeTimers())
  afterEach(() => vi.useRealTimers())

  it('cuenta atras desde el Retry-After del servidor y un 429 nuevo reinicia la cuenta', () => {
    const { result, rerender } = renderHook(({ f }) => useEspera(f), { initialProps: { f: new ApiError(429, 'X', 'm', undefined, 5) as unknown } })
    expect(result.current).toBe(5)
    act(() => void vi.advanceTimersByTime(3000))
    expect(result.current).toBe(2)
    act(() => void vi.advanceTimersByTime(5000))
    expect(result.current).toBe(0)
    rerender({ f: new ApiError(429, 'X', 'm', undefined, 900) })
    expect(result.current).toBe(900)
  })

  it('sin 429 con Retry-After no hay espera', () => {
    expect(renderHook(() => useEspera(new ApiError(401, 'X', 'm'))).result.current).toBeNull()
    expect(renderHook(() => useEspera(null)).result.current).toBeNull()
  })
})
