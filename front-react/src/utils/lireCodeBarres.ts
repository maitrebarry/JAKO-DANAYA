import { BarcodeFormat, BitArray, DecodeHintType, MultiFormatOneDReader } from '@zxing/library';

/**
 * Lecture de codes-barres sur de vrais emballages (imprimés trop gras, salis, ombrés, penchés).
 * Plutôt que de passer toute l'image en noir et blanc, on suit des lignes qui traversent le centre
 * et on sépare barres et fond selon la lumière autour de chaque point.
 */
const INDICES = new Map<DecodeHintType, unknown>([[DecodeHintType.POSSIBLE_FORMATS, [
  BarcodeFormat.EAN_13, BarcodeFormat.EAN_8, BarcodeFormat.UPC_A, BarcodeFormat.UPC_E,
  BarcodeFormat.CODE_128, BarcodeFormat.CODE_39, BarcodeFormat.ITF,
]]]);
const lecteur = new MultiFormatOneDReader(INDICES);

const ANGLES = [0, -7, 7, -14, 14, 90];
const HAUTEURS = [0, -0.1, 0.1, -0.3, 0.3, -0.55, 0.55]; // en part de la hauteur du cadre
const SEUILS = [0.6, 0.5, 0.7];
const VOISINAGES = [16, 40];
const CONTRASTE_MINI = 24;
const PAR_PIXEL = 2;
const VOTES_SUFFISANTS = 3;

/** Luminosité le long d'une ligne, adoucie sur quelques pixels de large pour effacer les saletés. */
function suivreLigne(gris: Uint8ClampedArray, l: number, h: number, cx: number, cy: number, angle: number): Float32Array {
  const cos = Math.cos(angle);
  const sin = Math.sin(angle);
  const points = new Float32Array(Math.floor(Math.hypot(l * cos, h * sin) * PAR_PIXEL));
  for (let i = 0; i < points.length; i++) {
    const t = (i - points.length / 2) / PAR_PIXEL;
    let somme = 0;
    let nombre = 0;
    for (let j = -2; j <= 2; j++) {
      const x = cx + t * cos - j * sin;
      const y = cy + t * sin + j * cos;
      const xi = Math.floor(x);
      const yi = Math.floor(y);
      if (xi < 0 || yi < 0 || xi >= l - 1 || yi >= h - 1) continue;
      const fx = x - xi;
      const fy = y - yi;
      const p = yi * l + xi;
      somme += (gris[p] * (1 - fx) + gris[p + 1] * fx) * (1 - fy) + (gris[p + l] * (1 - fx) + gris[p + l + 1] * fx) * fy;
      nombre++;
    }
    points[i] = nombre ? somme / nombre : 128;
  }
  return points;
}

/** Plus petite (signe 1) ou plus grande (signe -1) valeur autour de chaque point. */
function extremeVoisin(points: Float32Array, rayon: number, signe: 1 | -1): Float32Array {
  const n = points.length;
  const resultat = new Float32Array(n);
  const file = new Int32Array(n);
  let debut = 0;
  let fin = 0;
  for (let i = 0; i < n + rayon; i++) {
    if (i < n) {
      while (fin > debut && signe * points[file[fin - 1]] >= signe * points[i]) fin--;
      file[fin++] = i;
    }
    const centre = i - rayon;
    if (centre < 0) continue;
    while (file[debut] < centre - rayon) debut++;
    resultat[centre] = points[file[debut]];
  }
  return resultat;
}

/** Renvoie le code lu au centre de l'image, seulement si plusieurs lectures s'accordent. */
export function lireCodeBarres(gris: Uint8ClampedArray, largeur: number, hauteur: number, hauteurCadre: number): string | undefined {
  const votes = new Map<string, number>();
  for (const degres of ANGLES) {
    const angle = (degres * Math.PI) / 180;
    for (const part of HAUTEURS) {
      const ecart = part * hauteurCadre;
      const points = suivreLigne(gris, largeur, hauteur, largeur / 2 - ecart * Math.sin(angle), hauteur / 2 + ecart * Math.cos(angle), angle);
      for (const rayon of VOISINAGES) {
        const mini = extremeVoisin(points, rayon, 1);
        const maxi = extremeVoisin(points, rayon, -1);
        for (const seuil of SEUILS) {
          const ligne = new BitArray(points.length);
          for (let i = 0; i < points.length; i++) {
            const contraste = maxi[i] - mini[i];
            if (contraste > CONTRASTE_MINI && points[i] < mini[i] + contraste * seuil) ligne.set(i);
          }
          let code: string;
          try { code = lecteur.decodeRow(0, ligne, INDICES as any).getText(); } catch { continue; }
          const total = (votes.get(code) || 0) + 1;
          votes.set(code, total);
          if (total >= VOTES_SUFFISANTS && votes.size === 1) return code;
        }
      }
    }
  }
  const [premier, second] = [...votes].sort((a, b) => b[1] - a[1]);
  return premier && premier[1] >= 2 && premier[1] >= 2 * (second?.[1] || 0) ? premier[0] : undefined;
}
