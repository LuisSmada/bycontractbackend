package com.beyond.bycontract.company.domain.repository;

import com.beyond.bycontract.company.domain.model.Company;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CompanyRepository {

	Company create(Company company);

	List<Company> getAllCompanies();

	// Le SIRET n'est unique que parmi les entreprises d'un même utilisateur
	boolean existsBySiretForCreator(UUID idCreator, String siret);

	boolean existsBySiretForCreatorExcluding(UUID idCreator, String siret, UUID excludedId);

	void deleteById(UUID id);

	Optional<Company> getCompanyById(UUID id);

	List<Company> getCompaniesByIds(Collection<UUID> ids);

	List<Company> getCompaniesByIdCreator(UUID userId);

	Company updateCompanyById(Company company);
}
