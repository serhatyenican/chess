import StartGameButton from '../components/StartGameButton'

/**
 * The start page: "Play solo" starts a game where one person moves both sides, "Play a friend" one that waits for a
 * friend to join through its link. Either opens the new game's page.
 */
function StartPage() {
  return (
    <section>
      {/* Divs, not paragraphs: a button shows its error in a <p> of its own, and a <p> can't contain another. */}
      <div>
        <StartGameButton>Play solo</StartGameButton>
      </div>
      <div>
        <StartGameButton mode="FRIEND">Play a friend</StartGameButton>
      </div>
    </section>
  )
}

export default StartPage
