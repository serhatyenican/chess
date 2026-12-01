import { colorName } from '../chess/colors'
import type { DrawOfferView } from '../pages/viewer'

type DrawOfferProps = {
  view: DrawOfferView
  /** True while a request is being sent, so no second one can start. */
  disabled: boolean
  onOffer: () => void
  /** Removes the open offer: the offerer withdraws it, the other player declines it. */
  onCancel: () => void
  onAccept: () => void
}

/**
 * Draw offers in a running friend game (ADR 0017): the open offer, if any, and the buttons the viewer may use.
 *
 * It is a plain part of the page, not a pop-up, so it never hides the board while a player thinks about an offer; they
 * may also simply move, which declines it. The line about the offer is a status region that stays on the page while
 * the game runs, empty without an offer, so a screen reader announces a new offer as its text appears.
 */
function DrawOffer({ view, disabled, onOffer, onCancel, onAccept }: DrawOfferProps) {
  return (
    <>
      <p role="status" style={view.kind === 'noOffer' ? { margin: 0 } : undefined}>
        {offerText(view)}
      </p>
      <DrawOfferButtons view={view} disabled={disabled} onOffer={onOffer} onCancel={onCancel} onAccept={onAccept} />
    </>
  )
}

function DrawOfferButtons({ view, disabled, onOffer, onCancel, onAccept }: DrawOfferProps) {
  switch (view.kind) {
    case 'noOffer':
      return view.canOffer ? (
        <p>
          <button type="button" onClick={onOffer} disabled={disabled}>
            Offer draw
          </button>
        </p>
      ) : null
    case 'yours':
      return (
        <p>
          <button type="button" onClick={onCancel} disabled={disabled}>
            Withdraw
          </button>
        </p>
      )
    case 'toYou':
      return (
        <p style={{ display: 'flex', gap: 8 }}>
          <button type="button" onClick={onAccept} disabled={disabled}>
            Accept
          </button>
          <button type="button" onClick={onCancel} disabled={disabled}>
            Decline
          </button>
        </p>
      )
    case 'watching':
      return null
  }
}

function offerText(view: DrawOfferView): string {
  switch (view.kind) {
    case 'noOffer':
      return ''
    case 'yours':
      return 'You offered a draw.'
    case 'toYou':
    case 'watching':
      return `${colorName(view.by)} offers a draw.`
  }
}

export default DrawOffer
