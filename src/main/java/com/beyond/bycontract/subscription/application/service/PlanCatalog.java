package com.beyond.bycontract.subscription.application.service;

import com.beyond.bycontract.subscription.application.dto.PlanResponse;
import com.beyond.bycontract.subscription.application.port.PaymentGateway;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Offres d'abonnement proposées. Si STRIPE_PLAN_PRICE_IDS est renseigné, seules ces offres sont proposées ; sinon, toutes les offres
 * mensuelles et annuelles actives de Stripe. Le résultat est gardé quelques minutes pour ne pas appeler Stripe à chaque affichage.
 */
@Service
@Slf4j
public class PlanCatalog {

    private static final Duration CACHE_DURATION = Duration.ofMinutes(5);

    private final PaymentGateway paymentGateway;
    private final Clock clock;
    private final Set<String> configuredIds;

    private List<PlanResponse> cached;
    private Instant cachedAt;

    public PlanCatalog(PaymentGateway paymentGateway, Clock clock, @Value("${stripe.plans.price-ids:}") String configuredPriceIds) {
        this.paymentGateway = paymentGateway;
        this.clock = clock;
        this.configuredIds = Arrays.stream(configuredPriceIds.split(","))
                .map(String::trim)
                .filter(id -> !id.isEmpty())
                .collect(Collectors.toSet());
    }

    public synchronized List<PlanResponse> plans() {
        Instant now = clock.instant();
        if (cached == null || cachedAt.plus(CACHE_DURATION).isBefore(now)) {
            cached = load();
            cachedAt = now;
        }
        return cached;
    }

    public Optional<PlanResponse> find(String priceId) {
        return plans().stream().filter(plan -> plan.priceId().equals(priceId)).findFirst();
    }

    // Un identifiant de produit (prod_...) propose tous les prix actifs de ce produit
    private static boolean matches(PaymentGateway.Plan plan, String configuredId) {
        return plan.priceId().equals(configuredId) || plan.productId().equals(configuredId);
    }

    private List<PlanResponse> load() {
        List<PaymentGateway.Plan> stripePlans = paymentGateway.listPlans();
        configuredIds.stream().filter(id -> stripePlans.stream().noneMatch(plan -> matches(plan, id)))
                .forEach(id -> log.warn("STRIPE_PLAN_PRICE_IDS : « {} » ne correspond à aucune offre mensuelle ou annuelle active (prix récurrent actif, "
                        + "avec un montant fixe, d'un produit actif, dans le même mode test/production que STRIPE_API_SECRETKEY). "
                        + "Attendu : un identifiant de prix price_... ou de produit prod_...", id));
        return stripePlans.stream()
                .filter(plan -> configuredIds.isEmpty() || configuredIds.stream().anyMatch(id -> matches(plan, id)))
                // Mensuel avant annuel, puis du moins cher au plus cher
                .sorted(Comparator.comparing((PaymentGateway.Plan plan) -> "year".equals(plan.interval())).thenComparingLong(PaymentGateway.Plan::unitAmount))
                .map(plan -> new PlanResponse(plan.priceId(), plan.name(), BigDecimal.valueOf(plan.unitAmount(), 2), plan.currency(), plan.interval(),
                        plan.description() == null || plan.description().isBlank() ? null : plan.description()))
                .toList();
    }
}
