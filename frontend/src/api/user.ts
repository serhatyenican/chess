import type { components } from './schema'

// The account types, generated from the backend's OpenAPI spec like those in game.ts (ADR 0012, ADR 0019).

/** A logged-in user, as the session and sign-up endpoints return it. */
export type User = components['schemas']['UserResponse']

export type LogInRequest = components['schemas']['LogInRequest']

export type SignUpRequest = components['schemas']['SignUpRequest']
