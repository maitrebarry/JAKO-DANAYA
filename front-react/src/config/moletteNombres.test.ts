import { expect, it } from 'vitest';
import { bloquerMoletteSurNombres } from './moletteNombres';

it('la molette fait quitter le champ nombre, sans toucher aux autres champs', () => {
  bloquerMoletteSurNombres();
  document.body.innerHTML = '<input type="number" id="n" /><input type="text" id="t" />';
  const n = document.getElementById('n')!, t = document.getElementById('t')!;
  n.focus();
  n.dispatchEvent(new WheelEvent('wheel', { bubbles: true }));
  expect(document.activeElement).not.toBe(n);
  t.focus();
  t.dispatchEvent(new WheelEvent('wheel', { bubbles: true }));
  expect(document.activeElement).toBe(t);
});
