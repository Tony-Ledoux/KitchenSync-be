package com.kitchensync.auth.adapter.out;

import com.kitchensync.auth.domain.GlobalRole;
import com.kitchensync.auth.domain.User;
import com.kitchensync.auth.domain.UserRepository;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Seed-admin: maakt of werkt het admin-account bij bij eerste start (upsert), conform
 * ADMIN_EMAIL/ADMIN_PASSWORD uit .env (spec §3.2).
 */
@Component
public class SeedAdminRunner implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(SeedAdminRunner.class);

  private final UserRepository users;
  private final PasswordEncoder passwordEncoder;
  private final String adminEmail;
  private final String adminPassword;

  public SeedAdminRunner(
      UserRepository users,
      PasswordEncoder passwordEncoder,
      @Value("${auth.admin.email:}") String adminEmail,
      @Value("${auth.admin.password:}") String adminPassword) {
    this.users = users;
    this.passwordEncoder = passwordEncoder;
    this.adminEmail = adminEmail;
    this.adminPassword = adminPassword;
  }

  @Override
  public void run(ApplicationArguments args) {
    if (adminEmail == null
        || adminEmail.isBlank()
        || adminPassword == null
        || adminPassword.isBlank()) {
      log.info("Geen admin-seed geconfigureerd (ADMIN_EMAIL/ADMIN_PASSWORD leeg) — overgeslagen");
      return;
    }
    users
        .findByEmail(adminEmail)
        .ifPresentOrElse(
            existing -> {
              if (existing.globalRole() != GlobalRole.ADMIN) {
                users.updateGlobalRole(existing.id(), GlobalRole.ADMIN);
                log.info("Bestaande user {} bevorderd tot ADMIN", adminEmail);
              }
            },
            () -> {
              users.save(
                  new User(
                      UUID.randomUUID(),
                      adminEmail,
                      passwordEncoder.encode(adminPassword),
                      "Admin",
                      GlobalRole.ADMIN));
              log.info("Seed-admin {} aangemaakt", adminEmail);
            });
  }
}
