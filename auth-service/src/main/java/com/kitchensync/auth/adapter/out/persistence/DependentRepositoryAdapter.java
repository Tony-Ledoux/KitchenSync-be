package com.kitchensync.auth.adapter.out.persistence;

import com.kitchensync.auth.domain.Dependent;
import com.kitchensync.auth.domain.DependentRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Adapter: implementeert het domein-port {@link DependentRepository} op Spring Data.
 * Tenant-isolatie: alle queries filteren op householdId (ArchUnit-regel 4).
 */
@Component
public class DependentRepositoryAdapter implements DependentRepository {

  private final SpringDataDependentJpaRepo jpa;

  public DependentRepositoryAdapter(SpringDataDependentJpaRepo jpa) {
    this.jpa = jpa;
  }

  @Override
  public Dependent save(Dependent dependent) {
    DependentEntity entity =
        new DependentEntity(
            dependent.id(),
            dependent.householdId(),
            dependent.name(),
            dependent.birthYear(),
            dependent.allergens(),
            dependent.preferences(),
            dependent.notes(),
            dependent.managedByUserId());
    return toDomain(jpa.save(entity));
  }

  @Override
  public Optional<Dependent> findByIdAndHouseholdId(UUID id, UUID householdId) {
    return jpa.findByIdAndHouseholdId(id, householdId).map(DependentRepositoryAdapter::toDomain);
  }

  @Override
  public List<Dependent> findByHouseholdId(UUID householdId) {
    return jpa.findByHouseholdId(householdId).stream()
        .map(DependentRepositoryAdapter::toDomain)
        .toList();
  }

  @Override
  @Transactional
  public void deleteByIdAndHouseholdId(UUID id, UUID householdId) {
    jpa.deleteByIdAndHouseholdId(id, householdId);
  }

  private static Dependent toDomain(DependentEntity entity) {
    return new Dependent(
        entity.getId(),
        entity.getHouseholdId(),
        entity.getName(),
        entity.getBirthYear(),
        entity.getAllergens(),
        entity.getPreferences(),
        entity.getNotes(),
        entity.getManagedByUserId());
  }
}
