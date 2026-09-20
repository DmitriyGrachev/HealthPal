import React from 'react'
import ReactDOM from 'react-dom/client'
import { BrowserRouter } from 'react-router-dom'
import { SessionProvider } from './app/SessionProvider'
import { App } from './app/App'
import './styles/theme.css'

ReactDOM.createRoot(document.getElementById('root')!).render(
  <React.StrictMode><BrowserRouter basename="/app"><SessionProvider><App /></SessionProvider></BrowserRouter></React.StrictMode>,
)
