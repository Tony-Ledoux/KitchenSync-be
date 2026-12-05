package com.kitchensync.auth.adapter.out.persistence;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import java.util.List;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * Converter: {@code List<String>} ↔ JSON-array in een TEXT-kolom, voor de JSON-achtige velden uit
 * spec §3.2 (allergens/preferences/dislikes). Boot 4 = Jackson 3 (tools.jackson.*).
 */
@Converter
public class JsonListConverter implements AttributeConverter<List<String>, String> {

  private static final ObjectMapper MAPPER = new ObjectMapper();
  private static final TypeReference<List<String>> LIST_TYPE = new TypeReference<>() {};

  @Override
  public String convertToDatabaseColumn(List<String> attribute) {
    try {
      return MAPPER.writeValueAsString(attribute == null ? List.of() : attribute);
    } catch (tools.jackson.core.JacksonException e) {
      throw new IllegalArgumentException("Kan list niet serialiseren naar JSON", e);
    }
  }

  @Override
  public List<String> convertToEntityAttribute(String dbValue) {
    if (dbValue == null || dbValue.isBlank()) {
      return List.of();
    }
    try {
      return MAPPER.readValue(dbValue, LIST_TYPE);
    } catch (tools.jackson.core.JacksonException e) {
      throw new IllegalArgumentException("Kan JSON niet lezen als list", e);
    }
  }
}
