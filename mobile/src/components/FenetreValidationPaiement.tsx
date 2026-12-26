import React, { useEffect, useRef, useState } from 'react';
import { ActivityIndicator, Alert, Image, Modal, Pressable, ScrollView, Text, View } from 'react-native';
import { useApp } from '../store/AppContext';
import {
  approveAdminSubscriptionPayment,
  fetchAdminSubscriptionPlans,
  fetchAnciensNumerosPaiement,
  type AncienNumeroPaiement,
  type FormuleAbonnementDTO,
  type SubscriptionPaymentAdminDTO,
} from '../services/admin';
import { fetchNumerosPaiement } from '../services/subscription';
import { resolveMediaUrl } from '../utils/urls';
import LecteurRecu, { type LecteurRecuRef } from './LecteurRecu';

/*
 * Fenêtre de validation d'un paiement d'abonnement par le superadmin, comme sur le site :
 * photo du reçu, montant et numéro lus, et choix de la formule réellement payée.
 * Une seule fenêtre pour toute l'appli : elle est ouverte depuis les alertes et la liste des paiements.
 */

type Demande = { paiement: SubscriptionPaymentAdminDTO; apres?: () => void };
let ouvrirFenetre: ((d: Demande) => void) | null = null;
const dejaProposes = new Set<number>();

/** Ouvre la fenêtre de validation ; apres() est appelé une fois le paiement validé. */
export function ouvrirValidationPaiement(paiement: SubscriptionPaymentAdminDTO, apres?: () => void) {
  if (ouvrirFenetre) ouvrirFenetre({ paiement, apres });
}

/** Évite que deux alertes proposent le même paiement en attente. */
export function proposerUneFois(paiementId: number): boolean {
  if (dejaProposes.has(paiementId)) return false;
  dejaProposes.add(paiementId);
  return true;
}

const fcfa = (n: number) => `${Number(n).toLocaleString('fr-FR')} FCFA`;
const huitChiffres = (n?: string | null) => String(n || '').replace(/\D/g, '').slice(-8);

type Lecture = { montant?: number; numero?: string; enCours: boolean };

