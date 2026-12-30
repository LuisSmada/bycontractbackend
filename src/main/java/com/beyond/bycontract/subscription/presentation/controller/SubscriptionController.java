package com.beyond.bycontract.subscription.presentation.controller;

import com.beyond.bycontract.shared.utils.CustomUserDetails;
import com.beyond.bycontract.subscription.application.dto.FacturationInformationsResponse;
import com.beyond.bycontract.subscription.application.dto.InvoiceResponse;
import com.beyond.bycontract.subscription.application.dto.PlanResponse;
import com.beyond.bycontract.subscription.application.dto.SubscriptionCreatedResponse;
import com.beyond.bycontract.subscription.application.dto.SubscriptionStatusResponse;
import com.beyond.bycontract.subscription.application.service.SubscriptionService;
import com.beyond.bycontract.subscription.presentation.dto.PaymentMethodRequest;
import com.beyond.bycontract.subscription.presentation.dto.SubscribeRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/subscriptions")
@RequiredArgsConstructor
public class SubscriptionController {

    private final SubscriptionService subscriptionService;

    @GetMapping("/plans")
    public ResponseEntity<List<PlanResponse>> getPlans() {
        return ResponseEntity.ok(subscriptionService.getPlans());
    }

    @PostMapping
    public ResponseEntity<SubscriptionCreatedResponse> subscribe(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @Valid @RequestBody SubscribeRequest request
    ) {
        return ResponseEntity.ok(subscriptionService.subscribe(currentUser.getId(), request.priceId(), request.paymentMethodId()));
    }

    @GetMapping("/status")
    public ResponseEntity<SubscriptionStatusResponse> getMySubscriptionStatus(@AuthenticationPrincipal CustomUserDetails currentUser) {
        SubscriptionStatusResponse statusResponse = subscriptionService.getSubscriptionData(currentUser.getId());
        return ResponseEntity.ok(statusResponse);
    }

    @GetMapping("/me/invoices")
    public ResponseEntity<List<InvoiceResponse>> getMyInvoices(@AuthenticationPrincipal CustomUserDetails currentUser) {
        List<InvoiceResponse> invoices = subscriptionService.getUserInvoices(currentUser.getId());
        return ResponseEntity.ok(invoices);
    }

    @PostMapping("/cancel")
    public ResponseEntity<Void> cancelSubscription(
            @AuthenticationPrincipal CustomUserDetails currentUser
    ) {
        subscriptionService.cancelSubscription(currentUser.getId());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/reactivate")
    public ResponseEntity<Void> reactivateSubscription(
            @AuthenticationPrincipal CustomUserDetails currentUser
    ) {
        subscriptionService.reactivateSubscription(currentUser.getId());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/setup-intent")
    public ResponseEntity<Map<String, String>> createSetupIntent(@AuthenticationPrincipal CustomUserDetails currentUser) {
        return ResponseEntity.ok(Map.of("clientSecret", subscriptionService.createSetupIntent(currentUser.getId())));
    }

    @PutMapping("/payment-method")
    public ResponseEntity<SubscriptionStatusResponse> updatePaymentMethod(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @Valid @RequestBody PaymentMethodRequest request
    ) {
        return ResponseEntity.ok(subscriptionService.updatePaymentMethod(currentUser.getId(), request.paymentMethodId()));
    }

    @GetMapping({"/details", "/billing-info"})
    public ResponseEntity<FacturationInformationsResponse> getFacturationInformations(
            @AuthenticationPrincipal CustomUserDetails currentUser
    ) {
        return ResponseEntity.ok(subscriptionService.getFacturationInformations(currentUser.getId()));
    }

    @PutMapping({"/details", "/billing-info"})
    public ResponseEntity<FacturationInformationsResponse> updateFacturationInformations(
            @AuthenticationPrincipal CustomUserDetails currentUser,
            @RequestBody FacturationInformationsResponse dto
    ) {
        return ResponseEntity.ok(subscriptionService.updateFacturationInformations(currentUser.getId(), dto));
    }

}
