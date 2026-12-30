package com.beyond.bycontract.subscription.infrastructure.adapter;

import com.beyond.bycontract.shared.exception.ExternalServiceException;
import com.beyond.bycontract.subscription.application.port.PaymentGateway;
import com.beyond.bycontract.subscription.domain.exception.PaymentFailedException;
import com.beyond.bycontract.subscription.domain.model.BillingInfo;
import com.stripe.exception.CardException;
import com.stripe.exception.InvalidRequestException;
import com.stripe.exception.StripeException;
import com.stripe.model.Customer;
import com.stripe.model.Invoice;
import com.stripe.model.PaymentIntent;
import com.stripe.model.PaymentMethod;
import com.stripe.model.Price;
import com.stripe.model.SetupIntent;
import com.stripe.model.Subscription;
import com.stripe.model.SubscriptionItem;
import com.stripe.param.CustomerCreateParams;
import com.stripe.param.CustomerUpdateParams;
import com.stripe.param.InvoiceListParams;
import com.stripe.param.InvoicePayParams;
import com.stripe.param.PaymentMethodAttachParams;
import com.stripe.param.PriceListParams;
import com.stripe.param.SetupIntentCreateParams;
import com.stripe.param.SubscriptionCreateParams;
import com.stripe.param.SubscriptionUpdateParams;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Component
@Slf4j
public class StripePaymentGatewayAdapter implements PaymentGateway {

    private static final String CARD_REFUSED = "Le paiement a été refusé par la banque. Vérifiez votre carte ou essayez-en une autre.";

    @Override
    public List<Plan> listPlans() {
        try {
            List<Price> prices = Price.list(PriceListParams.builder()
                    .setActive(true)
                    .setType(PriceListParams.Type.RECURRING)
                    .setLimit(100L)
                    .addExpand("data.product")
                    .build()).getData();

            return prices.stream()
                    .filter(price -> price.getUnitAmount() != null && price.getRecurring() != null
                            && ("month".equals(price.getRecurring().getInterval()) || "year".equals(price.getRecurring().getInterval()))
                            && Long.valueOf(1L).equals(price.getRecurring().getIntervalCount())
                            && price.getProductObject() != null && Boolean.TRUE.equals(price.getProductObject().getActive()))
                    .map(price -> new Plan(
                            price.getId(),
                            price.getProductObject().getId(),
                            price.getProductObject().getName(),
                            price.getUnitAmount(),
                            price.getCurrency().toUpperCase(Locale.ROOT),
                            price.getRecurring().getInterval(),
                            price.getProductObject().getDescription()))
                    .toList();
        } catch (StripeException e) {
            throw stripeFailure("lecture des offres", e);
        }
    }

    @Override
    public CardPaymentMethod attachPaymentMethod(String stripeIdCustomer, String paymentMethodId) {
        try {
            PaymentMethod paymentMethod = PaymentMethod.retrieve(paymentMethodId)
                    .attach(PaymentMethodAttachParams.builder().setCustomer(stripeIdCustomer).build());
            return new CardPaymentMethod(paymentMethod.getId(), paymentMethod.getCustomer(), paymentMethod.getCard().getBrand(), paymentMethod.getCard().getLast4());
        } catch (CardException e) {
            log.warn("Carte refusée au rattachement pour le client {} : {}", stripeIdCustomer, e.getMessage());
            throw new PaymentFailedException(CARD_REFUSED, e);
        } catch (StripeException e) {
            throw stripeFailure("rattachement de la carte", e);
        }
    }

