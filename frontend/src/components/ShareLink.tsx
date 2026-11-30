import { useEffect, useId, useRef, useState } from 'react'

/** How long "Copied" stays after the link was copied. */
export const COPIED_MS = 2000

type CopyState = 'idle' | 'copied' | 'failed'

/**
 * A game's link with a Copy button, for the creator of a friend game to send to their friend.
 * <p>
 * The link is always shown in a read-only field, so it can also be selected and copied by hand. That is the fallback
 * when copying fails: the browser offers `navigator.clipboard` only on secure pages (https, or localhost), so it is
 * missing when the dev server is opened from a phone over plain http, and the user may also refuse access.
 */
function ShareLink({ url }: { url: string }) {
  const [copy, setCopy] = useState<CopyState>('idle')
  const field = useRef<HTMLInputElement>(null)
  const fieldId = useId()

  // "Copied" goes away after a moment. The cleanup stops the timer if the panel goes away first.
  useEffect(() => {
    if (copy !== 'copied') return
    const timer = setTimeout(() => setCopy('idle'), COPIED_MS)
    return () => clearTimeout(timer)
  }, [copy])

  async function handleCopy() {
    try {
      // Throws a TypeError where `navigator.clipboard` doesn't exist, and rejects if the user refuses access.
      await navigator.clipboard.writeText(url)
      setCopy('copied')
    } catch {
      setCopy('failed')
      field.current?.focus()
      field.current?.select()
    }
  }

  return (
    <div>
      <label htmlFor={fieldId}>Send this link to your friend:</label>{' '}
      <input
        id={fieldId}
        ref={field}
        type="text"
        readOnly
        value={url}
        // As wide as the space allows, up to about a whole link on a desktop, so it fits a phone screen too. The
        // border and padding count into the width, or 100% would stick out past the edge.
        style={{ width: '100%', maxWidth: '40em', boxSizing: 'border-box' }}
        onFocus={(event) => event.currentTarget.select()}
      />{' '}
      <button type="button" onClick={handleCopy}>
        Copy
      </button>{' '}
      <span aria-live="polite">
        {copy === 'copied' && 'Copied'}
        {copy === 'failed' && "Copying didn't work. Select the link and copy it."}
      </span>
    </div>
  )
}

export default ShareLink
