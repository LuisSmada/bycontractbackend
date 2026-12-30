package com.beyond.bycontract.subscription.application.port;

import com.beyond.bycontract.subscription.domain.model.BillingInfo;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface PaymentGateway {

    record CardPaymentMethod(String id, String stripeIdCustomer, String brand, String last4) {}

    record SubscriptionSnapshot(String status, boolean cancelAtPeriodEnd) {}

    // Offre récurrente ; unitAmount en centimes, hors taxes ; intervalCount : « tous les 2 jours » = interval day, intervalCount 2
    record Plan(String priceId, String productId, String name, long unitAmount, String currency, String interval, long intervalCount, String description) {}

    // Abonnement créé : plan et fin de période pour l'affichage ; paymentClientSecret non nul seulement si la banque exige le 3D Secure
    record CreatedSubscription(String id, String status, Long currentPeriodEnd, String planName, Double planPrice, String paymentClientSecret) {}

    // Offres actives de Stripe, sans filtre : le service retient celles qui sont proposées
    List<Plan> listPlans();

    // Rattache une carte pas encore liée à un client (IllegalArgumentException si ce n'est pas une carte) ; PaymentFailedException si la banque la refuse
    CardPaymentMethod attachPaymentMethod(String stripeIdCustomer, String paymentMethodId);

    // Crée l'abonnement avec cette carte. Sans trialEnd : premier prélèvement immédiat ; avec trialEnd : aucun prélèvement avant cette date.
    // PaymentFailedException si la carte est refusée (l'abonnement incomplet est alors résilié)
    CreatedSubscription createSubscription(UUID idUser, String stripeIdCustomer, String priceId, String paymentMethodId, Instant trialEnd);
    String createCustomer(UUID idUser, String email, String name);

    // Nom, e-mail et adresse du client ; une adresse jamais renseignée donne une première ligne vide
    BillingInfo getBillingInfo(String stripeIdCustomer, String fallbackEmail);

    void updateBillingInfo(String stripeIdCustomer, BillingInfo info);

    // Retourne le client_secret à confirmer côté front avec Stripe.js
    String createSetupIntent(UUID idUser, String stripeIdCustomer);

    // IllegalArgumentException si la méthode de paiement n'existe pas ou n'est pas une carte
    CardPaymentMethod getCardPaymentMethod(String paymentMethodId);

    // Définit la carte par défaut du client et, s'il existe, de l'abonnement
    void setDefaultPaymentMethod(String stripeIdCustomer, String stripeIdSubscription, String paymentMethodId);

    // Règle la dernière facture ouverte avec cette carte ; PaymentFailedException si le paiement est refusé
    void payLatestOpenInvoice(String stripeIdCustomer, String paymentMethodId);

    SubscriptionSnapshot getSubscription(String stripeIdSubscription);

    // Résiliation immédiate (pas de fin de période) ; sans effet si l'abonnement n'existe plus ou est déjà résilié
    void cancelSubscriptionNow(String stripeIdSubscription);

    // Sans effet si le client n'existe plus
    void deleteCustomer(String stripeIdCustomer);
}
