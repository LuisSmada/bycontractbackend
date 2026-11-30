package com.beyond.bycontract.contract.application.service;

import com.beyond.bycontract.company.domain.exception.CompanyNotFoundException;
import com.beyond.bycontract.company.domain.model.Company;
import com.beyond.bycontract.company.domain.model.MainContactCompany;
import com.beyond.bycontract.company.domain.model.ParticularStakeholder;
import com.beyond.bycontract.company.domain.repository.CompanyRepository;
import com.beyond.bycontract.company.domain.repository.ParticularStakeholderRepository;
import com.beyond.bycontract.contract.domain.model.Contract;
import com.beyond.bycontract.shared.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Retrouve le cocontractant d'un contrat (entreprise ou particulier) pour les documents générés : lettres, avenants. */
@Component
@RequiredArgsConstructor
public class ContractCounterpartyResolver {

	public record Counterparty(String name, String contact, String address) {}

	private final CompanyRepository companyRepository;
	private final ParticularStakeholderRepository particularStakeholderRepository;

	public Counterparty resolve(Contract contract, String addressOverride) {
		String override = blankToNull(addressOverride);

		if (contract.getIdCompany() != null) {
			Company company = companyRepository.getCompanyById(contract.getIdCompany())
					.orElseThrow(() -> new CompanyNotFoundException(contract.getIdCompany()));
			MainContactCompany contact = company.getMainContactCompany();
			String contactName = contact == null ? null : blankToNull((nullToEmpty(contact.getFirstName()) + " " + nullToEmpty(contact.getLastName())).trim());
			return new Counterparty(company.getName(), contactName, override != null ? override : blankToNull(company.getAddress()));
		}

		ParticularStakeholder particular = particularStakeholderRepository.getParticularStakeholderById(contract.getIdParticularStakeholder())
				.orElseThrow(() -> new ResourceNotFoundException("No particular stakeholder found with id: " + contract.getIdParticularStakeholder()));
		return new Counterparty(particular.getFirstName() + " " + particular.getLastName(), null,
				override != null ? override : blankToNull(particular.getAddress()));
	}

	private static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value;
	}

	private static String nullToEmpty(String value) {
		return value == null ? "" : value;
	}
}
