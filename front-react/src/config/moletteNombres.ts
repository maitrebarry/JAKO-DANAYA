/**
 * Dans un champ nombre actif, la molette change la valeur au lieu de faire défiler la page :
 * une quantité pouvait changer sans que le vendeur s'en aperçoive, et le total avec.
 * On quitte le champ dès que la molette tourne ; la page défile normalement.
 */
export function bloquerMoletteSurNombres() {
  document.addEventListener('wheel', () => {
    const actif = document.activeElement;
    if (actif instanceof HTMLInputElement && actif.type === 'number') actif.blur();
  }, { capture: true, passive: true });
}
