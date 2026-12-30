-- Les modèles créés par un SUPER_ADMIN sont partagés : visibles et utilisables par tous les utilisateurs (une fois publiés).
-- Les modèles créés depuis le code le sont déjà ; cette migration rattrape ceux qui existaient avant, restés non partagés.
-- Idempotente : un modèle déjà partagé n'est pas touché.
UPDATE templates t SET shared = true
FROM users u
WHERE t.id_author = u.id
  AND u.role = 'SUPER_ADMIN'
  AND t.shared IS DISTINCT FROM true;
