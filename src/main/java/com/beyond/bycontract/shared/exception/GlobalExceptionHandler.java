package com.beyond.bycontract.shared.exception;

import com.beyond.bycontract.company.domain.exception.CompanyNotFoundException;
import com.beyond.bycontract.contract.domain.exception.ContractNotfoundException;
import com.beyond.bycontract.contract.domain.exception.ContractStateException;
import com.beyond.bycontract.media.domain.exception.MediaNotFoundException;
import com.beyond.bycontract.subscription.domain.exception.BillingInfoRequiredException;
import com.beyond.bycontract.subscription.domain.exception.PaymentFailedException;
import com.beyond.bycontract.subscription.domain.exception.PaymentMethodNotOwnedException;
import com.beyond.bycontract.subscription.domain.exception.SubscriptionRequiredException;
import com.beyond.bycontract.template.domain.exception.TemplateNotFoundException;
import com.beyond.bycontract.user.domain.exception.UserAlreadyExistsException;
import com.beyond.bycontract.user.domain.exception.UserNotFoundException;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.persistence.EntityExistsException;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.BindException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.time.LocalDateTime;
import java.util.stream.Collectors;

/**
 * Les erreurs métier ont leur propre statut HTTP. Toute exception non prévue renvoie un 500 générique :
 * son détail est uniquement loggué, jamais exposé au client.
 * Les exceptions Spring MVC (corps illisible, méthode non supportée, upload trop gros...) sont gérées par la classe parente.
 */
