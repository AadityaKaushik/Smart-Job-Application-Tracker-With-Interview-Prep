import { act, fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { CodeInput } from '@/components/auth/CodeInput'
import { PasswordInput } from '@/components/auth/PasswordInput'
import { ProtectedRoute } from '@/components/auth/ProtectedRoute'
import { ResendCodeButton } from '@/components/auth/ResendCodeButton'
import * as useAuthModule from '@/hooks/use-auth'

describe('auth components white-box coverage', () => {
  afterEach(() => {
    vi.useRealTimers()
    vi.restoreAllMocks()
  })

  it('covers CodeInput typing, multi-digit paste, invalid paste, Backspace, and Arrow keys', () => {
    const onChange = vi.fn()
    render(<CodeInput value="12" onChange={onChange} autoFocus invalid />)
    const boxes = screen.getAllByRole('textbox')

    // ArrowLeft and ArrowRight
    fireEvent.keyDown(boxes[1]!, { key: 'ArrowLeft' })
    expect(boxes[0]).toHaveFocus()
    fireEvent.keyDown(boxes[0]!, { key: 'ArrowRight' })
    expect(boxes[1]).toHaveFocus()

    // Single-digit input and non-digit input
    fireEvent.change(boxes[2]!, { target: { value: '5' } })
    expect(onChange).toHaveBeenCalledWith('125')
    fireEvent.change(boxes[1]!, { target: { value: 'a' } })

    // Backspace on empty box (index 2 -> clears index 1) and on index 0
    fireEvent.keyDown(boxes[2]!, { key: 'Backspace' })
    expect(onChange).toHaveBeenCalledWith('1')
    fireEvent.keyDown(boxes[0]!, { key: 'Backspace' })
    fireEvent.keyDown(boxes[0]!, { key: 'Tab' })

    // Paste empty/non-digit then valid digits
    fireEvent.paste(boxes[0]!, { clipboardData: { getData: () => 'abc' } })
    fireEvent.paste(boxes[0]!, { clipboardData: { getData: () => '987654' } })
    expect(onChange).toHaveBeenCalledWith('987654')

    // Multi-character input triggers fillFrom via onChange
    fireEvent.change(boxes[0]!, { target: { value: '123' } })
    expect(onChange).toHaveBeenCalledWith('123')
  })

  it('covers PasswordInput show/hide toggle', () => {
    render(<PasswordInput aria-label="Password" />)
    const input = screen.getByLabelText('Password') as HTMLInputElement
    expect(input.type).toBe('password')

    fireEvent.click(screen.getByRole('button', { name: 'Show password' }))
    expect(input.type).toBe('text')

    fireEvent.click(screen.getByRole('button', { name: 'Hide password' }))
    expect(input.type).toBe('password')
  })

  it('covers ProtectedRoute sessionMessage screen', () => {
    vi.spyOn(useAuthModule, 'useAuth').mockReturnValue({
      user: undefined,
      isLoading: false,
      isAuthenticated: false,
      sessionMessage: 'Session expired',
      login: vi.fn(),
      register: vi.fn(),
      logout: vi.fn(),
    })

    render(
      <MemoryRouter initialEntries={['/applications']}>
        <Routes>
          <Route element={<ProtectedRoute />}>
            <Route path="/applications" element={<div>Secret</div>} />
          </Route>
        </Routes>
      </MemoryRouter>,
    )

    expect(screen.getByText('Your session has ended')).toBeInTheDocument()
  })

  it('covers ResendCodeButton countdown, success, and error states', async () => {
    vi.useFakeTimers()
    const onResend = vi
      .fn()
      .mockResolvedValueOnce(undefined)
      .mockRejectedValueOnce(new Error('fail'))
      .mockResolvedValueOnce(undefined)

    const { unmount } = render(<ResendCodeButton onResend={onResend} startCoolingDown={false} />)
    fireEvent.click(screen.getByRole('button', { name: 'Send a new code' }))
    unmount()

    render(<ResendCodeButton onResend={onResend} startCoolingDown />)
    const btn = screen.getByRole('button', { name: /send a new code in 60s/i })
    expect(btn).toBeDisabled()

    // Count down all 60 seconds
    for (let i = 0; i < 60; i++) {
      act(() => {
        vi.advanceTimersByTime(1000)
      })
    }

    const readyBtn = screen.getByRole('button', { name: 'Send a new code' })
    expect(readyBtn).not.toBeDisabled()

    // Failed resend
    await act(async () => {
      fireEvent.click(readyBtn)
    })
    expect(screen.getByRole('status')).toHaveTextContent('Could not send a new code. Try again in a minute.')

    // Successful resend
    await act(async () => {
      fireEvent.click(screen.getByRole('button', { name: 'Send a new code' }))
    })
    expect(screen.getByRole('status')).toHaveTextContent('A new code is on its way.')
  })
})
