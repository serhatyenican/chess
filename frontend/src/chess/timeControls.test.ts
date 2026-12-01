import { describe, expect, it } from 'vitest'
import { TIME_CONTROLS, timeControlLabel } from './timeControls'

describe('timeControls', () => {
  it('offers the time controls the server accepts, shortest first', () => {
    expect(TIME_CONTROLS.map(timeControlLabel)).toEqual(['3 + 2', '5 + 0', '10 + 0', '10 + 5', '30 + 0'])
  })
})
