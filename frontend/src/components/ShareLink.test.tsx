import { act, fireEvent, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import ShareLink, { COPIED_MS } from './ShareLink'

const URL = 'https://chess.example/games/41052abf-657d-4047-8741-e41cc9c17a9a'

afterEach(() => {
  vi.useRealTimers()
  vi.restoreAllMocks()
})

/**
 * Renders the panel. userEvent.setup() puts a fake clipboard on `navigator`, which the tests then spy on or remove,
 * so this has to come first.
 */
function renderShareLink() {
  const user = userEvent.setup()
  render(<ShareLink url={URL} />)
  return { user, field: screen.getByRole<HTMLInputElement>('textbox', { name: 'Send this link to your friend:' }) }
}

describe('ShareLink', () => {
  it('shows the link in a read-only field', () => {
    const { field } = renderShareLink()

    expect(field).toHaveValue(URL)
    expect(field).toHaveAttribute('readonly')
  })

  it('copies the link and says so for a moment', async () => {
    renderShareLink()
    const writeText = vi.spyOn(navigator.clipboard, 'writeText')
    // Only the timer that hides "Copied" is faked, so the test needn't wait for it. user-event's click waits on
    // timers of its own and would hang, so fireEvent clicks here; act lets React finish the copy and its update.
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] })

    await act(async () => fireEvent.click(screen.getByRole('button', { name: 'Copy' })))

    expect(writeText).toHaveBeenCalledExactlyOnceWith(URL)
    expect(screen.getByText('Copied')).toBeInTheDocument()

    act(() => vi.advanceTimersByTime(COPIED_MS))

    expect(screen.queryByText('Copied')).not.toBeInTheDocument()
  })

  it('selects the link for copying by hand when the clipboard refuses', async () => {
    const { user, field } = renderShareLink()
    vi.spyOn(navigator.clipboard, 'writeText').mockRejectedValue(new DOMException('Denied', 'NotAllowedError'))

    await user.click(screen.getByRole('button', { name: 'Copy' }))

    expect(screen.getByText("Copying didn't work. Select the link and copy it.")).toBeInTheDocument()
    expectSelected(field)
  })

  it('selects the link for copying by hand when there is no clipboard', async () => {
    const { user, field } = renderShareLink()
    // As on a page served over plain http, e.g. the dev server opened from a phone.
    Object.defineProperty(navigator, 'clipboard', { value: undefined, configurable: true })

    await user.click(screen.getByRole('button', { name: 'Copy' }))

    expect(screen.getByText("Copying didn't work. Select the link and copy it.")).toBeInTheDocument()
    expectSelected(field)
  })

  it('selects the whole link when the field is clicked', async () => {
    const { user, field } = renderShareLink()

    await user.click(field)

    expectSelected(field)
  })
})

function expectSelected(field: HTMLInputElement) {
  expect(field).toHaveFocus()
  expect([field.selectionStart, field.selectionEnd]).toEqual([0, URL.length])
}
