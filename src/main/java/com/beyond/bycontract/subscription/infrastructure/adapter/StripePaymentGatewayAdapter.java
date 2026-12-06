package com.beyond.bycontract.subscription.infrastructure.adapter;

import com.beyond.bycontract.shared.exception.ExternalServiceException;
import com.beyond.bycontract.subscription.application.port.PaymentGateway;
import com.beyond.bycontract.subscription.domain.exception.PaymentFailedException;
import com.stripe.exception.CardException;
import com.stripe.exception.InvalidRequestException;
import com.stripe.exception.StripeException;
import com.stripe.model.Customer;
import com.stripe.model.Invoice;
import com.stripe.model.PaymentMethod;
import com.stripe.model.SetupIntent;
import com.stripe.model.Subscription;
import com.stripe.model.checkout.Session;
import com.stripe.param.CustomerCreateParams;
import com.stripe.param.CustomerUpdateParams;
import com.stripe.param.InvoiceListParams;
import com.stripe.param.InvoicePayParams;
import com.stripe.param.SetupIntentCreateParams;
import com.stripe.param.SubscriptionUpdateParams;
import com.stripe.param.checkout.SessionCreateParams;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

@Component
@Slf4j
public class StripePaymentGatewayAdapter implements PaymentGateway {

    @Override
    public String createCheckoutSession(UUID idUser, String email, String stripeIdCustomer, String idPrice, String successUrl, String cancelUrl) {
        try {
            SessionCreateParams.Builder paramsBuilder = SessionCreateParams.builder()
                    // Mode Abonnement
                    .setMode(SessionCreateParams.Mode.SUBSCRIPTION)
                    .setClientReferenceId(idUser.toString())
                    .addPaymentMethodType(SessionCreateParams.PaymentMethodType.CARD)
                    .setSuccessUrl(successUrl)
                    .setCancelUrl(cancelUrl)
                    .addLineItem(SessionCreateParams.LineItem.builder()
                            .setPrice(idPrice)
                            .setQuantity(1L)
                            .build())
                    // IMPORTANT : Permet de retrouver l'utilisateur dans le Webhook
                    .putMetadata("idUser", idUser.toString());


            if (stripeIdCustomer != null && !stripeIdCustomer.isBlank()) {
                paramsBuilder.setCustomer(stripeIdCustomer);
            } else {
                paramsBuilder.setCustomerEmail(email);
            }

            Session session = Session.create(paramsBuilder.build());
            return session.getUrl();
        }catch (Exception e) {
            log.error("Échec de la création de la session Stripe Checkout", e);
            throw new ExternalServiceException("Erreur lors de la création de la session Stripe", e);
        }
    }

    @Override
    public String createCustomer(UUID idUser, String email, String name) {
        try {
            return Customer.create(CustomerCreateParams.builder()
                    .setEmail(email)
                    .setName(name)
                    .putMetadata("idUser", idUser.toString())
                    .build()).getId();
        } catch (StripeException e) {
            throw stripeFailure("création du client Stripe", e);
        }
    }

    @Override
    public String createSetupIntent(UUID idUser, String stripeIdCustomer) {
        try {
            return SetupIntent.create(SetupIntentCreateParams.builder()
                    .setCustomer(stripeIdCustomer)
                    .addPaymentMethodType("card")
                    .setUsage(SetupIntentCreateParams.Usage.OFF_SESSION)
                    .putMetadata("idUser", idUser.toString())
                    .build()).getClientSecret();
        } catch (StripeException e) {
            throw stripeFailure("création du SetupIntent", e);
        }
    }

