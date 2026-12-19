import React, { useEffect, useRef, useState } from 'react';
import { createPortal } from 'react-dom';

interface Props {
  onScan: (code: string) => void;
  /** true : se ferme après un code (fiche produit) ; sinon on enchaîne les articles (vente). */
  unSeul?: boolean;
}

// Un code resté devant la caméra n'est compté qu'une fois : il faut l'éloigner ce temps-là pour le relire.
const PAUSE_MEME_CODE = 1500;
const FORMATS = ['ean_13', 'ean_8', 'upc_a', 'upc_e', 'code_128', 'code_39', 'itf'];

type Lecture = (video: HTMLVideoElement) => Promise<string | undefined>;

/** Lecteur intégré au navigateur (Android), sinon lecteur téléchargé à ce moment-là (iPhone, ordinateur). */
async function choisirLecteur(): Promise<Lecture> {
  const Detecteur = (window as any).BarcodeDetector;
  const connus: string[] = Detecteur ? await Detecteur.getSupportedFormats().catch(() => []) : [];
  if (connus.includes('ean_13')) {
    const detecteur = new Detecteur({ formats: FORMATS.filter(f => connus.includes(f)) });
    return async (video) => (await detecteur.detect(video))[0]?.rawValue;
  }
  const [{ BrowserMultiFormatOneDReader }, { BarcodeFormat, DecodeHintType }] = await Promise.all([import('@zxing/browser'), import('@zxing/library')]);
  const lecteur = new BrowserMultiFormatOneDReader(new Map<any, any>([
    [DecodeHintType.POSSIBLE_FORMATS, [BarcodeFormat.EAN_13, BarcodeFormat.EAN_8, BarcodeFormat.UPC_A, BarcodeFormat.UPC_E, BarcodeFormat.CODE_128, BarcodeFormat.CODE_39, BarcodeFormat.ITF]],
    [DecodeHintType.TRY_HARDER, true],
  ]));
  const image = document.createElement('canvas');
  return async (video) => {
    image.width = video.videoWidth;
    image.height = video.videoHeight;
    image.getContext('2d', { willReadFrequently: true })?.drawImage(video, 0, 0);
    return lecteur.decodeFromCanvas(image).getText();
  };
}

/** Appelle onCode à chaque image où un code est lu. Renvoie la fonction d'arrêt. */
async function lireCamera(video: HTMLVideoElement, flux: MediaStream, onCode: (code: string) => void): Promise<() => void> {
  video.srcObject = flux;
  const [lire] = await Promise.all([choisirLecteur(), video.play()]);
  let actif = true;
  const boucle = async () => {
    if (!actif) return;
    let code: string | undefined;
    try {
      if (video.videoWidth) code = await lire(video);
    } catch { /* aucun code sur cette image */ }
    if (!actif) return;
    if (code) onCode(code);
    window.setTimeout(boucle, 120);
  };
  boucle();
  return () => { actif = false; };
}

const Camera: React.FC<Props & { fermer: () => void }> = ({ onScan, unSeul, fermer }) => {
  const video = useRef<HTMLVideoElement | null>(null);
  const rappel = useRef({ onScan, unSeul, fermer });
  useEffect(() => { rappel.current = { onScan, unSeul, fermer }; });
  const [erreur, setErreur] = useState('');

  useEffect(() => {
    let fini = false;
    let arreter: (() => void) | undefined;
    let flux: MediaStream | undefined;
    let dernier = { code: '', vu: 0 };

    const onCode = (code: string) => {
      if (fini) return;
      const maintenant = Date.now();
      const nouveau = code !== dernier.code || maintenant - dernier.vu > PAUSE_MEME_CODE;
      dernier = { code, vu: maintenant };
      if (!nouveau) return;
      if (rappel.current.unSeul) { fini = true; rappel.current.fermer(); }
      rappel.current.onScan(code);
    };

    (async () => {
      try {
        if (!navigator.mediaDevices?.getUserMedia) throw new Error('indisponible');
        flux = await navigator.mediaDevices.getUserMedia({ video: { facingMode: { ideal: 'environment' }, width: { ideal: 1280 } } });
        if (!fini && video.current) arreter = await lireCamera(video.current, flux, onCode);
        // Fenêtre fermée pendant l'ouverture de la caméra.
        if (fini) { arreter?.(); flux.getTracks().forEach(t => t.stop()); }
      } catch (e: any) {
        flux?.getTracks().forEach(t => t.stop());
        if (fini) return;
        if (e?.name === 'NotAllowedError') setErreur("L'accès à la caméra est refusé. Autorisez-le dans les réglages du navigateur, puis réessayez.");
        else if (e?.name === 'NotFoundError') setErreur("Aucune caméra trouvée sur cet appareil.");
        else setErreur("La caméra ne peut pas s'ouvrir ici. Vérifiez que l'adresse du site commence par https.");
      }
    })();

    return () => { fini = true; arreter?.(); flux?.getTracks().forEach(t => t.stop()); };
  }, []);

  return createPortal(
    <div role="dialog" aria-modal="true" aria-label="Scanner un code-barres" style={{ position: 'fixed', inset: 0, zIndex: 1058, background: '#000', display: 'flex', flexDirection: 'column' }}>
      <div style={{ flex: 1, minHeight: 0, position: 'relative', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
        {erreur
          ? <p className="text-white text-center p-4 fs-5 mb-0">{erreur}</p>
          : <>
              <video ref={video} muted playsInline style={{ width: '100%', height: '100%', objectFit: 'cover' }} />
              <div style={{ position: 'absolute', width: 'min(80%, 420px)', height: 140, border: '3px solid #fff', borderRadius: 12 }} />
            </>}
      </div>
      <div className="p-3 text-center">
        {!erreur && <p className="text-white mb-2">{unSeul ? 'Placez le code-barres dans le cadre.' : 'Placez les articles un par un dans le cadre.'}</p>}
        <button type="button" className="btn btn-light btn-lg w-100" style={{ maxWidth: 420 }} onClick={fermer}>{unSeul || erreur ? 'Fermer' : 'Terminé'}</button>
      </div>
    </div>,
    document.body
  );
};

/** Bouton qui transforme la caméra du téléphone (ou de l'ordinateur) en scanner. */
const BoutonScanCamera: React.FC<Props> = (props) => {
  const [ouvert, setOuvert] = useState(false);
  return (
    <>
      <button type="button" className="btn btn-outline-primary text-nowrap" title="Scanner avec la caméra" onClick={() => setOuvert(true)}>
        <i className="bx bx-barcode-reader"></i> Scanner
      </button>
      {ouvert && <Camera {...props} fermer={() => setOuvert(false)} />}
    </>
  );
};

export default BoutonScanCamera;
