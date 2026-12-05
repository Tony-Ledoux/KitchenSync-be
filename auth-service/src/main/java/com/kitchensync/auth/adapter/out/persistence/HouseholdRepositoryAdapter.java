package com.kitchensync.auth.adapter.out.persistence;

import com.kitchensync.auth.domain.Household;
import com.kitchensync.auth.domain.HouseholdRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Adapter: implementeert het domein-port {@link HouseholdRepository} op Spring Data. */
@Component
public class HouseholdRepositoryAdapter implements HouseholdRepository {

  private final SpringDataHouseholdJpaRepo jpa;

  public HouseholdRepositoryAdapter(SpringDataHouseholdJpaRepo jpa) {
    this.jpa = jpa;
  }

  @Override
  public Household save(Household household) {
    HouseholdEntity entity =
        new HouseholdEntity(household.id(), household.name(), household.createdByUserId());
    return toDomain(jpa.save(entity));
  }

  @Override
  public Optional<Household> findById(UUID id) {
    return jpa.findById(id).map(HouseholdRepositoryAdapter::toDomain);
  }

  @Override
  public List<Household> findAllByIdIn(List<UUID> ids) {
    return jpa.findAllById(ids).stream().map(HouseholdRepositoryAdapter::toDomain).toList();
  }

  private static Household toDomain(HouseholdEntity entity) {
    return new Household(entity.getId(), entity.getName(), entity.getCreatedByUserId());
  }
}
