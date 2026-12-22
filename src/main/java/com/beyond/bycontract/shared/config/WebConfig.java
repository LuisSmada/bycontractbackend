package com.beyond.bycontract.shared.config;

import com.beyond.bycontract.shared.security.SubscriptionWriteGuard;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.web.config.EnableSpringDataWebSupport;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import static org.springframework.data.web.config.EnableSpringDataWebSupport.PageSerializationMode.VIA_DTO;

@Configuration
@EnableSpringDataWebSupport(pageSerializationMode = VIA_DTO)
@RequiredArgsConstructor
public class WebConfig implements WebMvcConfigurer {

	private final SubscriptionWriteGuard subscriptionWriteGuard;

	@Override
	public void addInterceptors(InterceptorRegistry registry) {
		registry.addInterceptor(subscriptionWriteGuard)
				.addPathPatterns("/api/v1/**")
				.excludePathPatterns(
						"/api/v1/auth/**",
						"/api/v1/subscriptions/**", // doit rester accessible pour se (ré)abonner
						"/api/v1/support/**", // un compte impayé ou en lecture seule doit pouvoir contacter le support
						"/api/v1/webhooks/**",
						"/api/v1/users/**", // profil, mot de passe, suppression de compte : toujours possibles
						"/api/v1/notifications/**" // marquer comme lu reste possible en lecture seule
				);
	}
}
