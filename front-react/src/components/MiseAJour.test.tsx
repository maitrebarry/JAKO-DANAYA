import { act, fireEvent, render, screen } from '@testing-library/react';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { MemoryRouter, useNavigate } from 'react-router-dom';
import MiseAJour, { TRAVAIL_TERMINE } from './MiseAJour';

let enLigne = 'v1';
const recharger = vi.fn();
const Page = () => { const n = useNavigate(); return <><input aria-label="champ" /><button data-maj onClick={() => n('/autre')}>aller</button></>; };
const ouvrir = () => render(<MemoryRouter><MiseAJour version="v1" recharger={recharger} /><Page /></MemoryRouter>);
// Par petits pas : React n'applique ses changements d'état qu'à la fin de chaque act().
const attendre = async (ms: number) => {
  for (let t = 0; t < ms; t += 500) await act(() => vi.advanceTimersByTimeAsync(500));
};

beforeEach(() => {
  enLigne = 'v1';
  recharger.mockClear();
  sessionStorage.clear();
  vi.useFakeTimers();
  vi.stubGlobal('fetch', vi.fn(async () => ({ ok: true, status: 200, json: async () => ({ version: enLigne }) })));
});
afterEach(() => { vi.useRealTimers(); vi.unstubAllGlobals(); });

it('ne fait rien tant que la version est la même', async () => {
  ouvrir();
  await attendre(120_000);
  expect(recharger).not.toHaveBeenCalled();
});

it('se met à jour seule, une seule fois, si rien n’est en cours', async () => {
  ouvrir();
  enLigne = 'v2';
  await attendre(35_000);
  expect(recharger).toHaveBeenCalledTimes(1);
  await attendre(120_000);
  expect(recharger).toHaveBeenCalledTimes(1);
});

it('ne coupe pas une saisie : attend le changement de page', async () => {
  ouvrir();
  fireEvent.input(screen.getByLabelText('champ'), { target: { value: '7' } });
  enLigne = 'v2';
  await attendre(120_000);
  expect(recharger).not.toHaveBeenCalled();
  expect(screen.getByText('Mettre à jour')).toBeTruthy();
  fireEvent.click(screen.getByText('aller'));
  await attendre(2_000);
  expect(recharger).toHaveBeenCalledTimes(1);
});

it('reprend dès que la vente est enregistrée', async () => {
  ouvrir();
  fireEvent.input(screen.getByLabelText('champ'), { target: { value: '7' } });
  enLigne = 'v2';
  await attendre(35_000);
  act(() => { window.dispatchEvent(new Event(TRAVAIL_TERMINE)); });
  await attendre(2_000);
  expect(recharger).toHaveBeenCalledTimes(1);
});
