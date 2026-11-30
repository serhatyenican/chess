import { Client, type IMessage, type StompConfig } from '@stomp/stompjs'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { NEW_GAME } from '../test/games'
import { liveGameUrl, watchGame } from './liveGame'
import { savePlayerToken } from './playerTokens'

// The real module, not the fake every other test gets from setup.ts. The STOMP library's Client is replaced by a stub,
// so the test can see how the module configures it and play the server's part by calling its callbacks.
vi.unmock('./liveGame')
vi.mock('@stomp/stompjs')

afterEach(() => {
  vi.resetAllMocks()
})

/** The Client the module created, with the configuration it was given. */
function createdClient() {
  const client = vi.mocked(Client).mock.instances[0]
  const config = vi.mocked(Client).mock.calls[0][0] as StompConfig
  return { client, config }
}

function listener() {
  return { onGame: vi.fn(), onPresence: vi.fn(), onConnected: vi.fn(), onDisconnected: vi.fn() }
}

describe('watchGame', () => {
  it('connects to the endpoint on the page host, with reconnects and heartbeats', () => {
    watchGame(NEW_GAME.id, listener())

    const { client, config } = createdClient()
    expect(config.brokerURL).toBe(`ws://${window.location.host}/api/ws`)
    expect(config.reconnectDelay).toBe(5000)
    expect(config.heartbeatIncoming).toBe(10_000)
    expect(config.heartbeatOutgoing).toBe(10_000)
    expect(client.activate).toHaveBeenCalledOnce()
  })

  it("sends this browser's player token when it connects, read again before every connect", () => {
    watchGame(NEW_GAME.id, listener())
    const { client, config } = createdClient()

    config.beforeConnect!(client)
    expect(client.connectHeaders).toEqual({})

    savePlayerToken(NEW_GAME.id, 'joiner-token')
    config.beforeConnect!(client)
    expect(client.connectHeaders).toEqual({ Authorization: 'Bearer joiner-token' })
  })

  it('subscribes to the game once connected, and passes every pushed game on', () => {
    const games = listener()
    watchGame(NEW_GAME.id, games)
    const { client, config } = createdClient()

    config.onConnect!({} as never)

    expect(games.onConnected).toHaveBeenCalledOnce()
    const [destination, onMessage] = vi.mocked(client.subscribe).mock.calls[0]
    expect(destination).toBe(`/topic/games/${NEW_GAME.id}`)
    onMessage({ body: JSON.stringify(NEW_GAME) } as IMessage)
    expect(games.onGame).toHaveBeenCalledExactlyOnceWith(NEW_GAME)
  })

  it("subscribes to the game's presence after the game itself, and passes it on", () => {
    const games = listener()
    watchGame(NEW_GAME.id, games)
    const { client, config } = createdClient()

    config.onConnect!({} as never)

    const destinations = vi.mocked(client.subscribe).mock.calls.map(([destination]) => destination)
    expect(destinations).toEqual([`/topic/games/${NEW_GAME.id}`, `/topic/games/${NEW_GAME.id}/presence`])
    const onPresence = vi.mocked(client.subscribe).mock.calls[1][1]
    onPresence({ body: '{"whiteOnline":true,"blackOnline":false}' } as IMessage)
    expect(games.onPresence).toHaveBeenCalledExactlyOnceWith({ whiteOnline: true, blackOnline: false })
  })

  it('reports a lost connection', () => {
    const games = listener()
    watchGame(NEW_GAME.id, games)

    createdClient().config.onWebSocketClose!({} as CloseEvent)

    expect(games.onDisconnected).toHaveBeenCalledOnce()
  })

  it('closes the connection when the returned function is called', () => {
    const stop = watchGame(NEW_GAME.id, listener())

    stop()

    expect(createdClient().client.deactivate).toHaveBeenCalledOnce()
  })
})

describe('liveGameUrl', () => {
  it('uses ws for a page loaded over http', () => {
    expect(liveGameUrl({ protocol: 'http:', host: 'localhost:5173' })).toBe('ws://localhost:5173/api/ws')
  })

  it('uses wss for a page loaded over https', () => {
    expect(liveGameUrl({ protocol: 'https:', host: 'chess.example.org' })).toBe('wss://chess.example.org/api/ws')
  })
})
