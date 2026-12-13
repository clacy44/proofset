/**
 * Where the cursor goes in the maker once a job the person was taken back to has been shown: the first design that job made and that is
 * still waiting to be looked at (its first button), else the one action. While the list of designs is being read the first one the job made
 * is the answer, and the focus waits for the list.
 */
export function firstMadeCard(made: readonly string[], listed: readonly string[], loading: boolean): string {
  const waiting = made.find((id) => listed.includes(id))
  if (waiting !== undefined) return waiting
  const first = made[0]
  return loading && first !== undefined ? first : 'action'
}
