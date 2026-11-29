package com.beyond.bycontract.company.domain.repository;

import com.beyond.bycontract.company.domain.model.ParticularStakeholder;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ParticularStakeholderRepository {

    ParticularStakeholder create(ParticularStakeholder particularStakeholder);
    void deleteById(UUID id);
    Optional<ParticularStakeholder> getParticularStakeholderById(UUID id);
    ParticularStakeholder updateById(ParticularStakeholder particularStakeholder);
    List<ParticularStakeholder> getAllParticularStakeholders();
    // Les emails sont uniques par utilisateur, jamais sur toute la base
    boolean existsByEmailForCreator(UUID idCreator, String email);

    boolean existsByEmailForCreatorExcluding(UUID idCreator, String email, UUID excludedId);
    List<ParticularStakeholder> getParticularStakeholdersByIdCreator(UUID idCreator);
    List<ParticularStakeholder> getParticularStakeholdersByIds(Collection<UUID> ids);
}
