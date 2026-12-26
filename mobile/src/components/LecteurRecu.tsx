import React, { forwardRef, useCallback, useImperativeHandle, useMemo, useRef, useState } from 'react';
import { View } from 'react-native';
import { WebView, type WebViewMessageEvent } from 'react-native-webview';
import { manipulateAsync, SaveFormat } from 'expo-image-manipulator';
import { MOTEUR_TESSERACT } from '../ocr/moteurTesseract';
import { construirePageLecture } from '../ocr/pageLecture';
import { SITE_LECTURE_URL } from '../utils/env';
import { analyserTexteRecu, type LectureRecu } from '../utils/analyseRecu';

export type LecteurRecuRef = {
  /** Lit la photo du reçu (uri locale). Ne lève jamais d'erreur : un échec donne un résultat vide. */
  lire: (uri: string, numerosService: string[]) => Promise<LectureRecu>;
};

const VIDE: LectureRecu = { numeroConnu: false, texte: '' };
const DELAI_MAX_MS = 60000;

/**
 * Page web cachée qui lit les reçus avec le même moteur que le site (tesseract.js).
 * Les fichiers de lecture viennent du site (dossier /ocr) ; la photo reste sur le téléphone.
 * La page n'est créée qu'à la première lecture.
 */
const LecteurRecu = forwardRef<LecteurRecuRef>((_props, ref) => {
  const [actif, setActif] = useState(false);
  const vue = useRef<WebView>(null);
  const pret = useRef(false);
  const enAttenteDuChargement = useRef<(() => void)[]>([]);
  const demandes = useRef(new Map<number, (texte: string) => void>());
  const compteur = useRef(0);

  const html = useMemo(() => construirePageLecture(MOTEUR_TESSERACT, SITE_LECTURE_URL), []);

  const surMessage = useCallback((e: WebViewMessageEvent) => {
    let d: any;
    try { d = JSON.parse(e.nativeEvent.data); } catch { return; }
    if (d?.pret) {
      pret.current = true;
      enAttenteDuChargement.current.splice(0).forEach((f) => f());
      return;
    }
    const fin = demandes.current.get(d?.id);
    if (fin) {
      demandes.current.delete(d.id);
      fin(String(d?.texte || ''));
    }
  }, []);

  useImperativeHandle(ref, () => ({
    lire: async (uri, numerosService) => {
      try {
        let donnees: string;
        if (/^https?:\/\//i.test(uri)) {
          // Reçu déjà envoyé (validation par le superadmin) : la page de lecture le télécharge elle-même.
          donnees = uri;
        } else {
          // Photo réduite (ou petite capture agrandie) : lecture plus juste et plus rapide.
          const image = await manipulateAsync(uri, [{ resize: { width: 1600 } }], {
            compress: 0.85,
            format: SaveFormat.JPEG,
            base64: true,
          });
          if (!image.base64) return VIDE;
          donnees = `data:image/jpeg;base64,${image.base64}`;
        }

        setActif(true);
        if (!pret.current) {
          await new Promise<void>((ok, ko) => {
            enAttenteDuChargement.current.push(ok);
            setTimeout(() => ko(new Error('page de lecture non chargée')), 20000);
          });
        }
        const id = ++compteur.current;
        const texte = await new Promise<string>((ok) => {
          demandes.current.set(id, ok);
          setTimeout(() => { if (demandes.current.delete(id)) ok(''); }, DELAI_MAX_MS);
          vue.current?.injectJavaScript(`window.lireRecu(${id}, ${JSON.stringify(donnees)}); true;`);
        });
        return texte ? analyserTexteRecu(texte, numerosService) : VIDE;
      } catch {
        return VIDE;
      }
    },
  }), []);

  if (!actif) return null;
  return (
    <View style={{ width: 1, height: 1, opacity: 0, position: 'absolute' }} pointerEvents="none">
      <WebView
        ref={vue}
        source={{ html, baseUrl: `${SITE_LECTURE_URL}/` }}
        originWhitelist={['*']}
        javaScriptEnabled
        onMessage={surMessage}
        onContentProcessDidTerminate={() => { pret.current = false; vue.current?.reload(); }}
      />
    </View>
  );
});

export default LecteurRecu;
