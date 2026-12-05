package com.kitchensync.auth.adapter.out.persistence;

import com.kitchensync.auth.domain.InviteStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Spring Data-repository voor InviteEntity. */
public interface SpringDataInviteJpaRepo extends JpaRepository<InviteEntity, String> {

  Optional<InviteEntity> findByToken(String token);

  List<InviteEntity> findByHouseholdId(UUID householdId);

  List<InviteEntity> findByHouseholdIdAndStatusAndExpiresAtAfter(
      UUID householdId, InviteStatus status, Instant moment);
}
