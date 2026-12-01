import { act, render, screen } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { ProgressRing } from '@/components/dashboard/ProgressRing'

describe('ProgressRing white-box coverage', () => {
  afterEach(() => {
    vi.restoreAllMocks()
  })

  it('draws arc on animation frame and supports max <= 0, small sizes, and custom children', () => {
    let rafCb: FrameRequestCallback | undefined
    vi.spyOn(window, 'requestAnimationFrame').mockImplementation((cb) => {
      rafCb = cb
      return 1
    })

    const { rerender } = render(<ProgressRing value={3} max={10} label="Progress" />)
    expect(screen.getByText('30%')).toBeInTheDocument()

    act(() => {
      rafCb?.(16)
    })

    rerender(
      <ProgressRing value={1} max={0} size={72} label="Small">
        <span>Custom</span>
      </ProgressRing>,
    )
    expect(screen.getByText('Custom')).toBeInTheDocument()
  })
})
