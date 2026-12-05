package com.beyond.bycontract.email.presentation;

import com.beyond.bycontract.email.application.service.UnsubscribeService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;

/**
 * Désinscription depuis le lien d'un e-mail, sans connexion. Le GET affiche seulement une confirmation : c'est le POST qui désinscrit,
 * car les outils de sécurité des messageries ouvrent les liens (un GET qui désinscrirait le ferait à la place de l'utilisateur).
 * Le POST sert aussi à la désinscription en un clic des clients de messagerie (en-tête List-Unsubscribe-Post).
 */
@RestController
@RequestMapping("/api/v1/email/unsubscribe")
@RequiredArgsConstructor
public class UnsubscribeController {

	private final UnsubscribeService service;

	@GetMapping
	public ResponseEntity<String> confirm(@RequestParam(name = "token", required = false) String token) {
		if (service.verify(token).isEmpty()) {
			return page(HttpStatus.BAD_REQUEST, "Lien invalide", "Ce lien de désinscription n'est pas valide. Vous pouvez aussi gérer vos e-mails dans les paramètres de votre compte BYCONTRACT.", "");
		}
		// Un jeton authentique n'est composé que de chiffres hexadécimaux, de tirets et d'un point : il peut être inséré tel quel
		String form = "<form method=\"post\" action=\"" + service.path() + "?token=" + token + "\"><button type=\"submit\">Me désinscrire</button></form>";
		return page(HttpStatus.OK, "Se désinscrire des e-mails BYCONTRACT ?",
				"Vous ne recevrez plus de rappels d'échéance ni de récapitulatif hebdomadaire. Vous pourrez les réactiver dans les paramètres de votre compte.", form);
	}

	@PostMapping
	public ResponseEntity<String> unsubscribe(@RequestParam(name = "token", required = false) String token) {
		if (!service.unsubscribe(token)) {
			return page(HttpStatus.BAD_REQUEST, "Lien invalide", "Ce lien de désinscription n'est pas valide.", "");
		}
		return page(HttpStatus.OK, "Vous êtes désinscrit",
				"Vous ne recevrez plus d'e-mails de rappel ni de récapitulatif. Vous pouvez les réactiver à tout moment dans les paramètres de votre compte BYCONTRACT.", "");
	}

	private static ResponseEntity<String> page(HttpStatus status, String title, String message, String formHtml) {
		String html = "<!DOCTYPE html><html lang=\"fr\"><head><meta charset=\"UTF-8\"><meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">"
				+ "<title>" + title + " - BYCONTRACT</title>"
				+ "<style>body{font-family:-apple-system,Segoe UI,Roboto,Arial,sans-serif;background:#f8fafc;color:#334155;display:flex;justify-content:center;padding:48px 16px}"
				+ "main{background:#fff;border:1px solid #e2e8f0;border-radius:12px;max-width:480px;padding:32px;text-align:center}"
				+ "h1{font-size:20px;color:#0f172a}button{background:#4f46e5;color:#fff;border:0;border-radius:8px;padding:12px 28px;font-size:15px;font-weight:600;cursor:pointer}</style>"
				+ "</head><body><main><h1>" + title + "</h1><p>" + message + "</p>" + formHtml + "</main></body></html>";
		return ResponseEntity.status(status)
				.contentType(new MediaType("text", "html", StandardCharsets.UTF_8))
				.cacheControl(CacheControl.noStore())
				.body(html);
	}
}
