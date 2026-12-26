import { describe, expect, it } from 'vitest';
import { analyserTexteRecu, normaliserIdRecu } from './lireRecuPaiement';

const NUMEROS = ['74745669', '74745669', '67205736'];

// Texte réellement lu sur la photo d'un reçu Orange Money envoyé par un client.
const RECU_ORANGE_LU = `Boutique: GANAME ELECTRONIQUE
Canal: ORANGE_MONEY
Référence transfert: —
SUCCESS
Vous avez envoye 5000
FCFA au 74745669
Commission: 0 FCFA,
Votre nouveau solde
est de 24635 FCFA. ID,
C1261226.1722 A01584
OFM MALI`;

describe('analyserTexteRecu', () => {
  it('reçu Orange Money réel : montant envoyé, pas le solde ni la commission', () => {
    const r = analyserTexteRecu(RECU_ORANGE_LU, NUMEROS);
    expect(r.montant).toBe(5000);
    expect(r.numeroDestinataire).toBe('74745669');
    expect(r.numeroConnu).toBe(true);
    expect(r.canal).toBe('ORANGE_MONEY');
    // « CI » lu « C1 » : la normalisation rend les deux lectures identiques
    expect(r.idTransaction).toBe(normaliserIdRecu('CI261226.1722.A01584'));
  });

  it('montant écrit avec séparateur de milliers et numéro espacé', () => {
    const r = analyserTexteRecu('Transfert de 15 000 FCFA vers 67 20 57 36 réussi. Frais : 150 FCFA. Nouveau solde 2.350 FCFA', NUMEROS);
    expect(r.montant).toBe(15000);
    expect(r.numeroDestinataire).toBe('67205736');
    expect(r.numeroConnu).toBe(true);
  });

  it('montant au format « 10.000F » et canal Wave', () => {
    const r = analyserTexteRecu('Wave — Vous avez envoyé 10.000F à 74745669', NUMEROS);
    expect(r.montant).toBe(10000);
    expect(r.canal).toBe('WAVE');
  });

  it('le solde placé avant le montant envoyé ne trompe pas la lecture', () => {
    const r = analyserTexteRecu('Votre solde est de 30000 FCFA. Paiement de 5000 FCFA effectué au 74745669', NUMEROS);
    expect(r.montant).toBe(5000);
  });

  it("un numéro qui n'est pas celui du service est signalé", () => {
    const r = analyserTexteRecu('Vous avez envoyé 5000 FCFA au 76112233', NUMEROS);
    expect(r.numeroDestinataire).toBe('76112233');
    expect(r.numeroConnu).toBe(false);
  });

  it("l'identifiant lu avec une virgule reste entier ; lu à moitié, il est ignoré", () => {
    expect(analyserTexteRecu('Vous avez envoyé 5000 FCFA. ID\nCI261226,1727 A01584\nOFM MALI', NUMEROS).idTransaction)
      .toBe(normaliserIdRecu('CI261226.1727.A01584'));
    expect(analyserTexteRecu('Vous avez envoyé 5000 FCFA. ID CI261226', NUMEROS).idTransaction).toBeUndefined();
  });

  it('photo illisible : rien de deviné', () => {
    const r = analyserTexteRecu('mr ES ~~ ', NUMEROS);
    expect(r.montant).toBeUndefined();
    expect(r.numeroDestinataire).toBeUndefined();
    expect(r.idTransaction).toBeUndefined();
  });
});
