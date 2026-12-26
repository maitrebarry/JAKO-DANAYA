import React, { useRef, useState } from 'react';
import { ActivityIndicator, Pressable, Text, View } from 'react-native';
import type { LecteurRecuRef } from './LecteurRecu';
import type { LectureRecu } from '../utils/analyseRecu';

type Formule = { code: string; prix: number | string };

const VIDE: LectureRecu = { numeroConnu: false, texte: '' };
const fcfa = (n: number) => `${n.toLocaleString('fr-FR')} FCFA`;

/**
 * Lecture du reçu sur les écrans d'abonnement : seule la formule du montant envoyé reste proposée.
 * Si la lecture échoue, toutes les formules restent proposées et le superadmin vérifie.
 */
export function useLectureRecu<T extends Formule>(formules: T[], numerosService: string[]) {
  const lecteur = useRef<LecteurRecuRef>(null);
  const [lecture, setLecture] = useState<LectureRecu | null>(null);
  const [enCours, setEnCours] = useState(false);
  const [conteste, setConteste] = useState(false);
  const derniere = useRef(0);

  const formulesDuMontant = lecture?.montant ? formules.filter((p) => Number(p.prix) === lecture.montant) : [];
  const formulesProposees = formulesDuMontant.length && !conteste ? formulesDuMontant : formules;

  /** Lit la photo ; renvoie aussi la formule correspondante, s'il y en a une. */
  const lancer = async (uri: string): Promise<{ lecture: LectureRecu; formule?: T } | null> => {
    const n = ++derniere.current;
    setEnCours(true);
    setLecture(null);
    setConteste(false);
    const r = (await lecteur.current?.lire(uri, numerosService)) || VIDE;
    if (n !== derniere.current) return null; // une autre photo a été choisie entre-temps
    setLecture(r);
    setEnCours(false);
    const formule = r.montant ? formules.find((p) => Number(p.prix) === r.montant) : undefined;
    return { lecture: r, formule };
  };

  const infosEnvoi = {
    montantLu: lecture?.montant,
    numeroLu: lecture?.numeroDestinataire,
    idRecu: lecture?.idTransaction,
    montantConteste: conteste,
  };

  const reinitialiser = () => {
    derniere.current++;
    setLecture(null);
    setEnCours(false);
    setConteste(false);
  };

  return { lecteur, lecture, enCours, conteste, setConteste, lancer, reinitialiser, formulesDuMontant, formulesProposees, infosEnvoi };
}

export function BandeauLectureRecu({
  etat,
}: {
  etat: Pick<ReturnType<typeof useLectureRecu>, 'lecture' | 'enCours' | 'conteste' | 'setConteste' | 'formulesDuMontant'>;
}) {
  const { lecture, enCours, conteste, setConteste, formulesDuMontant } = etat;
  if (enCours) {
    return (
      <View style={{ flexDirection: 'row', alignItems: 'center', gap: 8, backgroundColor: '#e0f2fe', borderRadius: 8, padding: 10, marginBottom: 10 }}>
        <ActivityIndicator size="small" />
        <Text style={{ flex: 1 }}>Lecture du reçu en cours… (quelques secondes)</Text>
      </View>
    );
  }
  if (!lecture) return null;
  const ok = !!lecture.montant && formulesDuMontant.length > 0 && !conteste;
  return (
    <View style={{ backgroundColor: ok ? '#dcfce7' : '#fef3c7', borderRadius: 8, padding: 10, marginBottom: 10 }}>
      {!lecture.montant && (
        <Text>Le montant n'a pas pu être lu sur la photo. Choisissez votre formule : le superadmin vérifiera le reçu.</Text>
      )}
      {!!lecture.montant && formulesDuMontant.length > 0 && !conteste && (
        <>
          <Text>
            Montant lu sur le reçu : <Text style={{ fontWeight: '700' }}>{fcfa(lecture.montant)}</Text>. Seule la formule de ce prix est proposée.
          </Text>
          <Pressable onPress={() => setConteste(true)} hitSlop={8}>
            <Text style={{ color: '#2563eb', marginTop: 6, textDecorationLine: 'underline' }}>Ce n'est pas le bon montant ?</Text>
          </Pressable>
        </>
      )}
      {!!lecture.montant && formulesDuMontant.length > 0 && conteste && (
        <Text>Choisissez la formule que vous avez payée. Le superadmin comparera avec votre reçu.</Text>
      )}
      {!!lecture.montant && formulesDuMontant.length === 0 && (
        <Text>
          Montant lu sur le reçu : <Text style={{ fontWeight: '700' }}>{fcfa(lecture.montant)}</Text>. Aucune formule n'a ce prix : vérifiez le montant envoyé. Le superadmin vérifiera votre demande.
        </Text>
      )}
      {!!lecture.numeroDestinataire && !lecture.numeroConnu && (
        <Text style={{ marginTop: 6 }}>
          ⚠ Le numéro lu sur le reçu ({lecture.numeroDestinataire}) n'est pas notre numéro de paiement actuel. Vérifiez à qui vous avez envoyé l'argent : le superadmin contrôlera.
        </Text>
      )}
    </View>
  );
}
