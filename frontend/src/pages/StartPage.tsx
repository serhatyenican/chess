import { useState } from 'react'
import { TIME_CONTROLS, timeControlLabel } from '../chess/timeControls'
import MyGames from '../components/MyGames'
import StartGameButton from '../components/StartGameButton'

/** The value of the "No limit" option; the others are their index in TIME_CONTROLS. */
const NO_LIMIT = ''

/**
 * The start page: "Play solo" starts a game where one person moves both sides, "Play a friend" one that waits for a
 * friend to join through its link, with the time control picked next to it (ADR 0018). Either opens the new game's
 * page. Below them, the logged-in user's games (#208).
 */
function StartPage() {
  // The select's value: an <option> carries only a string, so it is NO_LIMIT or an index into TIME_CONTROLS.
  const [selected, setSelected] = useState(NO_LIMIT)
  const timeControl = selected === NO_LIMIT ? undefined : TIME_CONTROLS[Number(selected)]

  return (
    <section>
      {/* Divs, not paragraphs: a button shows its error in a <p> of its own, and a <p> can't contain another. */}
      <div>
        <StartGameButton>Play solo</StartGameButton>
      </div>
      <div>
        {/* The select comes first, so the button's error appears below both. */}
        <label>
          Time control{' '}
          <select value={selected} onChange={(e) => setSelected(e.target.value)}>
            <option value={NO_LIMIT}>No limit</option>
            {TIME_CONTROLS.map((tc, index) => (
              <option key={index} value={index}>
                {timeControlLabel(tc)}
              </option>
            ))}
          </select>
        </label>{' '}
        <StartGameButton mode="FRIEND" timeControl={timeControl}>
          Play a friend
        </StartGameButton>
      </div>
      <MyGames />
    </section>
  )
}

export default StartPage
