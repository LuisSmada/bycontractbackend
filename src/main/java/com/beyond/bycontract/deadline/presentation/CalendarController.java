package com.beyond.bycontract.deadline.presentation;

import com.beyond.bycontract.deadline.application.dto.CalendarFeedResponse;
import com.beyond.bycontract.deadline.application.service.CalendarService;
import com.beyond.bycontract.shared.exception.ResourceNotFoundException;
import com.beyond.bycontract.shared.utils.CustomUserDetails;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class CalendarController {

	private static final MediaType TEXT_CALENDAR = MediaType.parseMediaType("text/calendar;charset=UTF-8");

	private final CalendarService service;

	// Téléchargement d'un fichier .ics (import ponctuel)
	@GetMapping("/deadlines/calendar.ics")
	public ResponseEntity<String> download(@AuthenticationPrincipal CustomUserDetails currentUser) {
		return ResponseEntity.ok()
				.contentType(TEXT_CALENDAR)
				.cacheControl(CacheControl.noStore())
				.header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
						.filename("bycontract-echeances-" + LocalDate.now() + ".ics").build().toString())
				.body(service.buildCalendar(currentUser.getId()));
	}

	@GetMapping("/users/me/calendar-feed")
	public CalendarFeedResponse feedStatus(@AuthenticationPrincipal CustomUserDetails currentUser) {
		return new CalendarFeedResponse(service.isFeedEnabled(currentUser.getId()), null, null);
	}

	// Crée ou régénère le flux : l'ancienne URL cesse de fonctionner
	@PostMapping("/users/me/calendar-feed")
	@ResponseStatus(HttpStatus.CREATED)
	public CalendarFeedResponse enableFeed(@AuthenticationPrincipal CustomUserDetails currentUser) {
		return service.enableFeed(currentUser.getId());
	}

	@DeleteMapping("/users/me/calendar-feed")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void disableFeed(@AuthenticationPrincipal CustomUserDetails currentUser) {
		service.disableFeed(currentUser.getId());
	}

	// Route publique : l'authentification est le jeton secret contenu dans l'URL
	@GetMapping("/calendar/{token}.ics")
	public ResponseEntity<String> feed(@PathVariable String token) {
		String calendar = service.buildCalendarForToken(token)
				.orElseThrow(() -> new ResourceNotFoundException("Flux de calendrier introuvable"));
		return ResponseEntity.ok()
				.contentType(TEXT_CALENDAR)
				.cacheControl(CacheControl.noStore())
				.header("Referrer-Policy", "no-referrer")
				.body(calendar);
	}
}
