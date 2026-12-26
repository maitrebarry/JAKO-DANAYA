import { API } from '../config/api';

const API_BASE = API;
const AUTH_HEADER = () => ({ Authorization: `Bearer ${localStorage.getItem('smb_token')}` });

export type SubscriptionPlanLiteDTO = {
  id: number;
  code: string;
  libelle: string;
  duree_mois: number;
  prix: number;
  devise: string;
};

export type SubscriptionPaymentDTO = {
  id: number;
  reference: string;
  provider: string;
  mode_paiement?: string | null;
  plan_code?: string | null;
  transaction_ref?: string | null;
  owner_note?: string | null;
  preuve_url?: string | null;
  review_note?: string | null;
  montant: number;
  devise: string;
  statut: 'PENDING' | 'PAID' | 'FAILED' | 'CANCELED' | 'REFUNDED';
  paid_at?: string | null;
  created_at?: string | null;
  reviewed_at?: string | null;
};

export async function fetchSubscriptionPlansForOwner(): Promise<SubscriptionPlanLiteDTO[]> {
  const res = await fetch(`${API_BASE}/subscription/plans`, { headers: AUTH_HEADER() });
  if (!res.ok) throw new Error(await res.text());
  const data = await res.json();
  return Array.isArray(data) ? data : [];
}

export type NumerosPaiement = { ORANGE_MONEY: string; WAVE: string; MOBICASH: string };

export const NUMEROS_PAIEMENT_PAR_DEFAUT: NumerosPaiement = {
  ORANGE_MONEY: '74745669',
  WAVE: '74745669',
  MOBICASH: '67205736',
};

/** Numéros Mobile Money réglés par le superadmin ; les anciens numéros si le serveur ne répond pas. */
export async function fetchNumerosPaiement(): Promise<NumerosPaiement> {
  try {
    const res = await fetch(`${API_BASE}/subscription/payment-numbers`, { headers: AUTH_HEADER() });
    if (!res.ok) return NUMEROS_PAIEMENT_PAR_DEFAUT;
    const data = await res.json();
    return {
      ORANGE_MONEY: data?.ORANGE_MONEY || NUMEROS_PAIEMENT_PAR_DEFAUT.ORANGE_MONEY,
      WAVE: data?.WAVE || NUMEROS_PAIEMENT_PAR_DEFAUT.WAVE,
      MOBICASH: data?.MOBICASH || NUMEROS_PAIEMENT_PAR_DEFAUT.MOBICASH,
    };
  } catch {
    return NUMEROS_PAIEMENT_PAR_DEFAUT;
  }
}

export async function fetchMySubscriptionPayments(): Promise<SubscriptionPaymentDTO[]> {
  const res = await fetch(`${API_BASE}/subscription/payments`, { headers: AUTH_HEADER() });
  if (!res.ok) throw new Error(await res.text());
  const data = await res.json();
  return Array.isArray(data) ? data : [];
}

export async function initiateSubscriptionPayment(planCode: string, provider = 'MANUEL'): Promise<any> {
  const res = await fetch(`${API_BASE}/subscription/payments/initiate`, {
    method: 'POST',
    headers: { ...AUTH_HEADER(), 'Content-Type': 'application/json' },
    body: JSON.stringify({ planCode, provider }),
  });
  if (!res.ok) throw new Error(await res.text());
  return res.json();
}

/** Ce que la lecture automatique a trouvé sur la photo du reçu (tout est facultatif). */
export type LectureRecuEnvoyee = {
  montantLu?: number;
  numeroLu?: string;
  idRecu?: string;
  /** Le client dit que le montant lu est faux et a choisi une autre formule. */
  montantConteste?: boolean;
};

export async function submitManualSubscriptionPayment(
  planCode: string,
  modePaiement: 'ORANGE_MONEY' | 'WAVE' | 'MOBICASH',
  receipt: File,
  transactionRef?: string,
  ownerNote?: string,
  lecture?: LectureRecuEnvoyee
): Promise<any> {
  const fd = new FormData();
  fd.append('planCode', planCode);
  fd.append('modePaiement', modePaiement);
  if (transactionRef) fd.append('transactionRef', transactionRef);
  if (ownerNote) fd.append('ownerNote', ownerNote);
  if (lecture?.montantLu) fd.append('montantLu', String(lecture.montantLu));
  if (lecture?.numeroLu) fd.append('numeroLu', lecture.numeroLu);
  if (lecture?.idRecu) fd.append('idRecu', lecture.idRecu);
  if (lecture?.montantConteste) fd.append('montantConteste', 'true');
  fd.append('receipt', receipt);

  const res = await fetch(`${API_BASE}/subscription/payments/manual-submit`, {
    method: 'POST',
    headers: AUTH_HEADER(),
    body: fd,
  });
  if (!res.ok) {
    const brut = await res.text();
    let message = brut;
    try { message = JSON.parse(brut)?.message || brut; } catch { /* texte brut */ }
    throw new Error(message || 'Envoi impossible');
  }
  return res.json();
}

export async function simulateSubscriptionPaymentSuccess(paymentId: number): Promise<any> {
  const res = await fetch(`${API_BASE}/subscription/payments/${paymentId}/simulate-success`, {
    method: 'POST',
    headers: AUTH_HEADER(),
  });
  if (!res.ok) throw new Error(await res.text());
  return res.json();
}
