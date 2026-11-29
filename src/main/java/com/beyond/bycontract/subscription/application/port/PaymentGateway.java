package com.beyond.bycontract.subscription.application.port;

import java.util.UUID;

public interface PaymentGateway {

    record CardPaymentMethod(String id, String stripeIdCustomer, String brand, String last4) {}

    record SubscriptionSnapshot(String status, boolean cancelAtPeriodEnd) {}

    String createCheckoutSession(UUID idUser, String email, String stripeIdCustomer, String idPrice, String successUrl, String cancelUrl);

    String createCustomer(UUID idUser, String email, String name);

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
