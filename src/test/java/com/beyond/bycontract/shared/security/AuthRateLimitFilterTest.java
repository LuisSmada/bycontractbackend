package com.beyond.bycontract.shared.security;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class AuthRateLimitFilterTest {

	private final AtomicLong now = new AtomicLong(1_000_000);
	private final AuthRateLimitFilter filter = new AuthRateLimitFilter(3, now::get);

	private MockHttpServletResponse call(String method, String uri, String ip) throws Exception {
		MockHttpServletRequest request = new MockHttpServletRequest(method, uri);
		request.setRequestURI(uri);
		request.setRemoteAddr(ip);
		MockHttpServletResponse response = new MockHttpServletResponse();
		filter.doFilter(request, response, mock(FilterChain.class));
		return response;
	}

	@Test
	void blocksAfterTheLimitAndAllowsAgainOnceTheWindowHasPassed() throws Exception {
		for (int i = 0; i < 3; i++) {
			assertEquals(200, call("POST", "/api/v1/auth/login", "1.1.1.1").getStatus());
		}

		MockHttpServletResponse blocked = call("POST", "/api/v1/auth/login", "1.1.1.1");
		assertEquals(429, blocked.getStatus());
		assertNotNull(blocked.getHeader("Retry-After"));
		assertTrue(blocked.getContentAsString().contains("\"status\":429"));

		now.addAndGet(61_000);
		assertEquals(200, call("POST", "/api/v1/auth/login", "1.1.1.1").getStatus());
	}

	@Test
	void limitsAreIndependentPerIpAndPerRoute() throws Exception {
		for (int i = 0; i < 3; i++) {
			call("POST", "/api/v1/auth/login", "1.1.1.1");
		}

		assertEquals(429, call("POST", "/api/v1/auth/login", "1.1.1.1").getStatus());
		assertEquals(200, call("POST", "/api/v1/auth/login", "2.2.2.2").getStatus());
		assertEquals(200, call("POST", "/api/v1/auth/forgot-password", "1.1.1.1").getStatus());
	}

	@Test
	void otherRoutesAndMethodsAreNeverLimited() throws Exception {
		for (int i = 0; i < 20; i++) {
			assertEquals(200, call("GET", "/api/v1/auth/me", "1.1.1.1").getStatus());
			assertEquals(200, call("POST", "/api/v1/contracts", "1.1.1.1").getStatus());
		}
	}

	@Test
	void aLimitOfZeroDisablesTheFilter() throws Exception {
		AuthRateLimitFilter disabled = new AuthRateLimitFilter(0, now::get);
		FilterChain chain = mock(FilterChain.class);
		for (int i = 0; i < 50; i++) {
			MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/auth/login");
			request.setRequestURI("/api/v1/auth/login");
			disabled.doFilter(request, new MockHttpServletResponse(), chain);
		}
		verify(chain, times(50)).doFilter(any(), any());
	}
}
