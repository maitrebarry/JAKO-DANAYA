import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import './index.css'
import './styles/ubold-theme.css'
import App from './App'
import { registerServiceWorker } from './registerServiceWorker'
import { installerBoutiqueChoisie } from './config/boutiqueChoisie'
import { bloquerMoletteSurNombres } from './config/moletteNombres'
import { proteger as protegerDeLaTraduction } from './config/traductionNavigateur'

protegerDeLaTraduction();
installerBoutiqueChoisie();
bloquerMoletteSurNombres();

// Global handlers to surface unhandled errors/rejections in development
window.addEventListener('error', (ev) => {
  // eslint-disable-next-line no-console
  console.error('Unhandled error captured (window.error)', ev.error || ev.message, ev);
});
window.addEventListener('unhandledrejection', (ev) => {
  // eslint-disable-next-line no-console
  console.error('Unhandled promise rejection', ev.reason);
});

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <App />
  </StrictMode>,
)

// Register PWA service worker (non-blocking) — production only, to avoid
// stale cache-first content when testing locally with `npm run dev`.
if (import.meta.env.PROD) {
  registerServiceWorker();
}
