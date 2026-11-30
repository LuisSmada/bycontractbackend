package com.beyond.bycontract.user.application.service;

import com.beyond.bycontract.privacy.domain.model.PrivacyAuditAction;
import com.beyond.bycontract.privacy.domain.repository.PrivacyAuditLogRepository;
import com.beyond.bycontract.shared.exception.ExternalServiceException;
import com.beyond.bycontract.subscription.application.port.PaymentGateway;
import com.beyond.bycontract.user.domain.event.UserDeletedEvent;
import com.beyond.bycontract.user.domain.model.User;
import com.beyond.bycontract.user.domain.repository.UserDataPurger;
import com.beyond.bycontract.user.domain.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserDeletionTest {

	private static final UUID ID = UUID.randomUUID();

	@Mock
	private UserRepository userRepository;
	@Mock
	private UserDataPurger purger;
	@Mock
	private PaymentGateway paymentGateway;
	@Mock
	private ApplicationEventPublisher eventPublisher;
	@Mock
	private PrivacyAuditLogRepository auditLog;
	@InjectMocks
	private UserService service;

	private User user(String customer, String subscription) {
		return User.builder().id(ID).email("a@b.c").stripeIdCustomer(customer).stripeIdSubscription(subscription).build();
	}

	@Test
	void cancelsTheSubscriptionBeforeDeletingAnyDataThenPublishesTheCleanupEvent() {
		when(userRepository.getUserById(ID)).thenReturn(Optional.of(user("cus_1", "sub_1")));
		UUID contract = UUID.randomUUID();
		when(purger.purge(ID, "a@b.c")).thenReturn(new UserDataPurger.PurgeResult(List.of(contract), List.of("77")));

		service.deleteUserById(ID);

		InOrder order = inOrder(paymentGateway, purger, userRepository);
		order.verify(paymentGateway).cancelSubscriptionNow("sub_1");
		order.verify(purger).purge(ID, "a@b.c");
		order.verify(userRepository).deleteUserById(ID);
		verify(auditLog).record(ID, PrivacyAuditAction.ACCOUNT_DELETED);

		ArgumentCaptor<UserDeletedEvent> event = ArgumentCaptor.forClass(UserDeletedEvent.class);
		verify(eventPublisher).publishEvent(event.capture());
		assertEquals(List.of(contract), event.getValue().contractIds());
		assertEquals(List.of("77"), event.getValue().signatureExternalIds());
		assertEquals("cus_1", event.getValue().stripeIdCustomer());
	}

	@Test
	void keepsTheAccountIntactWhenStripeCannotCancelTheSubscription() {
		when(userRepository.getUserById(ID)).thenReturn(Optional.of(user("cus_1", "sub_1")));
		doThrow(new ExternalServiceException("Stripe indisponible")).when(paymentGateway).cancelSubscriptionNow("sub_1");

		assertThrows(ExternalServiceException.class, () -> service.deleteUserById(ID));

		verifyNoInteractions(purger);
		verify(userRepository, never()).deleteUserById(any());
		verifyNoInteractions(eventPublisher);
	}

	@Test
	void userWithoutSubscriptionIsDeletedWithoutCallingStripeToCancel() {
		when(userRepository.getUserById(ID)).thenReturn(Optional.of(user("cus_1", null)));
		when(purger.purge(ID, "a@b.c")).thenReturn(new UserDataPurger.PurgeResult(List.of(), List.of()));

		service.deleteUserById(ID);

		verify(paymentGateway, never()).cancelSubscriptionNow(any());
		verify(userRepository).deleteUserById(ID);
	}
}
