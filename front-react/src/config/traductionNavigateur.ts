/**
 * La traduction automatique du navigateur (Google Traduction dans Chrome, Edge...) remplace les
 * textes de la page par les siens. React ne retrouve alors plus ses éléments quand la page change
 * (ajout d'un produit au panier...) et la page devient blanche.
 *
 * La page est déclarée en français et non traduisible (index.html). Si une traduction est quand même
 * forcée, ces deux opérations ne font plus planter l'application : elles ignorent l'élément disparu.
 */
export function proteger() {
  if (typeof Node !== 'function' || !Node.prototype) return;
  const retirer = Node.prototype.removeChild;
  Node.prototype.removeChild = function <T extends Node>(this: Node, enfant: T): T {
    if (enfant.parentNode !== this) {
      enfant.parentNode?.removeChild(enfant);
      return enfant;
    }
    return retirer.call(this, enfant) as T;
  };
  const inserer = Node.prototype.insertBefore;
  Node.prototype.insertBefore = function <T extends Node>(this: Node, nouveau: T, repere: Node | null): T {
    if (repere && repere.parentNode !== this) return inserer.call(this, nouveau, null) as T;
    return inserer.call(this, nouveau, repere) as T;
  };
}
