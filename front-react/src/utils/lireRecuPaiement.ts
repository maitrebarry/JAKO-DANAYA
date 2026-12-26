/**
 * Lecture d'un reçu Mobile Money (photo ou capture) pour retrouver le montant envoyé,
 * le numéro qui a reçu l'argent et l'identifiant de la transaction.
 * La lecture se fait dans le navigateur : la photo n'est envoyée à aucun service extérieur.
 */

export type LectureRecu = {
  /** Montant envoyé, sans les frais ni le solde. */
  montant?: number;
  /** Numéro qui a reçu l'argent, tel que lu. */
  numeroDestinataire?: string;
  /** Vrai si ce numéro est l'un des numéros de paiement du service. */
  numeroConnu: boolean;
  /** Identifiant de la transaction, normalisé pour comparer deux reçus. */
  idTransaction?: string;
  /** Canal deviné d'après le texte. */
  canal?: 'ORANGE_MONEY' | 'WAVE' | 'MOBICASH';
  texte: string;
};

const MOT_A_EVITER = /(solde|balance|commission|frais|fee|taxe)\W*(?:\w+\W+){0,4}$/i;
const MOT_ENVOI = /(envoy|transf|pay[ée]|paiement|montant|d[ée]bit|re[çc]u|depot|d[ée]p[ôo]t)/i;

const versNombre = (brut: string): number | undefined => {
  // « 5 000 », « 5.000 », « 5,000 » ou « 5000,00 » => 5000
  const sansDecimales = brut.trim().replace(/[.,]\d{1,2}$/, '');
  const chiffres = sansDecimales.replace(/[\s.,]/g, '');
  if (!/^\d+$/.test(chiffres)) return undefined;
  const n = Number(chiffres);
  return n > 0 ? n : undefined;
};

const chiffresSeuls = (s: string) => s.replace(/\D/g, '');

/** Identifiant comparable malgré les erreurs de lecture courantes (O/0, I/1, espaces, points). */
export const normaliserIdRecu = (id: string) =>
  id.toUpperCase().replace(/[^A-Z0-9]/g, '').replace(/O/g, '0').replace(/[IL]/g, '1');

export function analyserTexteRecu(texteBrut: string, numerosService: string[] = []): LectureRecu {
  const texte = (texteBrut || '').replace(/\s+/g, ' ').trim();
  const resultat: LectureRecu = { numeroConnu: false, texte: texteBrut || '' };

  // Montant envoyé : un nombre suivi de FCFA / F CFA / XOF / F, qui n'est ni le solde ni les frais.
  const montants = [...texte.matchAll(/(\d{1,3}(?:[ .,]\d{3})+|\d+)(?:[.,]\d{1,2})?\s*(?:F\s?CFA|FCFA|XOF|F)(?![A-Za-z])/gi)];
  const candidats = montants
    .map((m) => {
      const avant = texte.slice(Math.max(0, (m.index ?? 0) - 40), m.index ?? 0);
      return { valeur: versNombre(m[1]), avant };
    })
    .filter((c) => c.valeur !== undefined && !MOT_A_EVITER.test(c.avant));
  const prefere = candidats.find((c) => MOT_ENVOI.test(c.avant)) || candidats[0];
  if (prefere) resultat.montant = prefere.valeur;

  // Numéro destinataire : d'abord l'un des numéros du service, même écrit « 74 74 56 69 ».
  for (const numero of numerosService) {
    const ch = chiffresSeuls(numero).slice(-8);
    if (ch.length < 8) continue;
    const motif = new RegExp(ch.split('').join('[\\s.]?'));
    if (motif.test(texte)) {
      resultat.numeroDestinataire = ch;
      resultat.numeroConnu = true;
      break;
    }
  }
  if (!resultat.numeroDestinataire) {
    const m = texte.match(/(?:\bau|\bà|\ba|\bvers|\bto|destinataire|b[ée]n[ée]ficiaire)\s*:?\s*(?:\+?223\s?)?((?:\d[\s.]?){8})(?!\d)/i);
    if (m) resultat.numeroDestinataire = chiffresSeuls(m[1]);
  }

  // Identifiant de transaction : « ID: CI261226.1722.A01584 », « Trans ID », « Réf ».
  // Il doit contenir au moins 3 chiffres : « Référence transfert » n'est pas un identifiant.
  // La lecture confond parfois le point et la virgule : les deux font partie de l'identifiant.
  const JETON = '([A-Z0-9][A-Z0-9.,\\-]{5,}(?:\\s[A-Z0-9.,\\-]*\\d[A-Z0-9.,\\-]*)?)';
  for (const motCle of ['trans(?:action)?\\s*id', 'id', 'r[ée]f(?:[ée]rence)?(?:\\s*transfert)?']) {
    const m = texte.match(new RegExp(`\\b${motCle}\\s*[:.,]?\\s*${JETON}`, 'i'));
    if (!m) continue;
    const normalise = normaliserIdRecu(m[1]);
    // Moins de 12 caractères : identifiant lu à moitié (par exemple seulement « CI » + la date),
    // inutilisable pour repérer un reçu déjà envoyé sans confondre deux reçus du même jour.
    if (normalise.length >= 12 && (normalise.match(/\d/g) || []).length >= 3) {
      resultat.idTransaction = normalise;
      break;
    }
  }

  if (/orange|\bOFM\b|\bOM\b/i.test(texte)) resultat.canal = 'ORANGE_MONEY';
  else if (/wave/i.test(texte)) resultat.canal = 'WAVE';
  else if (/moov|mobicash|malitel/i.test(texte)) resultat.canal = 'MOBICASH';

  return resultat;
}

/** Réduit les grandes photos et agrandit les petites captures : la lecture est plus juste et plus rapide. */
async function preparerImage(fichier: Blob): Promise<Blob | HTMLCanvasElement> {
  try {
    const image = await createImageBitmap(fichier);
    const plusGrand = Math.max(image.width, image.height);
    const echelle = plusGrand > 2000 ? 2000 / plusGrand : plusGrand < 1000 ? 2 : 1;
    if (echelle === 1) return fichier;
    const canvas = document.createElement('canvas');
    canvas.width = Math.round(image.width * echelle);
    canvas.height = Math.round(image.height * echelle);
    canvas.getContext('2d')?.drawImage(image, 0, 0, canvas.width, canvas.height);
    return canvas;
  } catch {
    return fichier;
  }
}

/** Lit la photo du reçu. Ne lève jamais d'erreur : un reçu illisible donne un résultat vide. */
export async function lireRecuPaiement(fichier: Blob | string, numerosService: string[] = []): Promise<LectureRecu> {
  try {
    const { createWorker } = await import('tesseract.js');
    // Les fichiers de lecture sont servis par le site lui-même (dossier public/ocr).
    const worker = await createWorker('fra', 1, {
      workerPath: '/ocr/worker.min.js',
      corePath: '/ocr',
      langPath: '/ocr',
      gzip: false,
    });
    try {
      const source = typeof fichier === 'string' ? fichier : await preparerImage(fichier);
      const { data } = await worker.recognize(source as any);
      return analyserTexteRecu(data.text || '', numerosService);
    } finally {
      await worker.terminate();
    }
  } catch {
    return { numeroConnu: false, texte: '' };
  }
}