    @Override
    public CardPaymentMethod getCardPaymentMethod(String paymentMethodId) {
        try {
            PaymentMethod paymentMethod = PaymentMethod.retrieve(paymentMethodId);
            if (!"card".equals(paymentMethod.getType()) || paymentMethod.getCard() == null) {
                throw new IllegalArgumentException("Seules les cartes bancaires sont acceptées.");
            }
            return new CardPaymentMethod(
                    paymentMethod.getId(),
                    paymentMethod.getCustomer(),
                    paymentMethod.getCard().getBrand(),
                    paymentMethod.getCard().getLast4()
            );
        } catch (InvalidRequestException e) {
            if ("resource_missing".equals(e.getCode())) {
                throw new IllegalArgumentException("Carte introuvable.");
            }
            throw stripeFailure("lecture de la carte", e);
        } catch (StripeException e) {
            throw stripeFailure("lecture de la carte", e);
        }
    }

    @Override
    public void setDefaultPaymentMethod(String stripeIdCustomer, String stripeIdSubscription, String paymentMethodId) {
        try {
            Customer.retrieve(stripeIdCustomer).update(CustomerUpdateParams.builder()
                    .setInvoiceSettings(CustomerUpdateParams.InvoiceSettings.builder()
                            .setDefaultPaymentMethod(paymentMethodId)
                            .build())
                    .build());

            if (stripeIdSubscription != null && !stripeIdSubscription.isBlank()) {
                Subscription.retrieve(stripeIdSubscription).update(SubscriptionUpdateParams.builder()
                        .setDefaultPaymentMethod(paymentMethodId)
                        .build());
            }
        } catch (StripeException e) {
            throw stripeFailure("définition de la carte par défaut", e);
        }
    }

    @Override
    public void payLatestOpenInvoice(String stripeIdCustomer, String paymentMethodId) {
        try {
            List<Invoice> openInvoices = Invoice.list(InvoiceListParams.builder()
                    .setCustomer(stripeIdCustomer)
                    .setStatus(InvoiceListParams.Status.OPEN)
                    .setLimit(1L)
                    .build()).getData();

            if (openInvoices.isEmpty()) {
                return;
            }

            openInvoices.get(0).pay(InvoicePayParams.builder().setPaymentMethod(paymentMethodId).build());
        } catch (CardException e) {
            log.warn("Paiement de la facture refusé pour le client {} : {}", stripeIdCustomer, e.getMessage());
            throw new PaymentFailedException("Le paiement a été refusé par la banque. Vérifiez votre carte ou essayez-en une autre.", e);
        } catch (StripeException e) {
            throw stripeFailure("paiement de la facture", e);
        }
    }

    @Override
    public SubscriptionSnapshot getSubscription(String stripeIdSubscription) {
        try {
            Subscription subscription = Subscription.retrieve(stripeIdSubscription);
            return new SubscriptionSnapshot(subscription.getStatus(), Boolean.TRUE.equals(subscription.getCancelAtPeriodEnd()));
        } catch (StripeException e) {
            throw stripeFailure("lecture de l'abonnement", e);
        }
    }

    @Override
    public void cancelSubscriptionNow(String stripeIdSubscription) {
        try {
            Subscription subscription = Subscription.retrieve(stripeIdSubscription);
            if (!"canceled".equals(subscription.getStatus())) {
                subscription.cancel();
            }
        } catch (InvalidRequestException e) {
            if (!"resource_missing".equals(e.getCode())) {
                throw stripeFailure("résiliation de l'abonnement", e);
            }
        } catch (StripeException e) {
            throw stripeFailure("résiliation de l'abonnement", e);
        }
    }

    @Override
    public void deleteCustomer(String stripeIdCustomer) {
        try {
            Customer customer = Customer.retrieve(stripeIdCustomer);
            if (!Boolean.TRUE.equals(customer.getDeleted())) {
                customer.delete();
            }
        } catch (InvalidRequestException e) {
            if (!"resource_missing".equals(e.getCode())) {
                throw stripeFailure("suppression du client Stripe", e);
            }
        } catch (StripeException e) {
            throw stripeFailure("suppression du client Stripe", e);
        }
    }

    private ExternalServiceException stripeFailure(String action, StripeException e) {
        log.error("Stripe : échec de {}", action, e);
        return new ExternalServiceException("Le service de paiement est indisponible, réessayez dans quelques instants.", e);
    }
}
