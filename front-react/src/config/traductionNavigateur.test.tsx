import { act } from 'react';
import { createRoot } from 'react-dom/client';
import { describe, expect, it } from 'vitest';
import { proteger } from './traductionNavigateur';

/** Fait comme Google Traduction : chaque texte est remplacé par un <font> contenant la traduction. */
function traduire(racine: HTMLElement) {
  const textes: Text[] = [];
  const parcours = document.createTreeWalker(racine, NodeFilter.SHOW_TEXT);
  while (parcours.nextNode()) textes.push(parcours.currentNode as Text);
  for (const texte of textes) {
    const font = document.createElement('font');
    font.textContent = `[fr] ${texte.data}`;
    texte.parentNode!.replaceChild(font, texte);
  }
}

// Textes qui apparaissent et disparaissent selon le contenu du panier, comme sur la page de vente.
const Panier = ({ produits }: { produits: string[] }) => (
  <div>
    <p>{produits.length > 2 ? 'Remise ' : null}{produits.length > 1 ? 'Total ' : null}{`${produits.length} produit(s)`}</p>
    <ul>{produits.map(p => <li key={p}>{p}</li>)}</ul>
  </div>
);

describe('page traduite par le navigateur', () => {
  const essai = () => {
    const div = document.createElement('div');
    document.body.appendChild(div);
    const racine = createRoot(div);
    try {
      act(() => racine.render(<Panier produits={['Riz', 'Sucre']} />));
      traduire(div);
      act(() => racine.render(<Panier produits={['Riz', 'Sucre', 'Huile']} />));
      act(() => racine.render(<Panier produits={['Sucre']} />));
      return div.querySelectorAll('li').length;
    } finally {
      act(() => racine.unmount());
      div.remove();
    }
  };

  it('sans protection, la page plante (la panne des clients)', () => {
    // NotFoundError : la même erreur que dans la console du client (insertBefore / removeChild).
    let erreur: unknown;
    try { essai(); } catch (e) { erreur = e; }
    expect((erreur as DOMException)?.name).toBe('NotFoundError');
  });

  it("avec la protection, le panier continue de s'afficher", () => {
    proteger();
    expect(essai()).toBe(1);
  });
});
