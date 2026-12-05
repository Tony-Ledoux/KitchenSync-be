package com.kitchensync.auth.adapter.out.persistence;

import com.kitchensync.auth.domain.Membership;
import com.kitchensync.auth.domain.MembershipRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Adapter: implementeert het domein-port {@link MembershipRepository} op Spring Data.
 * Tenant-isolatie: alle queries filteren op householdId (ArchUnit-regel 4).
 *
 * <p>Deze adapter is de delegate van de auth-household-check-cache ({@link
 * CachedHouseholdCheckAdapter}, spec §5.4 laag 3); die is @Primary, dus de use-cases krijgen de
 * cached versie injections.
 */
@Component("springDataMembershipRepository")
public class MembershipRepositoryAdapter implements MembershipRepository {

  private final SpringDataMembershipJpaRepo jpa;

  public MembershipRepositoryAdapter(SpringDataMembershipJpaRepo jpa) {
    this.jpa = jpa;
  }

  @Override
  public Membership save(Membership membership) {
    MembershipEntity entity =
        new MembershipEntity(
            membership.id(), membership.userId(), membership.householdId(), membership.role());
    return toDomain(jpa.save(entity));
  }

  @Override
  public List<Membership> findByHouseholdId(UUID householdId) {
    return jpa.findByHouseholdId(householdId).stream()
        .map(MembershipRepositoryAdapter::toDomain)
        .toList();
  }

  @Override
  public List<Membership> findByUserId(UUID userId) {
    return jpa.findByUserId(userId).stream().map(MembershipRepositoryAdapter::toDomain).toList();
  }

  @Override
  public Optional<Membership> findByUserIdAndHouseholdId(UUID userId, UUID householdId) {
    return jpa.findByUserIdAndHouseholdId(userId, householdId)
        .map(MembershipRepositoryAdapter::toDomain);
  }

  @Override
  public boolean existsByUserIdAndHouseholdId(UUID userId, UUID householdId) {
    return jpa.existsByUserIdAndHouseholdId(userId, householdId);
  }

  @Override
  @Transactional
  public void deleteByUserIdAndHouseholdId(UUID userId, UUID householdId) {
    jpa.deleteByUserIdAndHouseholdId(userId, householdId);
  }

  private static Membership toDomain(MembershipEntity entity) {
    return new Membership(
        entity.getId(), entity.getUserId(), entity.getHouseholdId(), entity.getRole());
  }
}
