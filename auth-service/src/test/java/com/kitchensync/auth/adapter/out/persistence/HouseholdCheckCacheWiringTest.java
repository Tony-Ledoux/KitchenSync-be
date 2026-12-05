package com.kitchensync.auth.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.kitchensync.auth.domain.GlobalRole;
import com.kitchensync.auth.domain.Household;
import com.kitchensync.auth.domain.HouseholdRepository;
import com.kitchensync.auth.domain.MemberRole;
import com.kitchensync.auth.domain.Membership;
import com.kitchensync.auth.domain.MembershipRepository;
import com.kitchensync.auth.domain.User;
import com.kitchensync.auth.domain.UserRepository;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Fase 2g — wiring-check: de cached adapter is @Primary en dus de MembershipRepository die de
 * use-cases injections krijgen; de cache hotpath werkt tegen de echte DB.
 */
@SpringBootTest
class HouseholdCheckCacheWiringTest {

  @SuppressWarnings("resource")
  static final PostgreSQLContainer<?> POSTGRES =
      new PostgreSQLContainer<>(DockerImageName.parse("postgres:18"));

  static {
    POSTGRES.start();
  }

  @DynamicPropertySource
  static void datasourceProperties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
  }

  @Autowired private MembershipRepository memberships;
  @Autowired private UserRepository users;
  @Autowired private HouseholdRepository households;
  @Autowired private PasswordEncoder passwordEncoder;

  @Test
  void primaryMembershipRepositoryIsTheCachedAdapter() {
    assertThat(memberships).isInstanceOf(CachedHouseholdCheckAdapter.class);
  }

  @Test
  void cachedCheckReturnsTrueForExistingMembership() {
    User user =
        users.save(
            new User(
                UUID.randomUUID(),
                "cache-" + UUID.randomUUID() + "@t.be",
                passwordEncoder.encode("welkom08!"),
                "Cache",
                GlobalRole.USER));
    Household household = households.save(new Household(UUID.randomUUID(), "Cache-HH", user.id()));
    memberships.save(
        new Membership(UUID.randomUUID(), user.id(), household.id(), MemberRole.OWNER));

    assertThat(((CachedHouseholdCheckAdapter) memberships).isMember(user.id(), household.id()))
        .isTrue();
    assertThat(memberships.existsByUserIdAndHouseholdId(user.id(), household.id())).isTrue();
  }

  @Test
  void cachedCheckReturnsFalseForUnknownMembership() {
    assertThat(memberships.existsByUserIdAndHouseholdId(UUID.randomUUID(), UUID.randomUUID()))
        .isFalse();
  }
}
