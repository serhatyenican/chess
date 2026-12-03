import InvitePlayerForm from '../components/InvitePlayerForm'
import MyGames from '../components/MyGames'
import StartGameButton from '../components/StartGameButton'

/**
 * The start page: "Play solo" starts a game where one person moves both sides, "Invite a player" one for an opponent
 * chosen by username (ADR 0021), with the time control picked next to it (ADR 0018). Either opens the new game's page.
 * Below them, the logged-in user's games (#208).
 */
function StartPage() {
  return (
    <section>
      {/* A div, not a paragraph: the button shows its error in a <p> of its own, and a <p> can't contain another. */}
      <div>
        <StartGameButton>Play solo</StartGameButton>
      </div>
      <InvitePlayerForm />
      <MyGames />
    </section>
  )
}

export default StartPage
