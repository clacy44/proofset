import { useEffect, useState } from 'react'

/**
 * Holds what arrived for exactly one render and then puts it away, so a surface can hand it to a child that takes it in an effect (the
 * child's effects run before this one's, in the same commit) and be asked for the same job again later. Give it a new object for each
 * arrival: a value equal to the last one is not seen as an arrival.
 */
export function useGivenOnce<T>(arrived: T | undefined): T | undefined {
  const [given, setGiven] = useState<T>()
  useEffect(() => {
    if (arrived !== undefined) setGiven(arrived)
  }, [arrived])
  useEffect(() => {
    if (given !== undefined) setGiven(undefined)
  }, [given])
  return given
}
