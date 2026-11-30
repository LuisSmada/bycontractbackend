package com.beyond.bycontract.privacy.domain.repository;

import java.util.Map;
import java.util.UUID;

/** Rassemble toutes les données personnelles d'un utilisateur (droit d'accès et à la portabilité, art. 15 et 20 RGPD). */
public interface PersonalDataExporter {

	Map<String, Object> export(UUID idUser);
}
