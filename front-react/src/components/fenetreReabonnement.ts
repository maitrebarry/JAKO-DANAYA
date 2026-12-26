import Swal from 'sweetalert2';
import {
  fetchNumerosPaiement,
  fetchSubscriptionPlansForOwner,
  submitManualSubscriptionPayment,
  type LectureRecuEnvoyee,
  type SubscriptionPlanLiteDTO,
} from '../api/subscription';
import { lireRecuPaiement, type LectureRecu } from '../utils/lireRecuPaiement';

const echapper = (t: unknown) => String(t ?? '').replace(/[&<>"']/g, (c) => `&#${c.charCodeAt(0)};`);
const formaterMontant = (n: number) => n.toLocaleString('fr-FR').replace(/\u202f|\u00a0/g, ' ');

type Options = {
  /** Formule actuelle de la boutique, choisie par défaut. */
  planActuel?: string;
  titre?: string;
};

/**
 * Fenêtre « Se réabonner » commune au menu, au tableau de bord et à la page de connexion.
 * Le client ajoute la photo de son reçu : le montant envoyé est lu et seule la formule
 * de ce prix reste proposée. Si la lecture échoue, il choisit librement et le superadmin vérifie.
 */
export async function ouvrirFenetreReabonnement({ planActuel = 'MENSUEL', titre = 'Se réabonner' }: Options = {}): Promise<void> {
  try {
    const [toutesLesFormules, numeros] = await Promise.all([
      fetchSubscriptionPlansForOwner().catch(() => [] as SubscriptionPlanLiteDTO[]),
      fetchNumerosPaiement(),
    ]);
    // La licence achetée (ACHAT) est attribuée par le superadmin uniquement.
    const formules = toutesLesFormules.filter((p) => String(p.code).toUpperCase() !== 'ACHAT');
    const numerosService = [numeros.ORANGE_MONEY, numeros.WAVE, numeros.MOBICASH];
    const parDefaut = formules.find((p) => String(p.code).toUpperCase() === planActuel.toUpperCase())?.code
      || formules[0]?.code || planActuel;
    const prix = (p?: SubscriptionPlanLiteDTO) => (p ? `${formaterMontant(Number(p.prix))} ${p.devise || 'XOF'}` : 'Voir plan actif');

    let fichierCamera: File | null = null;
    let flux: MediaStream | null = null;
    let lecture: LectureRecu | null = null;
    let lectureEnCours = false;
    let montantConteste = false;
    let numeroLecture = 0;

    const arreterCamera = () => {
      flux?.getTracks().forEach((t) => t.stop());
      flux = null;
    };

    const reponse = await Swal.fire({
      title: '',
      html: `
        <div class="text-start">
          <div class="bg-primary text-white px-3 py-2 rounded-top"><strong>${echapper(titre)}</strong></div>
          <div class="border border-top-0 rounded-bottom p-3">
            <div class="mb-1"><strong>1. Envoyez le paiement sur l'un de nos numéros</strong></div>
            <div>Orange Money : ${echapper(numeros.ORANGE_MONEY)}</div>
            <div>Wave : ${echapper(numeros.WAVE)}</div>
            <div class="mb-2">MobiCash : ${echapper(numeros.MOBICASH)}</div>
            <hr />
            <div class="mb-1"><strong>2. Ajoutez la photo du reçu ou du message de transfert</strong></div>
            <button id="swal-open-camera" type="button" class="swal2-confirm swal2-styled" style="display:inline-block;margin:0 8px 10px 0">Ouvrir caméra</button>
            <input id="swal-sub-proof" type="file" accept="image/*" capture="environment" class="swal2-file" style="display:block;width:100%;margin:0 0 10px 0" />
            <div id="swal-camera-wrap" style="display:none;border:1px solid #dbe2ea;border-radius:8px;padding:8px;margin:0 0 10px 0">
              <video id="swal-camera-video" style="width:100%;max-height:220px;background:#111;border-radius:6px" autoplay playsinline muted></video>
              <canvas id="swal-camera-canvas" style="display:none"></canvas>
              <div style="margin-top:8px">
                <button id="swal-camera-shot" type="button" class="swal2-confirm swal2-styled" style="display:inline-block">Capturer</button>
              </div>
            </div>
            <img id="swal-camera-preview" alt="Aperçu du reçu" style="display:none;width:100%;max-height:220px;object-fit:contain;border-radius:6px;margin:0 0 10px 0" />
            <div id="swal-lecture" class="alert p-2 mb-2" style="display:none"></div>
            <hr />
            <div class="mb-1"><strong>3. Formule</strong></div>
            <select id="swal-sub-plan" class="swal2-input" style="margin:0 0 6px 0;width:100%"></select>
            <button id="swal-contester" type="button" class="btn btn-link btn-sm p-0 mb-2" style="display:none">Ce n'est pas le bon montant ?</button>
            <div class="mb-2"><strong>Montant de la formule</strong> : <span id="swal-sub-amount"></span></div>
            <label class="form-label mt-1">Canal utilisé</label>
            <select id="swal-sub-mode" class="swal2-input" style="margin:0 0 10px 0;width:100%">
              <option value="ORANGE_MONEY">Orange Money</option>
              <option value="WAVE">Wave</option>
              <option value="MOBICASH">MobiCash</option>
            </select>
            <label class="form-label">Référence transfert (optionnel)</label>
            <input id="swal-sub-ref" class="swal2-input" style="margin:0 0 10px 0;width:100%" placeholder="Ex: OM123456" />
            <label class="form-label">Note (optionnel)</label>
            <input id="swal-sub-note" class="swal2-input" style="margin:0;width:100%" placeholder="Infos utiles" />
          </div>
        </div>
      `,
      showCancelButton: true,
      confirmButtonText: 'Soumettre',
      cancelButtonText: 'Annuler',
      didOpen: () => {
        const el = <T extends HTMLElement>(id: string) => document.getElementById(id) as T | null;
        const selectFormule = el<HTMLSelectElement>('swal-sub-plan');
        const montantFormule = el<HTMLSpanElement>('swal-sub-amount');
        const zoneLecture = el<HTMLDivElement>('swal-lecture');
        const boutonContester = el<HTMLButtonElement>('swal-contester');
        const selectCanal = el<HTMLSelectElement>('swal-sub-mode');
        const champFichier = el<HTMLInputElement>('swal-sub-proof');
        const apercu = el<HTMLImageElement>('swal-camera-preview');

        const afficherFormules = (liste: SubscriptionPlanLiteDTO[], choisie?: string) => {
          if (!selectFormule) return;
          const garder = choisie || selectFormule.value || parDefaut;
          selectFormule.innerHTML = liste.length
            ? liste.map((p) => `<option value="${echapper(p.code)}">${echapper(p.libelle || p.code)} (${echapper(prix(p))})</option>`).join('')
            : `<option value="${echapper(parDefaut)}">${echapper(parDefaut)}</option>`;
          if (liste.some((p) => p.code === garder)) selectFormule.value = garder;
          majMontant();
        };
        const majMontant = () => {
          if (montantFormule) montantFormule.textContent = prix(formules.find((p) => p.code === selectFormule?.value));
        };
        const message = (genre: 'info' | 'success' | 'warning', html: string) => {
          if (!zoneLecture) return;
          zoneLecture.className = `alert alert-${genre} p-2 mb-2`;
          zoneLecture.style.display = 'block';
          zoneLecture.innerHTML = html;
        };

        const appliquerLecture = (r: LectureRecu) => {
          lecture = r;
          montantConteste = false;
          if (r.canal && selectCanal) selectCanal.value = r.canal;
          const alerteNumero = r.numeroDestinataire && !r.numeroConnu
            ? `<div class="mt-1">⚠ Le numéro lu sur le reçu (${echapper(r.numeroDestinataire)}) n'est pas notre numéro de paiement actuel. Vérifiez à qui vous avez envoyé l'argent : le superadmin contrôlera.</div>`
            : '';
          if (!r.montant) {
            afficherFormules(formules);
            if (boutonContester) boutonContester.style.display = 'none';
            message('warning', `Le montant n'a pas pu être lu sur la photo. Choisissez votre formule : le superadmin vérifiera le reçu.${alerteNumero}`);
            return;
          }
          const correspondantes = formules.filter((p) => Number(p.prix) === r.montant);
          if (correspondantes.length) {
            afficherFormules(correspondantes, correspondantes[0].code);
            if (boutonContester) boutonContester.style.display = 'inline-block';
            message('success', `Montant lu sur le reçu : <strong>${formaterMontant(r.montant)} FCFA</strong>. La formule correspondante est choisie.${alerteNumero}`);
          } else {
            afficherFormules(formules);
            if (boutonContester) boutonContester.style.display = 'none';
            message('warning', `Montant lu sur le reçu : <strong>${formaterMontant(r.montant)} FCFA</strong>. Aucune formule n'a ce prix : vérifiez le montant envoyé. Le superadmin vérifiera votre demande.${alerteNumero}`);
          }
        };

        const lire = async (fichier: File) => {
          const ceNumero = ++numeroLecture;
          lectureEnCours = true;
          lecture = null;
          message('info', 'Lecture du reçu en cours…');
          const r = await lireRecuPaiement(fichier, numerosService);
          if (ceNumero !== numeroLecture) return; // une autre photo a été choisie entre-temps
          lectureEnCours = false;
          appliquerLecture(r);
        };

        afficherFormules(formules, parDefaut);
        selectFormule?.addEventListener('change', majMontant);
        boutonContester?.addEventListener('click', () => {
          montantConteste = true;
          afficherFormules(formules);
          boutonContester.style.display = 'none';
          message('warning', 'Choisissez la formule que vous avez payée. Le superadmin comparera avec votre reçu.');
        });

        champFichier?.addEventListener('change', () => {
          const f = champFichier.files?.[0];
          if (!f) return;
          fichierCamera = null;
          if (apercu) {
            apercu.src = URL.createObjectURL(f);
            apercu.style.display = 'block';
          }
          lire(f);
        });

        const boutonCamera = el<HTMLButtonElement>('swal-open-camera');
        const boutonCapture = el<HTMLButtonElement>('swal-camera-shot');
        const cadreCamera = el<HTMLDivElement>('swal-camera-wrap');
        const video = el<HTMLVideoElement>('swal-camera-video');
        const canvas = el<HTMLCanvasElement>('swal-camera-canvas');

        boutonCamera?.addEventListener('click', async () => {
          try {
            if (!navigator.mediaDevices?.getUserMedia) {
              Swal.showValidationMessage('Caméra non disponible sur ce navigateur. Choisissez plutôt un fichier.');
              return;
            }
            arreterCamera();
            flux = await navigator.mediaDevices.getUserMedia({ video: { facingMode: { ideal: 'environment' } }, audio: false });
            if (cadreCamera) cadreCamera.style.display = 'block';
            if (video) {
              video.srcObject = flux;
              await video.play().catch(() => null);
            }
          } catch {
            Swal.showValidationMessage('Impossible d’ouvrir la caméra. Vérifiez les permissions puis réessayez.');
          }
        });

        boutonCapture?.addEventListener('click', () => {
          if (!video || !canvas) return;
          canvas.width = video.videoWidth || 1280;
          canvas.height = video.videoHeight || 720;
          canvas.getContext('2d')?.drawImage(video, 0, 0, canvas.width, canvas.height);
          canvas.toBlob((blob) => {
            if (!blob) return;
            fichierCamera = new File([blob], `recu-${Date.now()}.jpg`, { type: 'image/jpeg' });
            if (apercu) {
              apercu.src = URL.createObjectURL(fichierCamera);
              apercu.style.display = 'block';
            }
            if (cadreCamera) cadreCamera.style.display = 'none';
            arreterCamera();
            lire(fichierCamera);
          }, 'image/jpeg', 0.92);
        });
      },
      willClose: arreterCamera,
      preConfirm: () => {
        const val = (id: string) => (document.getElementById(id) as HTMLInputElement | HTMLSelectElement | null)?.value || '';
        const fichier = fichierCamera || (document.getElementById('swal-sub-proof') as HTMLInputElement | null)?.files?.[0];
        if (!fichier) {
          Swal.showValidationMessage('Veuillez joindre la photo du reçu ou du message');
          return null;
        }
        if (lectureEnCours) {
          Swal.showValidationMessage('Lecture du reçu en cours, patientez quelques secondes');
          return null;
        }
        const formule = val('swal-sub-plan');
        if (!formule) {
          Swal.showValidationMessage('Veuillez choisir la formule');
          return null;
        }
        const infos: LectureRecuEnvoyee = {
          montantLu: lecture?.montant,
          numeroLu: lecture?.numeroDestinataire,
          idRecu: lecture?.idTransaction,
          montantConteste,
        };
        return {
          formule,
          canal: val('swal-sub-mode') as 'ORANGE_MONEY' | 'WAVE' | 'MOBICASH',
          ref: val('swal-sub-ref'),
          note: val('swal-sub-note'),
          fichier,
          infos,
        };
      },
    });

    if (!reponse.isConfirmed || !reponse.value) return;
    const v = reponse.value;
    const res = await submitManualSubscriptionPayment(v.formule, v.canal, v.fichier, v.ref, v.note, v.infos);
    await Swal.fire({
      icon: 'success',
      title: 'Demande envoyée',
      text: `Référence : ${res?.reference || 'N/A'} (en attente de validation par le superadmin)`,
    });
  } catch (e: any) {
    await Swal.fire({ icon: 'error', title: 'Erreur', text: e?.message || 'Impossible de créer la demande de paiement.' });
  }
}
