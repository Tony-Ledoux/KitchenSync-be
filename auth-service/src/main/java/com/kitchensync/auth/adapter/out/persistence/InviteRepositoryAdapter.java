package com.kitchensync.auth.adapter.out.persistence;

import com.kitchensync.auth.domain.Invite;
import com.kitchensync.auth.domain.InviteRepository;
import com.kitchensync.auth.domain.InviteStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Adapter: implementeert het domein-port {@link InviteRepository} op Spring Data. Tenant-isolatie:
 * alle queries filteren op householdId (ArchUnit-regel 4).
 */
@Component
public class InviteRepositoryAdapter implements InviteRepository {

  private final SpringDataInviteJpaRepo jpa;

  public InviteRepositoryAdapter(SpringDataInviteJpaRepo jpa) {
    this.jpa = jpa;
  }

  @Override
  @Transactional
  public Invite save(Invite invite) {
    InviteEntity entity =
        new InviteEntity(
            invite.token(),
            invite.householdId(),
            invite.email(),
            invite.role(),
            invite.createdBy(),
            invite.status(),
            invite.expiresAt());
    return toDomain(jpa.save(entity));
  }

  @Override
  public Optional<Invite> findByToken(String token) {
    return jpa.findByToken(token).map(InviteRepositoryAdapter::toDomain);
  }

  @Override
  public List<Invite> findPendingByHouseholdId(UUID householdId) {
    return jpa
        .findByHouseholdIdAndStatusAndExpiresAtAfter(
            householdId, InviteStatus.PENDING, Instant.now())
        .stream()
        .map(InviteRepositoryAdapter::toDomain)
        .toList();
  }

  @Override
  public List<Invite> findByHouseholdId(UUID householdId) {
    return jpa.findByHouseholdId(householdId).stream()
        .map(InviteRepositoryAdapter::toDomain)
        .toList();
  }

  private static Invite toDomain(InviteEntity entity) {
    return Invite.restore(
        entity.getToken(),
        entity.getHouseholdId(),
        entity.getEmail(),
        entity.getRole(),
        entity.getCreatedBy(),
        entity.getStatus(),
        entity.getExpiresAt());
  }
}
