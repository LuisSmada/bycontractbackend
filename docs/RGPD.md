# RGPD — BYCONTRACT

Ce document décrit comment le backend traite les données personnelles. Il sert de base au registre des traitements (art. 30) ; il ne remplace pas une validation juridique.

## Rôles

- **BYCONTRACT est responsable de traitement** pour les données de ses utilisateurs (compte, facturation).
- **BYCONTRACT est sous-traitant** pour les données que l'utilisateur saisit sur ses contreparties (entreprises, tiers particuliers, signataires, contenu des contrats). Un contrat de sous-traitance (art. 28) doit figurer dans les CGU.

## Données traitées

| Donnée | Finalité | Base légale | Conservation |
|---|---|---|---|
| Compte : nom, prénom, email, mot de passe (haché BCrypt) | Fournir le service, authentifier | Contrat | Jusqu'à la suppression du compte |
| Preuve d'acceptation des CGU (date, version) | Prouver le consentement | Obligation légale / intérêt légitime | Jusqu'à la suppression du compte |
| Abonnement : statut, plan, marque et 4 derniers chiffres de la carte | Facturation | Contrat | Jusqu'à la suppression du compte |
| Entreprises, tiers particuliers, modèles, contrats, échéances, journal de traitement des échéances (qui a fait quoi, quand), notifications | Gestion des contrats | Contrat | Jusqu'à suppression par l'utilisateur ou du compte (notifications : 365 jours) |
| Demandes de signature (email, nom des signataires), PDF signé, journal d'audit | Signature électronique | Contrat | Avec le contrat |
| Lettres de non-reconduction / résiliation (texte, destinataire, PDF signé) | Aide à la résiliation | Contrat | Avec le contrat ; brouillons supprimables par l'utilisateur |
| Avenants (texte, conditions modifiées avant/après, PDF signé) et historique des versions | Faire évoluer un contrat signé | Contrat | Avec le contrat ; brouillons supprimables par l'utilisateur |
| Préférence d'emails (`emailNotifications`), rappels d'échéance par e-mail (jours choisis, `reminderOffsetsDays`) et récapitulatif hebdomadaire du lundi (`weeklyDigest`) | Prévenir des échéances | Contrat (service demandé) ; désactivable, avec lien de désinscription dans chaque e-mail | Jusqu'à la suppression du compte |
| Hash du jeton du flux calendrier | Abonnement à l'agenda | Contrat | Jusqu'à révocation ou suppression du compte |
| État de la visite guidée (terminée ou quittée, date, dernière étape) | Ne proposer la visite qu'une fois et mesurer l'activation | Intérêt légitime | Jusqu'à la suppression du compte ; absent des e-mails et de l'export |
| Inscription en attente (email, code OTP haché) | Vérifier l'email | Contrat | 10 minutes, purge quotidienne |
| Jeton de réinitialisation du mot de passe (haché SHA-256) | Récupération de compte | Contrat | 15 minutes, purge quotidienne |
| Journal d'audit RGPD (référence technique, action, date : export, suppression, changement de mot de passe, acceptation des CGU) | Responsabilité (art. 5.2) | Intérêt légitime | 365 jours (`RETENTION_AUDIT_LOG_DAYS`) |
| Messages au support (catégorie, texte, chemin de la page, date, statut d'envoi) ; le texte peut contenir des données personnelles | Répondre à la demande de l'utilisateur | Intérêt légitime / contrat | 12 mois (`RETENTION_SUPPORT_MESSAGES_DAYS`), supprimés avec le compte ; inclus dans l'export. Le texte n'est jamais écrit dans les logs. Un accusé de réception reprenant le message est envoyé à son auteur seul |

Aucune adresse IP ni donnée de navigation n'est stockée par l'application.

## Sous-traitants ultérieurs

| Prestataire | Usage | Localisation | À faire |
|---|---|---|---|
| AWS S3 | PDF signés, audit logs, médias | Région `AWS_REGION` (par défaut `eu-north-1`, UE) | Signer le DPA AWS ; garder une région UE |
| Stripe | Paiement, abonnement | UE/États-Unis (clauses contractuelles types) | DPA Stripe |
| DocuSeal | Signature électronique | `api.docuseal.eu` (UE) | DPA DocuSeal ; ne pas utiliser `api.docuseal.com` |
| Gmail (SMTP) | Emails transactionnels | États-Unis | Remplacer par un prestataire d'emailing UE (Brevo, Scaleway...) ou encadrer par les CCT |
| Hébergeur du backend et de PostgreSQL | Hébergement | À renseigner | DPA et hébergement UE |

## Droits des personnes

| Droit | Mise en œuvre |
|---|---|
| Information (art. 13) | Politique de confidentialité à publier côté front ; sa version est suivie par `LEGAL_TERMS_VERSION` |
| Consentement (art. 7) | Obligatoire à l'inscription (`acceptTerms`), date et version stockées ; `GET /auth/me` indique `termsUpToDate` ; `POST /users/me/consent` pour accepter une nouvelle version |
| Accès et portabilité (art. 15, 20) | `GET /users/me/export` : JSON complet, disponible même en lecture seule |
| Rectification (art. 16) | `PATCH /users/{id}`, et édition de toutes les ressources |
| Effacement (art. 17) | `DELETE /users/{id}` : base de données, fichiers S3, demandes DocuSeal (archivées), client Stripe, abonnement résilié. Une trace anonyme `ACCOUNT_DELETED` est conservée |
| Opposition, limitation (art. 18, 21) | Sur demande par email au support : traitement manuel |

Les tiers (contreparties, signataires) exercent leurs droits **auprès de l'utilisateur** qui a saisi leurs données ; celui-ci peut les modifier ou les supprimer depuis l'application.

## Mesures de sécurité (art. 32)

- Mots de passe hachés ; jetons de réinitialisation hachés en base, valables 15 minutes et à usage unique.
- Cookie JWT `HttpOnly`, `Secure` par défaut, `SameSite=Lax`.
- Isolation multi-tenant : toutes les lectures, écritures et contrôles d'unicité sont limités à l'utilisateur connecté.
- Limitation des tentatives sur `/auth/*` (10 par minute et par IP, 429 au-delà).
- Messages au support : 5 par heure et 20 par jour par utilisateur (429 avec `Retry-After` au-delà), doublons à moins de 60 secondes ignorés.
- En-têtes de sécurité : `nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy: no-referrer`, HSTS en HTTPS.
- Swagger désactivé par défaut.
- S3 : chiffrement côté serveur (AES-256), liens de téléchargement de 15 minutes.
- Logs : aucune adresse email, aucun contenu de contrat ni hash de mot de passe (`toString` des entités réduits à l'identifiant, détail SQL des conflits limité au niveau debug).
- Secrets uniquement dans les variables d'environnement.
- Flux calendrier : URL secrète de 256 bits, seul le hash SHA-256 est stocké, régénérable et révocable ; l'URL contient les titres d'échéances : à traiter comme un mot de passe.

## Conservation

La tâche `DataRetentionScheduler` (03:30 Europe/Paris, verrou ShedLock) supprime les jetons de réinitialisation expirés, les notifications de plus de `RETENTION_NOTIFICATIONS_DAYS` jours, le journal d'audit de plus de `RETENTION_AUDIT_LOG_DAYS` jours et les messages au support de plus de `RETENTION_SUPPORT_MESSAGES_DAYS` jours. Les inscriptions non confirmées sont purgées à 03:00.

## À traiter hors du code

1. Rédiger et publier les CGU et la politique de confidentialité, puis fixer `LEGAL_TERMS_VERSION`.
2. Tenir le registre des traitements (art. 30) à partir de ce document.
3. Signer les DPA des sous-traitants ci-dessus ; remplacer Gmail pour les emails transactionnels.
4. Décider d'une durée de conservation des comptes inactifs ou résiliés (aucune suppression automatique n'existe aujourd'hui) et la communiquer dans la politique de confidentialité.
5. Définir la procédure de notification d'une violation de données (CNIL sous 72 h, art. 33) et la durée de rétention des sauvegardes (elles doivent expirer pour que l'effacement soit effectif).
6. Les demandes DocuSeal supprimées sont **archivées** : l'API ne permet pas la suppression définitive. À purger depuis la console DocuSeal ou à encadrer contractuellement.
7. Les échecs de suppression S3, DocuSeal ou Stripe lors d'un effacement sont écrits au niveau `ERROR` dans les logs : mettre en place une alerte et traiter ces cas manuellement.
8. Analyse d'impact (AIPD) à évaluer avant d'ouvrir les contrats de travail (CDI, CDD, avenants) : données de salariés, plus sensibles.
9. Les routes réservées aux SUPER_ADMIN `/companies/all-companies`, `/contracts/all-contracts` et `/particular-stakeholders/all-particulars` exposent les données de tous les utilisateurs : à réserver à un très petit nombre de comptes ou à supprimer. Les rôles USER et ADMIN ont les mêmes droits (aucune organisation n'existe encore).
10. Le récapitulatif hebdomadaire est un email de service désactivable dans les paramètres du compte ; ajouter un lien de désinscription en un clic dans l'email avant toute campagne plus large.
