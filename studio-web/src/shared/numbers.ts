/** The value nearest to a wanted number among some choices; the first of two equally near ones, and the wanted number when there are no choices. */
export function nearest(wanted: number, choices: readonly number[]): number {
  let best = choices[0] ?? wanted
  for (const c of choices) if (Math.abs(c - wanted) < Math.abs(best - wanted)) best = c
  return best
}
