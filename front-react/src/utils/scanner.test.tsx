import { useState } from 'react';
import { act, render, screen } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { cleCodeBarres, useScanner } from './scanner';

const SIGNES_AZERTY: Record<string, string> = { '0': 'à', '1': '&', '2': 'é', '3': '"', '4': "'", '5': '(', '6': '-', '7': 'è', '8': '_', '9': 'ç' };
let heure = 1000;

/** Tape comme un clavier : keydown puis, si rien ne l'empêche, le signe s'écrit dans le champ. */
const taper = (texte: string, ecart: number, fin: string | null = 'Enter', azerty = false) => {
  const cible = (document.activeElement ?? document.body) as HTMLElement;
  let finBloquee = false;
  const touche = (key: string, code: string) => {
    heure += ecart;
    const e = new KeyboardEvent('keydown', { key, code, bubbles: true, cancelable: true });
    Object.defineProperty(e, 'timeStamp', { value: heure });
    cible.dispatchEvent(e);
    return e.defaultPrevented;
  };
  act(() => {
    for (const c of texte) {
      const signe = azerty ? SIGNES_AZERTY[c] : c;
      if (!touche(signe, `Digit${c}`) && cible instanceof HTMLInputElement) {
        Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value')!.set!.call(cible, cible.value + signe);
        cible.dispatchEvent(new Event('input', { bubbles: true }));
      }
    }
    if (fin) finBloquee = touche(fin, fin);
  });
  return finBloquee;
};

const Essai = ({ onScan }: { onScan: (c: string) => void }) => {
  const [v, setV] = useState('500');
  useScanner(onScan);
  return <input aria-label="montant" value={v} onChange={e => setV(e.target.value)} />;
};

describe('scanner de code-barres', () => {
  const onScan = vi.fn();
  beforeEach(() => { vi.useFakeTimers(); onScan.mockClear(); heure += 5000; render(<Essai onScan={onScan} />); });
  afterEach(() => vi.useRealTimers());

  it('lit un code sans curseur dans un champ', () => {
    expect(taper('3274080005003', 10)).toBe(true);
    expect(onScan).toHaveBeenCalledExactlyOnceWith('3274080005003');
  });

  it('remet le champ actif comme avant et bloque Entrée', () => {
    screen.getByLabelText('montant').focus();
    expect(taper('3274080005003', 10)).toBe(true);
    expect((screen.getByLabelText('montant') as HTMLInputElement).value).toBe('500');
    expect(onScan).toHaveBeenCalledTimes(1);
  });

  it('lit les bons chiffres sur un clavier français', () => {
    taper('3274080005003', 10, 'Enter', true);
    expect(onScan).toHaveBeenCalledWith('3274080005003');
  });

  it('lit un scanner réglé sans Entrée', () => {
    taper('3274080005003', 10, null);
    expect(onScan).not.toHaveBeenCalled();
    act(() => { vi.advanceTimersByTime(200); });
    expect(onScan).toHaveBeenCalledWith('3274080005003');
  });

  it('laisse tranquille une personne qui tape', () => {
    screen.getByLabelText('montant').focus();
    expect(taper('1234567', 90)).toBe(false);
    act(() => { vi.advanceTimersByTime(500); });
    expect(onScan).not.toHaveBeenCalled();
    expect((screen.getByLabelText('montant') as HTMLInputElement).value).toBe('5001234567');
  });

  it('sépare deux lectures qui se suivent', () => {
    taper('3274080005003', 10);
    taper('6111245000018', 10);
    expect(onScan.mock.calls).toEqual([['3274080005003'], ['6111245000018']]);
  });

  it('ignore les zéros de tête à la comparaison', () => {
    expect(cleCodeBarres('0012345')).toBe(cleCodeBarres(' 12345'));
    expect(cleCodeBarres(null)).toBe('');
  });
});
