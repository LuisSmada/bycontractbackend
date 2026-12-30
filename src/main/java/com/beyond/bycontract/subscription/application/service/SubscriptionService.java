package com.beyond.bycontract.subscription.application.service;

import com.beyond.bycontract.shared.exception.ExternalServiceException;
import com.beyond.bycontract.subscription.application.dto.FacturationInformationsResponse;
import com.beyond.bycontract.subscription.application.dto.InvoiceResponse;
import com.beyond.bycontract.subscription.application.dto.PlanResponse;
import com.beyond.bycontract.subscription.application.dto.SubscriptionCreatedResponse;
import com.beyond.bycontract.subscription.application.dto.SubscriptionStatusResponse;
import com.beyond.bycontract.subscription.application.port.PaymentGateway;
import com.beyond.bycontract.subscription.domain.exception.BillingInfoRequiredException;
import com.beyond.bycontract.subscription.domain.exception.PaymentFailedException;
import com.beyond.bycontract.subscription.domain.exception.PaymentMethodNotOwnedException;
import com.beyond.bycontract.subscription.domain.model.BillingInfo;
import com.beyond.bycontract.user.domain.exception.UserNotFoundException;
import com.beyond.bycontract.user.domain.model.User;
import com.beyond.bycontract.user.domain.repository.UserRepository;
import com.stripe.exception.StripeException;
import com.stripe.model.*;
import com.stripe.param.InvoiceListParams;
import com.stripe.param.SubscriptionUpdateParams;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class SubscriptionService {

    private final PaymentGateway paymentGateway;
    private final UserRepository userRepository;
    private final PlanCatalog planCatalog;

    public List<PlanResponse> getPlans() {
        return planCatalog.plans();
    }

    /**
     * Abonne l'utilisateur à une offre avec une carte enregistrée via le SetupIntent. L'essai s'arrête et le premier prélèvement
     * est immédiat. Si la banque exige le 3D Secure, la réponse porte le client_secret à confirmer côté front, puis l'abonnement
     * s'active (webhook, ou relecture du statut) ; d'ici là, l'essai qui court encore garde son accès. Si la banque refuse la carte,
     * rien ne change : l'essai reste intact.
     */
    @Transactional(noRollbackFor = {PaymentFailedException.class, ExternalServiceException.class})
    public SubscriptionCreatedResponse subscribe(UUID idUser, String priceId, String paymentMethodId) {
        PlanResponse plan = planCatalog.find(priceId)
                .orElseThrow(() -> new IllegalArgumentException("Cette offre n'existe pas ou n'est plus proposée."));

        // Le verrou sérialise les appels simultanés : un seul abonnement est créé
        User user = userRepository.getUserByIdWithLock(idUser).orElseThrow(() -> new UserNotFoundException(idUser));
        assertCanSubscribe(user);

        // La première facture ne sort jamais sans nom ni adresse : ils sont demandés avant l'abonnement (PUT /subscriptions/billing-info)
        String stripeIdCustomer = user.getStripeIdCustomer();
        if (stripeIdCustomer == null || stripeIdCustomer.isBlank()
                || !paymentGateway.getBillingInfo(stripeIdCustomer, user.getEmail()).isComplete()) {
            throw new BillingInfoRequiredException("Renseignez le nom et l'adresse de facturation avant de vous abonner.");
        }

        PaymentGateway.CardPaymentMethod card = paymentGateway.getCardPaymentMethod(paymentMethodId);
        if (card.stripeIdCustomer() == null) {
            card = paymentGateway.attachPaymentMethod(stripeIdCustomer, paymentMethodId);
        } else if (!card.stripeIdCustomer().equals(stripeIdCustomer)) {
            throw new PaymentMethodNotOwnedException("Cette carte n'appartient pas à votre compte.");
        }
        paymentGateway.setDefaultPaymentMethod(stripeIdCustomer, null, card.id());

        // Après toutes les validations : à partir d'ici, l'état local suit celui de Stripe même si le paiement échoue
        releaseUnfinishedSubscription(user);
        PaymentGateway.CreatedSubscription created = paymentGateway.createSubscription(user.getId(), stripeIdCustomer, plan.priceId(), card.id());

        user.updateIdSubscription(created.id());
        user.updateSubscriptionStatus(created.status());
        user.setCardData(card.brand(), card.last4());
        if (created.planName() != null && created.planPrice() != null) {
            user.setPlanData(created.planName(), created.planPrice(), created.currentPeriodEnd());
        } else {
            user.updatePeriodEnd(created.currentPeriodEnd());
        }
        userRepository.updateUser(user);

        return SubscriptionCreatedResponse.of(toStatusResponse(user), created.paymentClientSecret());
    }

    // Abonnement qui n'a jamais été payé : 3D Secure resté en attente (ou expiré), ou prélèvement différé à la fin de l'essai
    // (ancien fonctionnement). Il ne doit ni empêcher de s'abonner ni être doublé.
    private static boolean hasUnfinishedSubscription(User user) {
        String status = user.getStripeSubscriptionStatus();
        return user.hasStripeSubscription() && ("incomplete".equals(status) || "incomplete_expired".equals(status) || "trialing".equals(status));
    }

    // Résilie l'abonnement non payé (sans débit) : le compte retrouve son essai, puis un abonnement neuf est créé avec prélèvement immédiat
    private void releaseUnfinishedSubscription(User user) {
        if (!hasUnfinishedSubscription(user)) {
            return;
        }
        if (!"incomplete_expired".equals(user.getStripeSubscriptionStatus())) {
            paymentGateway.cancelSubscriptionNow(user.getStripeIdSubscription());
        }
        user.abandonSubscriptionAttempt();
        userRepository.updateUser(user);
    }

    private static void assertCanSubscribe(User user) {
        if (hasUnfinishedSubscription(user)) {
            return;
        }
        String status = user.getStripeSubscriptionStatus();
        if ("cancel_at_period_end".equals(status)) {
            throw new IllegalStateException("Votre abonnement est résilié à la fin de la période en cours : réactivez-le au lieu d'en créer un nouveau.");
        }
        if ("past_due".equals(status) || "unpaid".equals(status)) {
            throw new IllegalStateException("Votre dernier paiement a échoué : mettez à jour votre carte pour régulariser votre abonnement.");
        }
        if ("active".equals(status) || (user.hasStripeSubscription() && !"canceled".equals(status))) {
            throw new IllegalStateException("Vous avez déjà un abonnement actif.");
        }
    }

    private String ensureStripeCustomer(User user) {
        String stripeIdCustomer = user.getStripeIdCustomer();
        if (stripeIdCustomer == null || stripeIdCustomer.isBlank()) {
            stripeIdCustomer = paymentGateway.createCustomer(user.getId(), user.getEmail(), user.getFirstName() + " " + user.getLastName());
            user.updateIdCustomer(stripeIdCustomer);
            userRepository.updateUser(user);
        }
        return stripeIdCustomer;
    }

    @Transactional
    public SubscriptionStatusResponse getSubscriptionData(UUID idUser) {
        User user = userRepository.getUserById(idUser).orElseThrow(() -> new UserNotFoundException(idUser));
        if (awaitsStripeConfirmation(user)) {
            user = refreshStatusFromStripe(idUser, user);
        }
        return toStatusResponse(user);
    }

    // 3D Secure à confirmer, ou fin d'un essai déjà abonné : Stripe décide, et son webhook peut arriver après la relecture du front
    private static boolean awaitsStripeConfirmation(User user) {
        if (!user.hasStripeSubscription()) {
            return false;
        }
        String status = user.getStripeSubscriptionStatus();
        return "incomplete".equals(status)
                || ("trialing".equals(status) && user.getTrialEndDate() != null && user.getTrialEndDate().isBefore(LocalDateTime.now()));
    }

    private User refreshStatusFromStripe(UUID idUser, User current) {
        PaymentGateway.SubscriptionSnapshot subscription;
        try {
            subscription = paymentGateway.getSubscription(current.getStripeIdSubscription());
        } catch (ExternalServiceException e) {
            // Stripe indisponible : le statut enregistré reste affiché, le webhook le corrigera
            return current;
        }
        User user = userRepository.getUserByIdWithLock(idUser).orElseThrow(() -> new UserNotFoundException(idUser));
        if ("incomplete_expired".equals(subscription.status())) {
            // 3D Secure jamais confirmé : le compte retrouve son essai
            user.abandonSubscriptionAttempt();
        } else {
            user.updateSubscriptionStatus(localStatus(subscription));
        }
        return userRepository.updateUser(user);
    }

    // Même règle que le webhook customer.subscription.updated
    private static String localStatus(PaymentGateway.SubscriptionSnapshot subscription) {
        return "active".equals(subscription.status()) && subscription.cancelAtPeriodEnd() ? "cancel_at_period_end" : subscription.status();
    }

    private SubscriptionStatusResponse toStatusResponse(User user) {
        String status = user.getStripeSubscriptionStatus() != null ? user.getStripeSubscriptionStatus() : "inactive";

        if(user.isTrialExpired()) {
            status = "trial_expired";
        }

        Long periodEnd = user.getCurrentPeriodEnd();
        LocalDateTime currentPeriodEnd = periodEnd != null ? LocalDateTime.ofInstant(Instant.ofEpochSecond(periodEnd), ZoneOffset.UTC): null;

        return new SubscriptionStatusResponse(status, user.getTrialEndDate(), user.getCardBrand(), user.getCardLast4(), user.getPlanName(), user.getPlanPrice(), currentPeriodEnd, !user.canWrite());
    }

    /**
     * Prépare l'ajout d'une carte : crée le client Stripe s'il n'existe pas encore (essai sans carte),
     * puis un SetupIntent limité aux cartes et réutilisable hors session.
     * Retourne le client_secret que le front confirme avec Stripe.js.
     */
    @Transactional
    public String createSetupIntent(UUID idUser) {
        // Le verrou sérialise deux appels simultanés : un seul client Stripe est créé
        User user = userRepository.getUserByIdWithLock(idUser).orElseThrow(() -> new UserNotFoundException(idUser));

        return paymentGateway.createSetupIntent(user.getId(), ensureStripeCustomer(user));
    }

    /**
     * Définit la carte (déjà confirmée via le SetupIntent) comme carte par défaut du client et de l'abonnement.
     * Si l'abonnement est en impayé, la dernière facture ouverte est réglée avec cette carte.
     * La carte est enregistrée localement même si ce paiement est refusé (400).
     */
    @Transactional(noRollbackFor = PaymentFailedException.class)
    public SubscriptionStatusResponse updatePaymentMethod(UUID idUser, String paymentMethodId) {
        User current = userRepository.getUserById(idUser).orElseThrow(() -> new UserNotFoundException(idUser));

        String stripeIdCustomer = current.getStripeIdCustomer();
        if (stripeIdCustomer == null || stripeIdCustomer.isBlank()) {
            throw new IllegalStateException("Aucun profil de facturation : ajoutez d'abord une carte.");
        }

        PaymentGateway.CardPaymentMethod card = paymentGateway.getCardPaymentMethod(paymentMethodId);
        if (card.stripeIdCustomer() == null) {
            throw new IllegalArgumentException("Cette carte n'est pas encore enregistrée : confirmez d'abord l'ajout de carte.");
        }
        if (!card.stripeIdCustomer().equals(stripeIdCustomer)) {
            throw new PaymentMethodNotOwnedException("Cette carte n'appartient pas à votre compte.");
        }

        String stripeIdSubscription = current.getStripeIdSubscription();
        paymentGateway.setDefaultPaymentMethod(stripeIdCustomer, stripeIdSubscription, card.id());

        // Appels Stripe terminés avant de verrouiller la ligne en base
        PaymentFailedException paymentFailure = null;
        if ("past_due".equals(current.getStripeSubscriptionStatus())) {
            try {
                paymentGateway.payLatestOpenInvoice(stripeIdCustomer, card.id());
            } catch (PaymentFailedException e) {
                paymentFailure = e;
            }
        }

        PaymentGateway.SubscriptionSnapshot subscription = paymentFailure == null && stripeIdSubscription != null && !stripeIdSubscription.isBlank()
                ? paymentGateway.getSubscription(stripeIdSubscription)
                : null;

        User user = userRepository.getUserByIdWithLock(idUser).orElseThrow(() -> new UserNotFoundException(idUser));
        user.setCardData(card.brand(), card.last4());
        if (subscription != null) {
            user.updateSubscriptionStatus(localStatus(subscription));
        }
        userRepository.updateUser(user);

        if (paymentFailure != null) {
            throw paymentFailure;
        }
        return toStatusResponse(user);
    }

    public List<InvoiceResponse> getUserInvoices(UUID idUser) {
        User user = userRepository.getUserById(idUser)
                .orElseThrow(() -> new UserNotFoundException(idUser));

        // Si l'utilisateur n'est pas encore client Stripe (ex: essai gratuit), on renvoie une liste vide
        if (user.getStripeIdCustomer() == null || user.getStripeIdCustomer().isBlank()) {
            return Collections.emptyList();
        }

        try {
            InvoiceListParams params = InvoiceListParams.builder()
                    .setCustomer(user.getStripeIdCustomer())
                    .setLimit(24L) // Les 24 dernières factures (2 ans en mensuel)
                    .build();

            InvoiceCollection invoices = Invoice.list(params);

            return invoices.getData().stream()
                    .filter(invoice -> !"draft".equals(invoice.getStatus())) // Ignore les brouillons en cours
                    .map(this::mapToDto)
                    .toList();

        } catch (StripeException e) {
            log.error("Erreur lors de la récupération des factures Stripe pour l'utilisateur {}", idUser, e);
            throw new ExternalServiceException("Impossible de récupérer l'historique de facturation.", e);
        }
    }

    private InvoiceResponse mapToDto(Invoice invoice) {
        LocalDateTime date = invoice.getCreated() != null
                ? LocalDateTime.ofInstant(Instant.ofEpochSecond(invoice.getCreated()), ZoneOffset.UTC)
                : null;

        // getTotal() reflète le montant final TTC de la facture (en centimes)
        Double amount = invoice.getTotal() != null ? invoice.getTotal() / 100.0 : 0.0;

        return new InvoiceResponse(
                invoice.getId(),
                invoice.getNumber(),
                date,
                amount,
                invoice.getCurrency(),
                invoice.getStatus(),
                invoice.getInvoicePdf(),
                invoice.getHostedInvoiceUrl()
        );
    }

    @Transactional
    public void cancelSubscription(UUID userId) {
        updateCancelAtPeriodEnd(userId, true);
    }

    @Transactional
    public void reactivateSubscription(UUID userId) {
        updateCancelAtPeriodEnd(userId, false);
    }

    private void updateCancelAtPeriodEnd(UUID userId, boolean cancelAtPeriodEnd) {
        // Utilise ta méthode avec PESSIMISTIC_WRITE pour éviter les conflits avec les webhooks
        User user = userRepository.getUserById(userId)
                .orElseThrow(() -> new UserNotFoundException(userId));

        if (user.getStripeIdSubscription() == null || user.getStripeIdSubscription().isBlank()) {
            throw new IllegalStateException("Aucun abonnement Stripe associé à cet utilisateur.");
        }

        // Garde-fous métier
        String currentStatus = user.getStripeSubscriptionStatus();
        if ("canceled".equals(currentStatus)) {
            throw new IllegalStateException("Cet abonnement est déjà expiré. Veuillez souscrire à nouveau.");
        }
        if (cancelAtPeriodEnd && "cancel_at_period_end".equals(currentStatus)) {
            return; // Déjà en cours d'annulation (idempotent)
        }
        if (!cancelAtPeriodEnd && "active".equals(currentStatus)) {
            return; // Déjà actif (idempotent)
        }

        try {
            Subscription subscription = Subscription.retrieve(user.getStripeIdSubscription());

            SubscriptionUpdateParams params = SubscriptionUpdateParams.builder()
                    .setCancelAtPeriodEnd(cancelAtPeriodEnd)
                    .build();

            Subscription updated = subscription.update(params);

            // Mise à jour immédiate en base pour une UX instantanée ; réactiver rend le statut réel (un essai reste « trialing »)
            user.updateSubscriptionStatus(cancelAtPeriodEnd ? "cancel_at_period_end" : updated.getStatus());
            userRepository.updateUser(user);

        } catch (StripeException e) {
            log.error("Erreur Stripe lors de la mise à jour de l'abonnement pour l'utilisateur {}", userId, e);
            throw new ExternalServiceException("Impossible de modifier l'abonnement auprès de Stripe.", e);
        }
    }

    /**
     * Nom, e-mail et adresse de facturation. Jamais d'erreur pour un utilisateur sans profil de facturation (essai, sans abonnement) :
     * il reçoit des champs vides, avec l'e-mail de son compte.
     */
    public FacturationInformationsResponse getFacturationInformations(UUID userId) {
        User user = userRepository.getUserById(userId)
                .orElseThrow(() -> new UserNotFoundException(userId));

        BillingInfo info = user.getStripeIdCustomer() == null || user.getStripeIdCustomer().isBlank()
                ? BillingInfo.empty(user.getEmail())
                : paymentGateway.getBillingInfo(user.getStripeIdCustomer(), user.getEmail());
        return toResponse(info);
    }

    /**
     * Enregistre les informations de facturation, y compris pendant l'essai et sans abonnement : le client Stripe est créé
     * au besoin. Le checkout et la première facture les reprennent ensuite.
     */
    @Transactional
    public FacturationInformationsResponse updateFacturationInformations(UUID userId, FacturationInformationsResponse dto) {
        BillingInfo info = BillingInfo.validated(dto.name(), dto.email(), dto.line1(), dto.line2(), dto.city(), dto.postalCode(), dto.country());

        // Le verrou sérialise les appels simultanés : un seul client Stripe est créé
        User user = userRepository.getUserByIdWithLock(userId)
                .orElseThrow(() -> new UserNotFoundException(userId));

        paymentGateway.updateBillingInfo(ensureStripeCustomer(user), info);
        return toResponse(info);
    }

    private static FacturationInformationsResponse toResponse(BillingInfo info) {
        return new FacturationInformationsResponse(info.name(), info.email(), info.line1(), info.line2(), info.city(), info.postalCode(), info.country());
    }
}
