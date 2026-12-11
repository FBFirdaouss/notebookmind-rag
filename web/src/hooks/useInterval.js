import { useEffect, useRef } from 'react'

/**
 * Intervalle dont le callback peut changer sans reinitialiser le timer.
 */
export function useInterval(callback, delay, enabled = true) {
  const savedCallback = useRef(callback)

  useEffect(() => {
    savedCallback.current = callback
  }, [callback])

  useEffect(() => {
    if (!enabled || delay === null || delay === undefined) {
      return undefined
    }
    const id = setInterval(() => savedCallback.current(), delay)
    return () => clearInterval(id)
  }, [delay, enabled])
}
