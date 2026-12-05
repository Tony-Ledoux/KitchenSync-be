package com.kitchensync.auth.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Port voor user-persistentie. Implementatie in adapter.out.persistence. */
public interface UserRepository {

  User save(User user);

  Optional<User> findById(UUID id);

  Optional<User> findByEmail(String email);

  boolean existsByEmail(String email);

  List<User> findAll();

  /** Alleen voor admin-roltoekenning. */
  void updateGlobalRole(UUID userId, GlobalRole role);
}
