package com.kitchensync.auth;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Entry point van auth-service (Identity &amp; Household). */
@SpringBootApplication
@EnableScheduling // refresh-token-sweep (spec §4.1.1)
public class AuthServiceApplication {

  public static void main(String[] args) {
    SpringApplication.run(AuthServiceApplication.class, args);
  }
}