export default function FenetreValidationPaiement() {
  const { token } = useApp();
  const [demande, setDemande] = useState<Demande | null>(null);
  const [formules, setFormules] = useState<FormuleAbonnementDTO[]>([]);
  const [numerosActuels, setNumerosActuels] = useState<string[]>([]);
  const [anciens, setAnciens] = useState<AncienNumeroPaiement[]>([]);
  const [choisie, setChoisie] = useState<string>('');
  const [choixManuel, setChoixManuel] = useState(false);
  const [lecture, setLecture] = useState<Lecture>({ enCours: false });
  const [chargement, setChargement] = useState(false);
  const [envoi, setEnvoi] = useState(false);
  const lecteur = useRef<LecteurRecuRef>(null);

  useEffect(() => {
    ouvrirFenetre = (d) => setDemande(d);
    return () => { ouvrirFenetre = null; };
  }, []);

  const paiement = demande?.paiement;
  const demandee = String(paiement?.plan_code || '').toUpperCase();
  const image = resolveMediaUrl(paiement?.preuve_url || undefined);

  // À l'ouverture : formules, numéros (actuels et anciens), puis lecture du reçu si besoin.
  useEffect(() => {
    if (!paiement || !token) return;
    let actif = true;
    setChoixManuel(false);
    setChoisie(demandee);
    setLecture({ enCours: false });
    setChargement(true);
    (async () => {
      const [f, nums, anc] = await Promise.all([
        fetchAdminSubscriptionPlans(token),
        fetchNumerosPaiement(token),
        fetchAnciensNumerosPaiement(token),
      ]);
      if (!actif) return;
      const actives = f.filter((p) => p.actif !== false);
      const actuels = [nums.ORANGE_MONEY, nums.WAVE, nums.MOBICASH].filter(Boolean);
      setFormules(actives);
      setNumerosActuels(actuels);
      setAnciens(anc);
      setChargement(false);

      const montantEnBase = paiement.montant_lu != null ? Number(paiement.montant_lu) : undefined;
      if (montantEnBase || paiement.numero_lu) {
        setLecture({ montant: montantEnBase, numero: paiement.numero_lu || undefined, enCours: false });
      } else if (image) {
        // Demande sans lecture (ancienne version de l'appli, ou lecture échouée) : le reçu est lu ici.
        setLecture({ enCours: true });
        const r = await lecteur.current?.lire(image, [...actuels, ...anc.map((a) => a.numero)]);
        if (!actif) return;
        setLecture({ montant: r?.montant, numero: r?.numeroDestinataire, enCours: false });
      }
    })();
    return () => { actif = false; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [paiement?.id, token]);

  // La formule du montant lu est choisie d'office, tant que le superadmin n'a rien changé.
  const formuleDuMontant = lecture.montant ? formules.find((p) => Number(p.prix) === lecture.montant) : undefined;
  useEffect(() => {
    if (formuleDuMontant && !choixManuel) setChoisie(formuleDuMontant.code);
  }, [formuleDuMontant?.code, choixManuel]);

  const fermer = () => { if (!envoi) setDemande(null); };

  const valider = async () => {
    if (!paiement || !token || !choisie) return;
    setEnvoi(true);
    try {
      await approveAdminSubscriptionPayment(token, paiement.id, choisie.toUpperCase() !== demandee ? choisie : undefined);
      const apres = demande?.apres;
      setDemande(null);
      Alert.alert('Paiement validé', choisie.toUpperCase() !== demandee ? 'La boutique est prévenue que la formule a été ajustée au montant reçu.' : '');
      apres?.();
    } catch (e: any) {
      Alert.alert('Erreur', e?.message || 'Validation impossible');
    } finally {
      setEnvoi(false);
    }
  };

  const planDemande = formules.find((p) => String(p.code).toUpperCase() === demandee);
  const libelle = (p: FormuleAbonnementDTO) => `${p.libelle || p.code} — ${fcfa(Number(p.prix))}`;

  // Message sur le numéro qui a reçu l'argent : actuel, ancien, ou inconnu.
  let messageNumero: { texte: string; alerte: boolean } | null = null;
  if (lecture.numero) {
    const n = huitChiffres(lecture.numero);
    const ancien = anciens.find((a) => huitChiffres(a.numero) === n);
    if (numerosActuels.some((x) => huitChiffres(x) === n)) messageNumero = { texte: `Envoyé au ${lecture.numero} (votre numéro) ✓`, alerte: false };
    else if (ancien) {
      const quand = ancien.remplaceLe ? new Date(ancien.remplaceLe).toLocaleDateString('fr-FR') : '';
      messageNumero = { texte: `Envoyé au ${lecture.numero} : votre ancien numéro${quand ? ` (remplacé le ${quand})` : ''}. Vérifiez la date du paiement.`, alerte: false };
    } else messageNumero = { texte: `⚠ Envoyé au ${lecture.numero} : ce n'est ni votre numéro actuel ni un ancien.`, alerte: true };
  }
  const alerteMontant = !lecture.enCours && (!lecture.montant || (planDemande && Number(planDemande.prix) !== lecture.montant) || !formuleDuMontant || !!paiement?.montant_conteste);
  const change = !!choisie && choisie.toUpperCase() !== demandee;

  return (
    <Modal visible={!!demande} transparent animationType="slide" onRequestClose={fermer}>
      <View style={{ flex: 1, backgroundColor: 'rgba(0,0,0,0.45)', justifyContent: 'center', padding: 16 }}>
        <View style={{ backgroundColor: '#fff', borderRadius: 12, maxHeight: '92%' }}>
          <ScrollView contentContainerStyle={{ padding: 16 }}>
            <Text style={{ fontSize: 17, fontWeight: '800', marginBottom: 8 }}>Valider le paiement</Text>
            <Text><Text style={{ fontWeight: '700' }}>Boutique : </Text>{paiement?.boutique_nom || '—'}</Text>
            <Text style={{ marginBottom: 8 }}>
              <Text style={{ fontWeight: '700' }}>Formule demandée : </Text>
              {planDemande ? libelle(planDemande) : `${paiement?.plan_code || '—'} (${paiement?.montant ?? '—'} ${paiement?.devise || ''})`}
            </Text>

            {image ? <Image source={{ uri: image }} style={{ width: '100%', height: 220, borderRadius: 8, marginBottom: 8 }} resizeMode="contain" /> : null}

            <View style={{ backgroundColor: lecture.enCours ? '#e0f2fe' : alerteMontant || messageNumero?.alerte ? '#fef3c7' : '#dcfce7', borderRadius: 8, padding: 10, marginBottom: 10 }}>
              {lecture.enCours ? (
                <View style={{ flexDirection: 'row', alignItems: 'center', gap: 8 }}>
                  <ActivityIndicator size="small" />
                  <Text>Lecture du reçu en cours…</Text>
                </View>
              ) : (
                <>
                  {lecture.montant ? (
                    <>
                      <Text><Text style={{ fontWeight: '700' }}>Montant lu sur le reçu : </Text>{fcfa(lecture.montant)}</Text>
                      {planDemande && Number(planDemande.prix) !== lecture.montant ? <Text>⚠ La formule demandée coûte {fcfa(Number(planDemande.prix))}.</Text> : null}
                      {formuleDuMontant ? (
                        <Text>Formule de ce prix : <Text style={{ fontWeight: '700' }}>{formuleDuMontant.libelle || formuleDuMontant.code}</Text></Text>
                      ) : (
                        <Text>Aucune formule n'a exactement ce prix.</Text>
                      )}
                    </>
                  ) : (
                    <Text>{image ? 'Montant non lu sur le reçu : vérifiez la photo.' : 'Aucune photo de reçu.'}</Text>
                  )}
                  {paiement?.montant_conteste ? <Text>Le client dit que le montant lu est faux.</Text> : null}
                  {messageNumero ? <Text style={{ marginTop: 4 }}>{messageNumero.texte}</Text> : null}
                </>
              )}
            </View>

            <Text style={{ fontWeight: '700', marginBottom: 6 }}>Formule à accorder (selon le montant reçu)</Text>
            {chargement ? <ActivityIndicator /> : (
              <View style={{ gap: 8 }}>
                {formules.map((p) => {
                  const actif = choisie.toUpperCase() === String(p.code).toUpperCase();
                  return (
                    <Pressable
                      key={p.code}
                      onPress={() => { setChoixManuel(true); setChoisie(p.code); }}
                      style={{ borderWidth: 1, borderColor: actif ? '#2563eb' : '#ddd', backgroundColor: actif ? '#eff6ff' : '#fff', borderRadius: 8, padding: 10 }}
                    >
                      <Text style={{ fontWeight: actif ? '700' : '400' }}>{libelle(p)}</Text>
                    </Pressable>
                  );
                })}
              </View>
            )}
            {change ? (
              <Text style={{ backgroundColor: '#fef3c7', borderRadius: 8, padding: 8, marginTop: 10 }}>
                La boutique recevra « {formules.find((p) => p.code === choisie)?.libelle || choisie} » au lieu de la formule demandée. Elle en sera prévenue.
              </Text>
            ) : null}

            <View style={{ flexDirection: 'row', gap: 8, marginTop: 14 }}>
              <Pressable onPress={fermer} disabled={envoi} style={{ flex: 1, borderRadius: 8, padding: 12, alignItems: 'center', backgroundColor: '#e5e7eb' }}>
                <Text style={{ fontWeight: '700' }}>Annuler</Text>
              </Pressable>
              <Pressable onPress={valider} disabled={envoi || !choisie} style={{ flex: 1, borderRadius: 8, padding: 12, alignItems: 'center', backgroundColor: '#16a34a' }}>
                {envoi ? <ActivityIndicator color="#fff" /> : <Text style={{ color: '#fff', fontWeight: '700' }}>Valider</Text>}
              </Pressable>
            </View>
          </ScrollView>
          <LecteurRecu ref={lecteur} />
        </View>
      </View>
    </Modal>
  );
}
