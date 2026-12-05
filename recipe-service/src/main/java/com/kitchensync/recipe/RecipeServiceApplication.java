package com.kitchensync.recipe;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** Entry point van recipe-service (Recipe). */
@SpringBootApplication
public class RecipeServiceApplication {

  public static void main(String[] args) {
    SpringApplication.run(RecipeServiceApplication.class, args);
  }
}
