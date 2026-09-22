import { useEffect, useRef } from 'react'
const eventName = 'healthpal:personal-data-changed'
export function notifyPersonalChange(path: string) {
  if (/^\/(facts|fact-operations|goals|goal-operations|questions|reviews|conversations|workouts|nutrition|routines)(\/|$)/.test(path)) window.dispatchEvent(new Event(eventName))
}
export function usePersonalRefresh(refresh: () => void | Promise<void>, focus = true) {
  const callback = useRef(refresh); callback.current = refresh
  useEffect(() => {
    let timer: ReturnType<typeof setTimeout> | undefined
    const run = () => { clearTimeout(timer); timer = setTimeout(() => { if (!document.hidden) void callback.current() }, 80) }
    window.addEventListener(eventName, run)
    if (focus) { window.addEventListener('focus', run); document.addEventListener('visibilitychange', run) }
    return () => { clearTimeout(timer); window.removeEventListener(eventName, run); window.removeEventListener('focus', run); document.removeEventListener('visibilitychange', run) }
  }, [focus])
}
