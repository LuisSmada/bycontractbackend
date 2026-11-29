package com.beyond.bycontract.user.domain.event;

import java.util.List;
import java.util.UUID;

/**
 * Publié dans la transaction de suppression ; les ressources externes (S3, DocuSeal) ne sont nettoyées qu'après son commit.
 */
public record UserDeletedEvent(UUID idUser, List<UUID> contractIds, List<String> signatureExternalIds, String stripeIdCustomer) {}
