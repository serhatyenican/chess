import { colorName } from '../chess/colors'
import type { DrawOfferView } from '../pages/viewer'
import styles from './DrawOffer.module.css'

type DrawOfferProps = {
  view: DrawOfferView
  /** True while a request is being sent, so no second one can start. */
  disabled: boolean
  /** Removes the open offer: the offerer withdraws it, the other player declines it. */
  onCancel: () => void
  onAccept: () => void
}

/**
 * The open draw offer in a running friend game (ADR 0017), if any, with what the player may do about it: withdraw
 * their own, or accept or decline the opponent's. Making an offer is a button among the page's other actions.
 *
 * It is a plain part of the page, not a pop-up, so it never hides the board while a player thinks about an offer; they
 * may also simply move, which declines it. The line about the offer is a status region that stays on the page while
 * the game runs, empty without an offer, so a screen reader announces a new offer as its text appears.
 */
function DrawOffer({ view, disabled, onCancel, onAccept }: DrawOfferProps) {
  // The same elements with or without an offer, so React keeps the status line instead of drawing a new one: a screen
  // reader announces changes to a status region it already knows, not a new one.
  return (
    <div className={view.kind === 'noOffer' ? styles.none : styles.notice}>
      <p role="status" className={styles.status}>
        {offerText(view)}
      </p>
      {view.kind !== 'noOffer' && (
        <p className={styles.buttons}>
          {view.kind === 'toYou' && (
            <button type="button" className="primary" onClick={onAccept} disabled={disabled}>
              Accept
            </button>
          )}
          <button type="button" onClick={onCancel} disabled={disabled}>
            {view.kind === 'toYou' ? 'Decline' : 'Withdraw'}
          </button>
        </p>
      )}
    </div>
  )
}

function offerText(view: DrawOfferView): string {
  switch (view.kind) {
    case 'noOffer':
      return ''
    case 'yours':
      return 'You offered a draw.'
    case 'toYou':
      return `${colorName(view.by)} offers a draw.`
  }
}

export default DrawOffer
