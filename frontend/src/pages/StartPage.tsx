import InvitePlayerForm from '../components/InvitePlayerForm'
import InvitesList from '../components/InvitesList'
import MyGames from '../components/MyGames'
import StartGameButton from '../components/StartGameButton'

/**
 * The start page: "Play solo" starts a game where one person moves both sides, "Invite a player" one for an opponent
 * chosen by username (ADR 0021), with the time control picked next to it (ADR 0018). Either opens the new game's page.
 * Below them, the games the logged-in user is invited to (#228), shown only if there are any, and their own games
 * (#208).
 */
function StartPage() {
  return (
    <section>
      {/* A div, not a paragraph: the button shows its error in a <p> of its own, and a <p> can't contain another. */}
      <div>
        <StartGameButton>Play solo</StartGameButton>
      </div>
      <InvitePlayerForm />
      <InvitesList />
      <MyGames />
    </section>
  )
}

export default StartPage
