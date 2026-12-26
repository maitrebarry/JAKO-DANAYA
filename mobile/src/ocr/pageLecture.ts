/**
 * Page de lecture chargée dans la WebView cachée : le moteur tesseract.js est inclus dans la page,
 * ses fichiers (travailleur, cœur, langue française) viennent du site, dossier /ocr.
 * La page reçoit l'image par window.lireRecu(id, image) et répond par postMessage.
 */
export function construirePageLecture(moteur: string, site: string): string {
  return `<!DOCTYPE html><html><head><meta charset="utf-8"></head><body>
<script>${moteur.replace(/<\/script/gi, '<\\/script')}</script>
<script>
  var travailleur = null;
  function envoyer(o) {
    var t = JSON.stringify(o);
    if (window.ReactNativeWebView) window.ReactNativeWebView.postMessage(t);
    else if (window.surReponseLecture) window.surReponseLecture(t);
  }
  function obtenir() {
    if (!travailleur) {
      travailleur = Tesseract.createWorker('fra', 1, {
        workerPath: '${site}/ocr/worker.min.js',
        corePath: '${site}/ocr',
        langPath: '${site}/ocr',
        gzip: false
      });
    }
    return travailleur;
  }
  window.lireRecu = function (id, image) {
    obtenir()
      .then(function (w) { return w.recognize(image); })
      .then(function (r) { envoyer({ id: id, texte: (r && r.data && r.data.text) || '' }); })
      .catch(function (e) { travailleur = null; envoyer({ id: id, texte: '', erreur: String((e && e.message) || e) }); });
  };
  envoyer({ pret: true });
</script></body></html>`;
}
