package com.beyond.bycontract.user.infrastructure.repository;

import com.beyond.bycontract.user.domain.repository.UserDataPurger;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public class JpaUserDataPurger implements UserDataPurger {

	@PersistenceContext
	private EntityManager em;

	@Override
	public PurgeResult purge(UUID idUser, String email) {
		List<UUID> contractIds = em.createQuery("SELECT c.id FROM ContractEntity c WHERE c.author.id = :user", UUID.class)
				.setParameter("user", idUser)
				.getResultList();

		List<String> signatureExternalIds = List.of();

		// Échéances (et leur journal de rappels) puis notifications de l'utilisateur
		em.createNativeQuery("DELETE FROM deadline_reminder_log WHERE deadline_id IN (SELECT id FROM deadlines WHERE owner_id = :user)")
				.setParameter("user", idUser).executeUpdate();
		em.createNativeQuery("DELETE FROM deadline_events WHERE deadline_id IN (SELECT id FROM deadlines WHERE owner_id = :user)")
				.setParameter("user", idUser).executeUpdate();
		delete("DELETE FROM DeadlineEntity d WHERE d.ownerId = :user", "user", idUser);
		delete("DELETE FROM NotificationEntity n WHERE n.userId = :user", "user", idUser);
		// Messages au support : supprimés avec le compte (droit à l'effacement)
		delete("DELETE FROM SupportMessageEntity m WHERE m.userId = :user", "user", idUser);
		delete("DELETE FROM LetterEntity l WHERE l.ownerId = :user", "user", idUser);
		delete("DELETE FROM AmendmentEntity a WHERE a.ownerId = :user", "user", idUser);
		if (!contractIds.isEmpty()) {
			signatureExternalIds = em.createQuery("SELECT r.externalId FROM SignatureRequestEntity r WHERE r.idContract IN :ids", String.class)
					.setParameter("ids", contractIds)
					.getResultList();

			delete("DELETE FROM SignatureRequestEntity r WHERE r.idContract IN :ids", "ids", contractIds);
			delete("DELETE FROM ContractContentEntity cc WHERE cc.contract.id IN :ids", "ids", contractIds);
			delete("DELETE FROM ContractEntity c WHERE c.id IN :ids", "ids", contractIds);
		}

		// Nettoyage défensif : d'anciens contrats d'autres utilisateurs pourraient encore référencer un modèle supprimé
		em.createQuery("UPDATE ContractEntity c SET c.template = NULL WHERE c.template.id IN (SELECT t.id FROM TemplateEntity t WHERE t.user.id = :user)")
				.setParameter("user", idUser).executeUpdate();
		delete("DELETE FROM TemplateEntity t WHERE t.user.id = :user", "user", idUser);

		delete("DELETE FROM MainContactCompanyEntity m WHERE m.company.id IN (SELECT co.id FROM CompanyEntity co WHERE co.creator.id = :user)", "user", idUser);
		delete("DELETE FROM CompanyEntity co WHERE co.creator.id = :user", "user", idUser);
		delete("DELETE FROM ParticularStakeholderEntity p WHERE p.creator.id = :user", "user", idUser);
		delete("DELETE FROM PasswordResetTokenEntity t WHERE t.user.id = :user", "user", idUser);
		delete("DELETE FROM PendingRegistrationEntity p WHERE p.email = :email", "email", email);

		// Les suppressions en masse contournent le contexte de persistance : on le vide pour ne pas garder d'entités fantômes
		em.flush();
		em.clear();

		return new PurgeResult(contractIds, signatureExternalIds);
	}

	private void delete(String jpql, String parameter, Object value) {
		em.createQuery(jpql).setParameter(parameter, value).executeUpdate();
	}
}
