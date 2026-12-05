package com.kitchensync.auth.adapter.in;

import com.kitchensync.auth.application.AuthDtos.SetRoleRequest;
import com.kitchensync.auth.application.AuthDtos.UserSummary;
import com.kitchensync.auth.application.AuthUseCases;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Admin-endpoints (globalRole=ADMIN; de gateway checkt de ADMIN-claim). */
@RestController
@RequestMapping("/admin")
@Tag(name = "Admin", description = "Gebruikersbeheer (alleen globalRole=ADMIN)")
@SecurityRequirement(name = "bearerAuth")
public class AdminController {

  private final AuthUseCases useCases;

  public AdminController(AuthUseCases useCases) {
    this.useCases = useCases;
  }

  @GetMapping("/users")
  @Operation(summary = "Alle gebruikers")
  public List<UserSummary> allUsers() {
    return useCases.allUsers();
  }

  @PostMapping("/users/{userId}/role")
  @Operation(summary = "Rol toekennen (USER | ADMIN)")
  public ResponseEntity<UserSummary> setRole(
      @PathVariable UUID userId, @Valid @RequestBody SetRoleRequest request) {
    return ResponseEntity.ok(useCases.setRole(userId, request));
  }
}
