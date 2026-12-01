import { act, render, screen } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { FlapText } from '@/components/board/FlapText'
import * as motion from '@/lib/motion'

describe('FlapText count-up animation', () => {
  afterEach(() => {
    vi.restoreAllMocks()
  })

  it('animates positive integers via requestAnimationFrame when motion is allowed and cancels on unmount', () => {
    vi.spyOn(motion, 'prefersReducedMotion').mockReturnValue(false)
    let rafCallback: FrameRequestCallback | undefined
    const cancelSpy = vi.spyOn(window, 'cancelAnimationFrame').mockImplementation(() => {})
    vi.spyOn(window, 'requestAnimationFrame').mockImplementation((cb) => {
      rafCallback = cb
      return 77
    })
    vi.spyOn(performance, 'now').mockReturnValue(1000)

    const { unmount } = render(<FlapText value={100} />)
    expect(screen.getByRole('text', { name: '100' })).toBeInTheDocument()

    act(() => {
      rafCallback?.(1325)
    })
    act(() => {
      rafCallback?.(2000)
    })

    unmount()
    expect(cancelSpy).toHaveBeenCalled()
  })
})
