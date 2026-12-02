import { act, fireEvent, render, screen } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { ClimbDemo } from '@/components/landing/ClimbDemo'
import { PrivacyFlow } from '@/components/landing/PrivacyFlow'
import { ProblemShowcase } from '@/components/landing/ProblemShowcase'
import { StageExplorer } from '@/components/landing/StageExplorer'
import * as motion from '@/lib/motion'

describe('landing components white-box coverage', () => {
  afterEach(() => {
    vi.useRealTimers()
    vi.restoreAllMocks()
    vi.unstubAllGlobals()
  })

  it('covers ClimbDemo stage timer, final hold delay, hover pause, and resume', () => {
    vi.spyOn(motion, 'prefersReducedMotion').mockReturnValue(false)
    vi.useFakeTimers()

    render(<ClimbDemo />)
    const figure = screen.getByRole('figure', { name: /example: one application climbing/i })
    expect(screen.getByText('01/06')).toBeInTheDocument()

    // Pause on hover
    fireEvent.mouseEnter(figure)
    act(() => vi.advanceTimersByTime(3000))
    expect(screen.getByText('01/06')).toBeInTheDocument()

    // Resume on leave & advance through all 6 stages including HOLD_MS * 1.6 on stage 6
    fireEvent.mouseLeave(figure)
    for (let i = 0; i < 5; i++) {
      act(() => vi.advanceTimersByTime(2200))
    }
    expect(screen.getByText('06/06')).toBeInTheDocument()

    act(() => vi.advanceTimersByTime(2200 * 1.6))
    expect(screen.getByText('01/06')).toBeInTheDocument()
  })

  it('covers PrivacyFlow & ProblemShowcase when not yet in view', () => {
    vi.spyOn(motion, 'prefersReducedMotion').mockReturnValue(false)
    class MockObserver {
      observe = vi.fn()
      disconnect = vi.fn()
      unobserve = vi.fn()
      takeRecords = () => []
      root = null
      rootMargin = ''
      thresholds = []
    }
    vi.stubGlobal('IntersectionObserver', MockObserver)

    render(
      <div>
        <PrivacyFlow />
        <ProblemShowcase />
      </div>,
    )
    expect(screen.getByText('Shared model')).toBeInTheDocument()
    expect(screen.getByText('Arcadia Bank')).toBeInTheDocument()
  })

  it('covers StageExplorer ArrowRight, ArrowLeft, and unhandled key navigation', () => {
    render(<StageExplorer />)
    const firstTab = screen.getByRole('tab', { name: /saved/i })
    firstTab.focus()

    fireEvent.keyDown(firstTab, { key: 'Tab' })
    fireEvent.keyDown(firstTab, { key: 'ArrowRight' })
    const secondTab = screen.getByRole('tab', { name: /applied/i })
    expect(secondTab).toHaveAttribute('aria-selected', 'true')

    fireEvent.keyDown(secondTab, { key: 'ArrowLeft' })
    expect(firstTab).toHaveAttribute('aria-selected', 'true')
  })
})
