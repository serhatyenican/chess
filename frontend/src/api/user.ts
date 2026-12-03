import type { components } from './schema'

// The account types, generated from the backend's OpenAPI spec like those in game.ts (ADR 0012, ADR 0019).

/** A logged-in user, as the session and sign-up endpoints return it. */
export type User = components['schemas']['UserResponse']

export type LogInRequest = components['schemas']['LogInRequest']

export type SignUpRequest = components['schemas']['SignUpRequest']

/**
 * What a username may be: 3–20 letters, digits or _ (ADR 0019), the same rule as the backend's
 * `User.USERNAME_PATTERN`. For an input's `pattern`, so the browser refuses anything else before it is sent.
 */
export const USERNAME_PATTERN = '[A-Za-z0-9_]{3,20}'
