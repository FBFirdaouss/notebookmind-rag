import { describe, expect, it, vi } from 'vitest'
import { fireEvent, render, screen } from '@testing-library/react'
import CitationText from './CitationText.jsx'

describe('CitationText', () => {
  it('affiche le texte et rend les marqueurs cliquables', () => {
    const onClick = vi.fn()
    const { container } = render(
      <CitationText
        text="Le protocole TCP [S1] garantit [S2] l’ordre."
        onCitationClick={onClick}
      />,
    )

    expect(container.textContent).toContain('Le protocole TCP')
    expect(container.textContent).toContain('garantit')
    expect(screen.getByRole('button', { name: 'Voir la source [S1]' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Voir la source [S2]' })).toBeInTheDocument()

    fireEvent.click(screen.getByRole('button', { name: 'Voir la source [S1]' }))
    expect(onClick).toHaveBeenCalledWith(1, '[S1]')
  })

  it('met en evidence le marqueur actif', () => {
    render(
      <CitationText
        text="Reponse [S4]."
        activeMarker="[S4]"
        onCitationClick={() => {}}
      />,
    )

    expect(screen.getByRole('button', { name: 'Voir la source [S4]' })).toHaveClass(
      'active',
    )
  })

  it('affiche un texte sans citation', () => {
    const { container } = render(<CitationText text="Aucune source." />)
    expect(container.textContent).toBe('Aucune source.')
    expect(screen.queryByRole('button')).not.toBeInTheDocument()
  })
})
