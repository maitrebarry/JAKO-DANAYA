import React, { useEffect, useRef, useState } from 'react';
import { Modal, Pressable, SafeAreaView, Text, Vibration, View } from 'react-native';
import { CameraView, useCameraPermissions } from 'expo-camera';
import { useTheme } from '../theme';

// Un code resté devant la caméra n'est compté qu'une fois : il faut l'éloigner ce temps-là pour le relire.
const PAUSE_MEME_CODE = 1500;

type Retour = { ok: boolean; texte: string };

/** Caméra plein écran : lit les articles l'un après l'autre et affiche ce que onCode répond. */
export default function ScannerModal({ visible, onClose, onCode }: { visible: boolean; onClose: () => void; onCode: (code: string) => Retour | void }) {
  const theme = useTheme();
  const [permission, requestPermission] = useCameraPermissions();
  const [retour, setRetour] = useState<Retour | null>(null);
  const dernier = useRef({ code: '', vu: 0 });

  useEffect(() => {
    if (!visible) { setRetour(null); dernier.current = { code: '', vu: 0 }; return; }
    if (permission && !permission.granted && permission.canAskAgain) requestPermission();
  }, [visible, permission?.granted]);

  const lire = (code: string) => {
    const maintenant = Date.now();
    const nouveau = code !== dernier.current.code || maintenant - dernier.current.vu > PAUSE_MEME_CODE;
    dernier.current = { code, vu: maintenant };
    if (!nouveau) return;
    const r = onCode(code);
    if (r) {
      setRetour(r);
      Vibration.vibrate(r.ok ? 60 : [0, 120, 80, 120]);
    }
  };

  return (
    <Modal visible={visible} animationType="slide" onRequestClose={onClose}>
      <SafeAreaView style={{ flex: 1, backgroundColor: '#000' }}>
        <View style={{ flex: 1, alignItems: 'center', justifyContent: 'center' }}>
          {permission?.granted ? (
            <>
              <CameraView
                style={{ position: 'absolute', top: 0, left: 0, right: 0, bottom: 0 }}
                barcodeScannerSettings={{ barcodeTypes: ['ean13', 'ean8', 'upc_a', 'upc_e', 'code128', 'code39', 'itf14'] }}
                onBarcodeScanned={({ data }) => lire(String(data))}
              />
              <View style={{ width: '80%', height: 140, borderWidth: 3, borderColor: '#fff', borderRadius: 12 }} />
            </>
          ) : (
            <View style={{ padding: 24 }}>
              <Text style={{ color: '#fff', textAlign: 'center', marginBottom: 16 }}>
                Autorisez l'accès à la caméra pour scanner un code-barres. Si rien ne s'affiche, activez-la dans les réglages du téléphone.
              </Text>
              <Pressable onPress={() => requestPermission()} style={{ backgroundColor: theme.primary, padding: 14, borderRadius: 14, alignItems: 'center' }}>
                <Text style={{ color: '#fff', fontWeight: '900' }}>Autoriser</Text>
              </Pressable>
            </View>
          )}
        </View>
        {retour ? (
          <Text style={{ color: '#fff', backgroundColor: retour.ok ? '#15803d' : '#b91c1c', padding: 14, textAlign: 'center', fontWeight: '800' }}>{retour.texte}</Text>
        ) : null}
        <Pressable onPress={onClose} style={{ margin: 16, backgroundColor: '#fff', padding: 16, borderRadius: 14, alignItems: 'center' }}>
          <Text style={{ color: '#111827', fontWeight: '900' }}>Terminé</Text>
        </Pressable>
      </SafeAreaView>
    </Modal>
  );
}
