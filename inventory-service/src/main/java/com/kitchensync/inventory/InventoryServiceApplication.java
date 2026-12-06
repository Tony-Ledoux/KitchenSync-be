package com.kitchensync.inventory;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Entry point van inventory-service (Food Catalog + Inventory).
 *
 * <p>{@code @EnableScheduling}: expiring-scheduler (slice 3h; dagelijks 06:00-cron, venster 3 dagen
 * — gebruikersbeslissing).
 */
@SpringBootApplication
@EnableScheduling
public class InventoryServiceApplication {

  public static void main(String[] args) {
    SpringApplication.run(InventoryServiceApplication.class, args);
  }
}
