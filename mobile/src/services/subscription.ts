import { API_BASE_URL } from '../utils/env';

export type CurrentSubscriptionDTO = {
  configured: boolean;
  boutiqueId?: number;
  boutiqueNom?: string;
  planCode?: string;
  planLibelle?: string;
  status?: string;
  dateFin?: string | null;
  daysRemaining?: number | null;
  blocked?: boolean;
  perpetual?: boolean;
  shouldShowModal?: boolean;
  message?: string | null;
};

export type SubscriptionPlanDTO = {
  id: number;
  code: string;
  libelle: string;
  duree_mois: number;
  prix: number;
  devise: string;
};

export type SubscriptionPaymentDTO = {
  id: number;
  reference?: string;
  provider?: string;
  plan_code?: string;
  montant?: number;
  devise?: string;
  statut?: string;
  created_at?: string;
  paid_at?: string;
};

type ReceiptFile = {
  uri: string;
  name?: string;
  type?: string;
};

function authHeader(token: string) {
  return { Authorization: `Bearer ${token}` };
}

export async function fetchCurrentSubscriptionStatus(token: string): Promise<CurrentSubscriptionDTO | null> {
  const res = await fetch(`${API_BASE_URL}/api/subscription/current`, {
    headers: authHeader(token),
  });
  if (!res.ok) return null;
  return await res.json();
}

export type NumerosPaiement = { ORANGE_MONEY: string; WAVE: string; MOBICASH: string };

export const NUMEROS_PAIEMENT_PAR_DEFAUT: NumerosPaiement = {
  ORANGE_MONEY: '74745669',
  WAVE: '74745669',
  MOBICASH: '67205736',
};

/** Numéros Mobile Money réglés par le superadmin ; les anciens numéros si le serveur ne répond pas. */
export async function fetchNumerosPaiement(token: string): Promise<NumerosPaiement> {
  try {
    const res = await fetch(`${API_BASE_URL}/api/subscription/payment-numbers`, { headers: authHeader(token) });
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

export async function fetchSubscriptionPlans(token: string): Promise<SubscriptionPlanDTO[]> {
  const res = await fetch(`${API_BASE_URL}/api/subscription/plans`, {
    headers: authHeader(token),
  });
  const data = await res.json().catch(() => []);
  if (!res.ok) {
    const msg = data?.message || data?.error || 'Erreur chargement plans abonnement';
    throw new Error(msg);
  }
  return Array.isArray(data) ? data : [];
}

export async function fetchMySubscriptionPayments(token: string): Promise<SubscriptionPaymentDTO[]> {
  const res = await fetch(`${API_BASE_URL}/api/subscription/payments`, {
    headers: authHeader(token),
  });
  const data = await res.json().catch(() => []);
  if (!res.ok) {
    const msg = data?.message || data?.error || 'Erreur chargement paiements abonnement';
    throw new Error(msg);
  }
  return Array.isArray(data) ? data : [];
}

export async function submitManualSubscriptionPayment(
  token: string,
  payload: {
    planCode: string;
    modePaiement: 'ORANGE_MONEY' | 'WAVE' | 'MOBICASH';
    receipt: ReceiptFile;
    transactionRef?: string;
    ownerNote?: string;
    /** Ce que la lecture automatique a trouvé sur le reçu (facultatif). */
    lecture?: { montantLu?: number; numeroLu?: string; idRecu?: string; montantConteste?: boolean };
  }
): Promise<any> {
  const fd = new FormData();
  fd.append('planCode', payload.planCode);
  fd.append('modePaiement', payload.modePaiement);
  if (payload.transactionRef) fd.append('transactionRef', payload.transactionRef);
  if (payload.ownerNote) fd.append('ownerNote', payload.ownerNote);
  if (payload.lecture?.montantLu) fd.append('montantLu', String(payload.lecture.montantLu));
  if (payload.lecture?.numeroLu) fd.append('numeroLu', payload.lecture.numeroLu);
  if (payload.lecture?.idRecu) fd.append('idRecu', payload.lecture.idRecu);
  if (payload.lecture?.montantConteste) fd.append('montantConteste', 'true');
  fd.append('receipt', {
    uri: payload.receipt.uri,
    name: payload.receipt.name || `recu-${Date.now()}.jpg`,
    type: payload.receipt.type || 'image/jpeg',
  } as any);

  const res = await fetch(`${API_BASE_URL}/api/subscription/payments/manual-submit`, {
    method: 'POST',
    headers: authHeader(token),
    body: fd,
  });

  const data = await res.json().catch(() => ({}));
  if (!res.ok) {
    const msg = data?.message || data?.error || `Erreur soumission (${res.status})`;
    throw new Error(msg);
  }
  return data;
}
