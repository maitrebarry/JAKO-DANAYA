import { describe, expect, it } from 'vitest';
import { lireCodeBarres } from './lireCodeBarres';

const L = ['0001101', '0011001', '0010011', '0111101', '0100011', '0110001', '0101111', '0111011', '0110111', '0001011'];
const PARITE = ['LLLLLL', 'LLGLGG', 'LLGGLG', 'LLGGGL', 'LGLLGG', 'LGGLLG', 'LGGGLL', 'LGLGLG', 'LGLGGL', 'LGGLGL'];
const inverse = (b: string) => b.replace(/./g, c => (c === '0' ? '1' : '0'));

/** Dessine un EAN-13 ; `encre` épaissit les barres comme une mauvaise impression. */
function image(code: string, { module = 4, encre = 0, pente = 0 } = {}) {
  const d = [...code].map(Number);
  const gauche = d.slice(1, 7).map((n, i) => (PARITE[d[0]][i] === 'L' ? L[n] : [...inverse(L[n])].reverse().join('')));
  const barres = `101${gauche.join('')}01010${d.slice(7).map(n => inverse(L[n])).join('')}101`;
  const largeur = 700;
  const hauteur = 400;
  const gris = new Uint8ClampedArray(largeur * hauteur);
  const debut = (largeur - barres.length * module) / 2;
  const noir = (x: number) => barres[Math.floor((x - debut) / module)] === '1';
  for (let y = 0; y < hauteur; y++) for (let x = 0; x < largeur; x++) {
    const u = x + (y - hauteur / 2) * pente;
    gris[y * largeur + x] = noir(u) || noir(u - encre) ? 70 : 190;
  }
  return lireCodeBarres(gris, largeur, hauteur, 150);
}

describe('lecture des codes-barres par la caméra', () => {
  it('lit un EAN-13 net', () => expect(image('6181003014226')).toBe('6181003014226'));
  it('lit un code penché et imprimé trop gras', () => expect(image('6181003014226', { encre: 1.5, pente: 0.15 })).toBe('6181003014226'));
  it('refuse un code dont la clé de contrôle est fausse', () => expect(image('6181003014227')).toBeUndefined());
  it("ne lit rien quand il n'y a pas de code", () => expect(lireCodeBarres(new Uint8ClampedArray(700 * 400).fill(150), 700, 400, 150)).toBeUndefined());
});
