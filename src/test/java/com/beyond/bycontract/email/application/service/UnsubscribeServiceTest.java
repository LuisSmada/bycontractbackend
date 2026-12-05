package com.beyond.bycontract.email.application.service;

import com.beyond.bycontract.user.domain.model.User;
import com.beyond.bycontract.user.domain.repository.UserRepository;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class UnsubscribeServiceTest {

	private final UserRepository users = mock(UserRepository.class);
	private final UnsubscribeService service = new UnsubscribeService("secret-key", "https://api.example.com/", users);

	@Test
	void theUrlPointsToTheApiAndCarriesAVerifiableToken() {
		UUID id = UUID.randomUUID();
		String url = service.urlFor(id);

		assertTrue(url.startsWith("https://api.example.com/api/v1/email/unsubscribe?token=" + id + "."), url);
		assertEquals(Optional.of(id), service.verify(url.substring(url.indexOf("token=") + 6)));
	}

	@Test
	void forgedTamperedOrMalformedTokensAreRejected() {
		UUID id = UUID.randomUUID();
		String token = service.token(id);
		String signature = token.substring(token.indexOf('.') + 1);
		char last = signature.charAt(signature.length() - 1);
		String tamperedSignature = signature.substring(0, signature.length() - 1) + (last == 'a' ? 'b' : 'a');

		assertTrue(service.verify(UUID.randomUUID() + "." + signature).isEmpty());
		assertTrue(service.verify(id + "." + tamperedSignature).isEmpty());
		assertTrue(service.verify(id + ".").isEmpty());
		assertTrue(service.verify(".abc").isEmpty());
		assertTrue(service.verify("no-separator").isEmpty());
		assertTrue(service.verify(null).isEmpty());
		assertTrue(new UnsubscribeService("another-secret", "https://api.example.com", users).verify(token).isEmpty());
	}

	@Test
	void unsubscribingSwitchesOffEmailsAndAnInvalidTokenChangesNothing() {
		UUID id = UUID.randomUUID();
		User user = User.create("Ada", "Lovelace", "ada@test.com", "hash");
		when(users.getUserById(id)).thenReturn(Optional.of(user));
		assertTrue(user.wantsEmailNotifications());

		assertTrue(service.unsubscribe(service.token(id)));

		assertFalse(user.wantsEmailNotifications());
		verify(users).updateUser(user);
	}

	@Test
	void anInvalidTokenNeverTouchesTheUsers() {
		assertFalse(service.unsubscribe("garbage"));
		assertFalse(service.unsubscribe(null));

		verifyNoInteractions(users);
	}

	@Test
	void anAccountThatNoLongerExistsIsNotAnError() {
		UUID id = UUID.randomUUID();
		when(users.getUserById(id)).thenReturn(Optional.empty());

		assertTrue(service.unsubscribe(service.token(id)));
		verify(users, never()).updateUser(any());
	}
}
