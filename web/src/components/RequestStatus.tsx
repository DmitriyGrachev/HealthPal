export function RequestStatus({ message, error = false, retry }: { message: string; error?: boolean; retry?: () => void }) {
  return <div className={error ? 'request-status error' : 'request-status'} role={error ? 'alert' : 'status'}>
    <p>{message}</p>{retry ? <button className="text-button" type="button" onClick={retry}>Попробовать ещё раз</button> : null}
  </div>
}
