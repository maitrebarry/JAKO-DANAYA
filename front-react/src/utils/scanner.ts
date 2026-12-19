import { useEffect, useRef } from 'react';
import Swal from 'sweetalert2';

/*
 * Un lecteur de code-barres se comporte comme un clavier très rapide : il « tape » le code puis,
 * en général, Entrée. On le reconnaît à sa vitesse, quel que soit le champ où se trouve le curseur.
 */
const ECART_MAX = 100; // ms entre deux caractères
const MOYENNE_MAX = 50; // ms : hors de portée d'une personne
const LONGUEUR_MIN = 6;
const SILENCE = 150; // ms : fin de lecture pour les scanners réglés sans Entrée

const CHAMPS_TEXTE = ['text', 'number', 'search', 'tel', 'email', 'password', 'url'];

/** Clé de comparaison de deux codes : les zéros de tête varient d'un scanner à l'autre. */
export const cleCodeBarres = (code?: string | null): string =>
  String(code ?? '').replace(/\s+/g, '').toUpperCase().replace(/^0+/, '');

/** Sur un clavier français, un scanner fait sortir « &é"' » au lieu de 1234 : on lit la touche, pas le signe. */
const caractere = (e: KeyboardEvent): string => {
  const chiffre = /^(?:Digit|Numpad)(\d)$/.exec(e.code || '');
  return chiffre ? chiffre[1] : e.key;
};

/** Remet dans le champ ce qui s'y trouvait avant que le scanner n'y écrive. */
const restaurer = (champ: HTMLInputElement | HTMLTextAreaElement, valeur: string) => {
  if (champ.value === valeur) return;
  const proto = champ instanceof HTMLTextAreaElement ? HTMLTextAreaElement.prototype : HTMLInputElement.prototype;
  Object.getOwnPropertyDescriptor(proto, 'value')?.set?.call(champ, valeur);
  champ.dispatchEvent(new Event('input', { bubbles: true }));
};

/** Appelle onScan(code) à chaque lecture. Sans scanner, la saisie au clavier n'est pas touchée. */
export function useScanner(onScan: (code: string) => void) {
  const rappel = useRef(onScan);
  useEffect(() => { rappel.current = onScan; });

  useEffect(() => {
    let code = '';
    let debut = 0;
    let dernier = 0;
    let champ: HTMLInputElement | HTMLTextAreaElement | null = null;
    let avant = '';
    let minuterie: number | undefined;

    const oublier = () => { code = ''; champ = null; window.clearTimeout(minuterie); };

    const lu = (): boolean =>
      code.length >= LONGUEUR_MIN && (dernier - debut) / (code.length - 1) <= MOYENNE_MAX;

    const terminer = () => {
      const resultat = code;
      const cible = champ;
      const valeur = avant;
      oublier();
      if (cible) restaurer(cible, valeur);
      rappel.current(resultat);
    };

    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Shift' || e.key === 'CapsLock') return;
      const suite = code !== '' && e.timeStamp - dernier <= ECART_MAX;
      if (e.key === 'Enter' || e.key === 'Tab') {
        if (suite && lu()) {
          // Sans cela, Entrée enregistrerait la vente ou cliquerait sur le bouton actif.
          e.preventDefault();
          e.stopImmediatePropagation();
          terminer();
        } else {
          oublier();
        }
        return;
      }
      // Touche maintenue, raccourci, flèche : ce n'est pas un scanner.
      if (e.repeat || e.ctrlKey || e.altKey || e.metaKey || e.key.length !== 1) { oublier(); return; }
      if (!suite) {
        oublier();
        debut = e.timeStamp;
        const t = e.target;
        if (t instanceof HTMLTextAreaElement || (t instanceof HTMLInputElement && CHAMPS_TEXTE.includes(t.type))) {
          champ = t;
          avant = t.value;
        }
      }
      code += caractere(e);
      dernier = e.timeStamp;
      window.clearTimeout(minuterie);
      minuterie = window.setTimeout(() => {
        if (code.length >= 8 && /^\d+$/.test(code) && lu()) terminer();
        else oublier();
      }, SILENCE);
    };

    window.addEventListener('keydown', onKeyDown, true);
    return () => { window.removeEventListener('keydown', onKeyDown, true); window.clearTimeout(minuterie); };
  }, []);
}

let audio: AudioContext | null = null;
const bip = (ok: boolean) => {
  try {
    audio = audio ?? new AudioContext();
    const son = audio.createOscillator();
    const volume = audio.createGain();
    son.frequency.value = ok ? 1200 : 250;
    volume.gain.value = 0.08;
    son.connect(volume).connect(audio.destination);
    son.start();
    son.stop(audio.currentTime + (ok ? 0.08 : 0.35));
  } catch { /* pas de son sur cet appareil */ }
};

/** Retour court et non bloquant : on peut scanner l'article suivant sans rien fermer. */
export const annoncerScan = (ok: boolean, titre: string, detail?: string) => {
  bip(ok);
  Swal.fire({
    toast: true,
    position: 'top',
    customClass: { container: 'annonce-scan' },
    icon: ok ? 'success' : 'warning',
    title: titre,
    text: detail,
    showConfirmButton: false,
    timer: ok ? 1500 : 5000,
  });
};
