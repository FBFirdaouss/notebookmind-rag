import { describe, expect, it, vi } from 'vitest'
import { fireEvent, render, screen } from '@testing-library/react'
import CitationText from './CitationText.jsx'

describe('CitationText', () => {
  it('displays text and makes markers clickable', () => {
    const onClick = vi.fn()
    const { container } = render(
      <CitationText
        text="The TCP protocol [S1] guarantees [S2] order."
        onCitationClick={onClick}
      />,
    )

    expect(container.textContent).toContain('The TCP protocol')
    expect(container.textContent).toContain('guarantees')
    expect(screen.getByRole('button', { name: 'See source [S1]' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'See source [S2]' })).toBeInTheDocument()

    fireEvent.click(screen.getByRole('button', { name: 'See source [S1]' }))
    expect(onClick).toHaveBeenCalledWith(1, '[S1]')
  })

  it('highlights the active marker', () => {
    render(
      <CitationText
        text="Answer [S4]."
        activeMarker="[S4]"
        onCitationClick={() => {}}
      />,
    )

    expect(screen.getByRole('button', { name: 'See source [S4]' })).toHaveClass(
      'active',
    )
  })

  it('displays text without citations', () => {
    const { container } = render(<CitationText text="No source." />)
    expect(container.textContent).toBe('No source.')
    expect(screen.queryByRole('button')).not.toBeInTheDocument()
  })
})
