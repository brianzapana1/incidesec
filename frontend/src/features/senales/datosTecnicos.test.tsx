import { render, screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import '@/i18n'
import { DatosTecnicos } from './components/DatosTecnicos'

describe('DatosTecnicos', () => {
  it('muestra los instantes UTC en hora local y deja intacto lo que no es un instante', () => {
    render(<DatosTecnicos datos={{ fechaEvento: '2026-12-06T04:44:00Z', otro: '2026-12-06T04:44:00.123+00:00', identificadorExterno: 'abc-2026-12-06T04' }} />)
    expect(screen.queryByText('2026-12-06T04:44:00Z')).toBeNull()
    expect(screen.queryByText('2026-12-06T04:44:00.123+00:00')).toBeNull()
    expect(screen.getByText('abc-2026-12-06T04')).toBeInTheDocument()
  })
})