@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

	// "code" (stable, lisible par le front) n'est présent que pour les erreurs qui en ont un
	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record ErrorResponse(
			int status,
			String error,
			String message,
			LocalDateTime timestamp,
			String code
	) {
		public ErrorResponse(int status, String error, String message, LocalDateTime timestamp) {
			this(status, error, message, timestamp, null);
		}
	}

	private static ResponseEntity<ErrorResponse> build(HttpStatus status, String error, String message) {
		return build(status, error, message, null);
	}

	private static ResponseEntity<ErrorResponse> build(HttpStatus status, String error, String message, String code) {
		return ResponseEntity.status(status)
				.body(new ErrorResponse(status.value(), error, message, LocalDateTime.now(), code));
	}

	// ***** USER ********

	@ExceptionHandler(UserNotFoundException.class)
	ResponseEntity<GlobalErrorResponse> handleUserNotFound(UserNotFoundException exc) {
		return new ResponseEntity<>(new GlobalErrorResponse(HttpStatus.NOT_FOUND.value(), exc.getMessage()), HttpStatus.NOT_FOUND);
	}

	@ExceptionHandler(UserAlreadyExistsException.class)
	ResponseEntity<GlobalErrorResponse> handleUserAlreadyExists(UserAlreadyExistsException exc) {
		return new ResponseEntity<>(new GlobalErrorResponse(HttpStatus.CONFLICT.value(), exc.getMessage()), HttpStatus.CONFLICT);
	}

	// ***** 404 ********

	@ExceptionHandler({
			ResourceNotFoundException.class,
			ContractNotfoundException.class,
			CompanyNotFoundException.class,
			TemplateNotFoundException.class,
			MediaNotFoundException.class
	})
	ResponseEntity<ErrorResponse> handleNotFound(RuntimeException ex) {
		return build(HttpStatus.NOT_FOUND, "Ressource introuvable", ex.getMessage());
	}

	// ***** 401 / 403 ********

	@ExceptionHandler(AuthenticationException.class)
	ResponseEntity<ErrorResponse> handleAuthentication(AuthenticationException ex) {
		return build(HttpStatus.UNAUTHORIZED, "Authentification refusée", ex.getMessage());
	}

	@ExceptionHandler(AccessDeniedException.class)
	ResponseEntity<ErrorResponse> handleAccessDenied(AccessDeniedException ex) {
		return build(HttpStatus.FORBIDDEN, "Accès refusé", ex.getMessage());
	}

	@ExceptionHandler(PaymentMethodNotOwnedException.class)
	ResponseEntity<ErrorResponse> handlePaymentMethodNotOwned(PaymentMethodNotOwnedException ex) {
		return build(HttpStatus.FORBIDDEN, "Accès refusé", ex.getMessage(), "PAYMENT_METHOD_NOT_OWNED");
	}

	// ***** 403 : compte en lecture seule ********

	@ExceptionHandler(SubscriptionRequiredException.class)
	ResponseEntity<ErrorResponse> handleSubscriptionRequired(SubscriptionRequiredException ex) {
		return build(HttpStatus.FORBIDDEN, "Compte en lecture seule", ex.getMessage(), "SUBSCRIPTION_READ_ONLY");
	}

	// ***** 400 : paiement refusé par la banque (jamais 402, réservé par le front aux comptes en lecture seule) ********

	@ExceptionHandler(PaymentFailedException.class)
	ResponseEntity<ErrorResponse> handlePaymentFailed(PaymentFailedException ex) {
		return build(HttpStatus.BAD_REQUEST, "Paiement refusé", ex.getMessage(), "PAYMENT_FAILED");
	}

	@ExceptionHandler(BillingInfoRequiredException.class)
	ResponseEntity<ErrorResponse> handleBillingInfoRequired(BillingInfoRequiredException ex) {
		return build(HttpStatus.BAD_REQUEST, "Requête invalide", ex.getMessage(), "BILLING_INFO_REQUIRED");
	}

	// ***** 429 : trop de requêtes ********

	@ExceptionHandler(TooManyRequestsException.class)
	ResponseEntity<ErrorResponse> handleTooManyRequests(TooManyRequestsException ex) {
		return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
				.header(HttpHeaders.RETRY_AFTER, String.valueOf(ex.getRetryAfterSeconds()))
				.body(new ErrorResponse(HttpStatus.TOO_MANY_REQUESTS.value(), "Trop de requêtes", ex.getMessage(), LocalDateTime.now(), "RATE_LIMITED"));
	}

	// ***** 409 : conflit avec l'état actuel ********

	@ExceptionHandler({
			ContractStateException.class,
			ConflictException.class,
			IllegalStateException.class,
			EntityExistsException.class
	})
	ResponseEntity<ErrorResponse> handleConflict(RuntimeException ex) {
		return build(HttpStatus.CONFLICT, "Conflit", ex.getMessage());
	}

	@ExceptionHandler(ObjectOptimisticLockingFailureException.class)
	ResponseEntity<ErrorResponse> handleOptimisticLock(ObjectOptimisticLockingFailureException ex) {
		return build(HttpStatus.CONFLICT, "Conflit", "La ressource a été modifiée entre-temps. Rechargez puis réessayez.");
	}

	@ExceptionHandler(DataIntegrityViolationException.class)
	ResponseEntity<ErrorResponse> handleDataIntegrity(DataIntegrityViolationException ex) {
		// Le détail SQL contient les valeurs en conflit (emails, SIRET...) : jamais au-dessus du niveau debug
		log.warn("Violation d'intégrité des données ({})", ex.getMostSpecificCause().getClass().getSimpleName());
		log.debug("Détail de la violation d'intégrité", ex);
		return build(HttpStatus.CONFLICT, "Conflit", "L'opération viole une contrainte de données.");
	}

	// ***** 400 ********

	@ExceptionHandler({IllegalArgumentException.class, ConstraintViolationException.class})
	ResponseEntity<ErrorResponse> handleBadRequest(RuntimeException ex) {
		return build(HttpStatus.BAD_REQUEST, "Requête invalide", ex.getMessage());
	}

	// Validation d'un @ModelAttribute (upload multipart...)
	@ExceptionHandler(BindException.class)
	ResponseEntity<ErrorResponse> handleBind(BindException ex) {
		return build(HttpStatus.BAD_REQUEST, "Requête invalide", describeFieldErrors(ex));
	}

	@Override
	protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
		return ResponseEntity.status(HttpStatus.BAD_REQUEST)
				.body(new ErrorResponse(HttpStatus.BAD_REQUEST.value(), "Requête invalide", describeFieldErrors(ex), LocalDateTime.now()));
	}

	private static String describeFieldErrors(BindException ex) {
		return ex.getBindingResult().getAllErrors().stream()
				.map(error -> error instanceof org.springframework.validation.FieldError fieldError
						? fieldError.getField() + " : " + fieldError.getDefaultMessage()
						: error.getDefaultMessage())
				.collect(Collectors.joining(", "));
	}

	// Exceptions Spring MVC (400/404/405/413/415...) : on garde leur statut avec notre format
	@Override
	protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body, HttpHeaders headers, HttpStatusCode statusCode, WebRequest request) {
		String reason = HttpStatus.valueOf(statusCode.value()).getReasonPhrase();
		String detail = body instanceof ProblemDetail problem && problem.getDetail() != null ? problem.getDetail() : reason;

		return ResponseEntity.status(statusCode)
				.headers(headers)
				.body(new ErrorResponse(statusCode.value(), reason, detail, LocalDateTime.now()));
	}

	// ***** 502 : service tiers (Stripe, SMTP...) ********

	@ExceptionHandler(ExternalServiceException.class)
	ResponseEntity<ErrorResponse> handleExternalService(ExternalServiceException ex) {
		log.error("Échec d'un service externe", ex);
		return build(HttpStatus.BAD_GATEWAY, "Service externe indisponible", ex.getMessage());
	}

	// ***** 500 ********

	@ExceptionHandler(Exception.class)
	ResponseEntity<ErrorResponse> handleGenericException(Exception ex) {
		log.error("Erreur non gérée", ex);
		return build(HttpStatus.INTERNAL_SERVER_ERROR, "Erreur technique", "Une erreur inattendue est survenue sur le serveur.");
	}
}
