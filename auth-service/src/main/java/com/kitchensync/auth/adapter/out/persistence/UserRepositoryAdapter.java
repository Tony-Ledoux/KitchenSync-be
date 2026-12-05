package com.kitchensync.auth.adapter.out.persistence;

import com.kitchensync.auth.domain.GlobalRole;
import com.kitchensync.auth.domain.User;
import com.kitchensync.auth.domain.UserRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Adapter: implementeert het domein-port {@link UserRepository} op Spring Data. */
@Component
public class UserRepositoryAdapter implements UserRepository {

  private final SpringDataUserJpaRepo jpa;

  public UserRepositoryAdapter(SpringDataUserJpaRepo jpa) {
    this.jpa = jpa;
  }

  @Override
  public User save(User user) {
    UserEntity entity =
        new UserEntity(
            user.id(), user.email(), user.passwordHash(), user.displayName(), user.globalRole());
    return toDomain(jpa.save(entity));
  }

  @Override
  public Optional<User> findById(UUID id) {
    return jpa.findById(id).map(UserRepositoryAdapter::toDomain);
  }

  @Override
  public Optional<User> findByEmail(String email) {
    return jpa.findByEmail(email).map(UserRepositoryAdapter::toDomain);
  }

  @Override
  public boolean existsByEmail(String email) {
    return jpa.existsByEmail(email);
  }

  @Override
  public List<User> findAll() {
    return jpa.findAll().stream().map(UserRepositoryAdapter::toDomain).toList();
  }

  @Override
  @Transactional
  public void updateGlobalRole(UUID userId, GlobalRole role) {
    jpa.findById(userId)
        .ifPresent(
            entity -> {
              entity.setGlobalRole(role);
              jpa.save(entity);
            });
  }

  private static User toDomain(UserEntity entity) {
    return new User(
        entity.getId(),
        entity.getEmail(),
        entity.getPasswordHash(),
        entity.getDisplayName(),
        entity.getGlobalRole());
  }
}
