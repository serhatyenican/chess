import InvitePlayerForm from '../components/InvitePlayerForm'
import InvitesList from '../components/InvitesList'
import MyGames from '../components/MyGames'
import StartGameButton from '../components/StartGameButton'
import styles from './StartPage.module.css'

/**
 * The start page: "Play solo" starts a game where one person moves both sides, "Invite a player" one for an opponent
 * chosen by username (ADR 0021), with the time control picked next to it (ADR 0018). Either opens the new game's page.
 * Below them, the games the logged-in user is invited to (#228), shown only if there are any, and their own games
 * (#208).
 */
function StartPage() {
  return (
    <div className={styles.page}>
      <div className={styles.start}>
        <section className="card" aria-labelledby="play-solo">
          <h2 id="play-solo">Play solo</h2>
          <p className={styles.lead}>You move both sides.</p>
          <StartGameButton mode="SOLO">Play solo</StartGameButton>
        </section>
        <section className="card" aria-labelledby="invite-a-player">
          <h2 id="invite-a-player">Invite a player</h2>
          <p className={styles.lead}>Play someone by username.</p>
          <InvitePlayerForm />
        </section>
      </div>
      <InvitesList />
      <MyGames />
    </div>
  )
}

export default StartPage