    @Override
    public CreatedSubscription createSubscription(UUID idUser, String stripeIdCustomer, String priceId, String paymentMethodId, Instant trialEnd) {
        Subscription subscription = null;
        try {
            SubscriptionCreateParams.Builder params = SubscriptionCreateParams.builder()
                    .setCustomer(stripeIdCustomer)
                    .addItem(SubscriptionCreateParams.Item.builder().setPrice(priceId).build())
                    .setDefaultPaymentMethod(paymentMethodId)
                    // Si le premier paiement n'aboutit pas, l'abonnement reste « incomplete » au lieu d'une erreur : on distingue
                    // ensuite le 3D Secure (à confirmer par le front) du refus de la banque
                    .setPaymentBehavior(SubscriptionCreateParams.PaymentBehavior.ALLOW_INCOMPLETE)
                    // Permet de retrouver l'utilisateur dans les webhooks
                    .putMetadata("idUser", idUser.toString())
                    .addExpand("latest_invoice.confirmation_secret")
                    .addExpand("items.data.price.product");
            if (trialEnd != null) {
                params.setTrialEnd(trialEnd.getEpochSecond());
            }
            subscription = Subscription.create(params.build());

            String clientSecret = null;
            if ("incomplete".equals(subscription.getStatus())) {
                clientSecret = requiredAuthenticationSecret(subscription);
            }

            Long periodEnd = null;
            String planName = null;
            Double planPrice = null;
            if (subscription.getItems() != null && !subscription.getItems().getData().isEmpty()) {
                SubscriptionItem item = subscription.getItems().getData().get(0);
                periodEnd = item.getCurrentPeriodEnd();
                Price price = item.getPrice();
                if (price != null) {
                    planPrice = price.getUnitAmount() == null ? null : price.getUnitAmount() / 100.0;
                    planName = price.getProductObject() == null ? null : price.getProductObject().getName();
                }
            }
            return new CreatedSubscription(subscription.getId(), subscription.getStatus(), periodEnd, planName, planPrice, clientSecret);
        } catch (PaymentFailedException e) {
            cancelQuietly(subscription);
            throw e;
        } catch (CardException e) {
            log.warn("Abonnement refusé pour le client {} : {}", stripeIdCustomer, e.getMessage());
            cancelQuietly(subscription);
            throw new PaymentFailedException(CARD_REFUSED, e);
        } catch (StripeException e) {
            cancelQuietly(subscription);
            throw stripeFailure("création de l'abonnement", e);
        }
    }

    // Abonnement « incomplete » : retourne le client_secret si la banque exige le 3D Secure, lève PaymentFailedException si elle refuse
    private String requiredAuthenticationSecret(Subscription subscription) throws StripeException {
        Invoice invoice = subscription.getLatestInvoiceObject();
        String clientSecret = invoice != null && invoice.getConfirmationSecret() != null ? invoice.getConfirmationSecret().getClientSecret() : null;
        int separator = clientSecret == null ? -1 : clientSecret.indexOf("_secret_");
        if (separator < 0) {
            throw new PaymentFailedException(CARD_REFUSED);
        }

        String paymentIntentStatus = PaymentIntent.retrieve(clientSecret.substring(0, separator)).getStatus();
        return switch (paymentIntentStatus) {
            case "requires_action" -> clientSecret;
            // Paiement en cours de traitement : le webhook activera l'abonnement
            case "processing", "succeeded" -> null;
            default -> throw new PaymentFailedException(CARD_REFUSED);
        };
    }

    private void cancelQuietly(Subscription subscription) {
        if (subscription == null) {
            return;
        }
        try {
            subscription.cancel();
        } catch (StripeException e) {
            log.error("Impossible de résilier l'abonnement incomplet {}", subscription.getId(), e);
        }
    }

    @Override
    public BillingInfo getBillingInfo(String stripeIdCustomer, String fallbackEmail) {
        try {
            Customer customer = Customer.retrieve(stripeIdCustomer);
            com.stripe.model.Address address = customer.getAddress();
            String line2 = address == null ? null : address.getLine2();

            return new BillingInfo(
                    customer.getName() != null ? customer.getName() : "",
                    customer.getEmail() != null ? customer.getEmail() : fallbackEmail,
                    address != null && address.getLine1() != null ? address.getLine1() : "",
                    line2 == null || line2.isBlank() ? null : line2,
                    address != null && address.getCity() != null ? address.getCity() : "",
                    address != null && address.getPostalCode() != null ? address.getPostalCode() : "",
                    address != null && address.getCountry() != null ? address.getCountry() : BillingInfo.DEFAULT_COUNTRY
            );
        } catch (StripeException e) {
            throw stripeFailure("lecture des informations de facturation", e);
        }
    }

    @Override
    public void updateBillingInfo(String stripeIdCustomer, BillingInfo info) {
        try {
            Customer.retrieve(stripeIdCustomer).update(CustomerUpdateParams.builder()
                    .setName(info.name())
                    .setEmail(info.email())
                    .setAddress(CustomerUpdateParams.Address.builder()
                            .setLine1(info.line1())
                            .setLine2(info.line2() != null ? info.line2() : "")
                            .setCity(info.city())
                            .setPostalCode(info.postalCode())
                            .setCountry(info.country())
                            .build())
                    .build());
        } catch (StripeException e) {
            throw stripeFailure("mise à jour des informations de facturation", e);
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
            throw new PaymentFailedException(CARD_REFUSED, e);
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
