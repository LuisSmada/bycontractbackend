package com.beyond.bycontract.template.infrastructure.entity;

import com.beyond.bycontract.contract.domain.model.ContractType;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

@Converter
public class ContractTypeConverter implements AttributeConverter<ContractType, String> {

	@Override
	public String convertToDatabaseColumn(ContractType attribute) {
		return attribute == null ? null : attribute.name();
	}

	@Override
	public ContractType convertToEntityAttribute(String dbData) {
		return dbData == null || dbData.isBlank() ? null : ContractType.valueOf(dbData);
	}
}
