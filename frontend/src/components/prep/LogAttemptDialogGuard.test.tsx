import { describe, it, expect, vi } from 'vitest'
import { fireEvent, render } from '@testing-library/react'
import type { ReactNode } from 'react'

vi.mock('@/components/ui/dialog', () => ({
  Dialog: ({ children }: { children: ReactNode }) => <div>{children}</div>,
  DialogContent: ({ children }: { children: ReactNode }) => <div>{children}</div>,
  DialogHeader: ({ children }: { children: ReactNode }) => <div>{children}</div>,
  DialogTitle: ({ children }: { children: ReactNode }) => <h2>{children}</h2>,
  DialogDescription: ({ children }: { children: ReactNode }) => <p>{children}</p>,
  DialogFooter: ({ children }: { children: ReactNode }) => <div>{children}</div>,
}))

import { LogAttemptDialog } from '@/components/prep/LogAttemptDialog'

describe('LogAttemptDialog guard white-box coverage', () => {
  it('returns early when handleSubmit fires while question is null', () => {
    const onSubmit = vi.fn()
    const { container } = render(
      <LogAttemptDialog isSaving={false} question={null} onSubmit={onSubmit} onClose={vi.fn()} />,
    )
    const form = container.querySelector('form')!
    fireEvent.submit(form)
    expect(onSubmit).not.toHaveBeenCalled()
  })
})
