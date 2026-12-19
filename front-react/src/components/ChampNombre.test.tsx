import { useState } from 'react';
import { fireEvent, render, screen } from '@testing-library/react';
import { expect, it } from 'vitest';
import ChampNombre from './ChampNombre';

const Essai = () => {
  const [q, setQ] = useState(0);
  return <><ChampNombre aria-label="q" value={q} onChange={e => setQ(parseInt(e.target.value) || 0)} /><b data-testid="v">{q}</b></>;
};

it('se laisse vider puis accepte une autre valeur', () => {
  render(<Essai />);
  const champ = screen.getByLabelText('q') as HTMLInputElement;
  fireEvent.change(champ, { target: { value: '1' } });
  fireEvent.change(champ, { target: { value: '' } });
  expect(champ.value).toBe('');
  fireEvent.change(champ, { target: { value: '40' } });
  expect(champ.value).toBe('40');
  expect(screen.getByTestId('v').textContent).toBe('40');
  fireEvent.change(champ, { target: { value: '' } });
  fireEvent.blur(champ);
  expect(champ.value).toBe('0');
});
