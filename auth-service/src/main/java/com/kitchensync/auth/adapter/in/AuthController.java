package com.kitchensync.auth.adapter.in;

import com.kitchensync.auth.application.AuthDtos.AcceptInviteRequest;
import com.kitchensync.auth.application.AuthDtos.CreateDependentRequest;
import com.kitchensync.auth.application.AuthDtos.CreateHouseholdRequest;
import com.kitchensync.auth.application.AuthDtos.CreateInviteRequest;
import com.kitchensync.auth.application.AuthDtos.DependentResponse;
import com.kitchensync.auth.application.AuthDtos.HouseholdResponse;
import com.kitchensync.auth.application.AuthDtos.HouseholdSummary;
import com.kitchensync.auth.application.AuthDtos.InviteResponse;
import com.kitchensync.auth.application.AuthDtos.LoginRequest;
import com.kitchensync.auth.application.AuthDtos.LoginResponse;
import com.kitchensync.auth.application.AuthDtos.MeResponse;
import com.kitchensync.auth.application.AuthDtos.MemberPreferencesResponse;
import com.kitchensync.auth.application.AuthDtos.RefreshRequest;
import com.kitchensync.auth.application.AuthDtos.RegisterRequest;
import com.kitchensync.auth.application.AuthDtos.UpdateDependentRequest;
import com.kitchensync.auth.application.AuthDtos.UpsertMemberPreferencesRequest;
import com.kitchensync.auth.application.AuthUseCases;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** REST-controllers voor Identity & Household (publieke + USER-routes). */
@RestController
@RequestMapping(produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(
    name = "Auth & Households",
    description = "Registratie, login, huishoudens, uitnodigingen, leden")
public class AuthController {

  private final AuthUseCases useCases;

  public AuthController(AuthUseCases useCases) {
    this.useCases = useCases;
  }

  // ---------- invites ----------

  @GetMapping("/api/households/{id}/invites")
  @Operation(summary = "Openstaande uitnodigingen van dit huishouden")
  @SecurityRequirement(name = "bearerAuth")
  public List<InviteResponse> listInvites(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
    return useCases.listInvites(id, UUID.fromString(jwt.getSubject()));
  }

  @DeleteMapping("/api/households/{id}/invites/{token}")
  @Operation(summary = "Uitnodiging intrekken")
  @SecurityRequirement(name = "bearerAuth")
  public ResponseEntity<Void> revokeInvite(
      @AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable String token) {
    useCases.revokeInvite(id, UUID.fromString(jwt.getSubject()), token);
    return ResponseEntity.noContent().build();
  }

  // ---------- open endpoints (geen JWT — geen identificatie bekend) ----------

  @PostMapping("/invites/accept")
  @Operation(
      summary = "Uitnodiging accepteren (bestaande user of nieuwe registratie)",
      security = {})
  public LoginResponse acceptInvite(@Valid @RequestBody AcceptInviteRequest request) {
    return useCases.acceptInvite(request);
  }

  @PostMapping("/auth/register")
  @Operation(
      summary = "Nieuw account registreren",
      security = {})
  @ApiResponses({
    @ApiResponse(responseCode = "201", description = "Account aangemaakt"),
    @ApiResponse(
        responseCode = "409",
        description = "Email al in gebruik",
        content =
            @Content(
                mediaType = "application/problem+json",
                schema = @Schema(implementation = ProblemDetail.class)))
  })
  public ResponseEntity<ProblemDetail> register(@Valid @RequestBody RegisterRequest request) {
    useCases.register(request);
    return ResponseEntity.status(HttpStatus.CREATED).build();
  }

  @PostMapping("/auth/login")
  @Operation(
      summary = "Inloggen — token-tweeluik + huishouden-selectie (spec §4.1/§4.1.1)",
      security = {})
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Access- + refresh-token (user zonder huishouden: tokens null)"),
    @ApiResponse(
        responseCode = "401",
        description = "Ongeldige credentials",
        content =
            @Content(
                mediaType = "application/problem+json",
                schema = @Schema(implementation = ProblemDetail.class))),
    @ApiResponse(
        responseCode = "409",
        description = "Multi-huishouden zonder selectie — body bevat de huishouden-lijst",
        content =
            @Content(
                mediaType = "application/problem+json",
                schema = @Schema(implementation = ProblemDetail.class)))
  })
  public LoginResponse login(@Valid @RequestBody LoginRequest request) {
    return useCases.login(request);
  }

  @PostMapping("/auth/refresh")
  @Operation(
      summary = "Refresh-token rotatie — nieuwe access- + refresh-token (oude wordt ge revoked)",
      security = {})
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "Nieuw token-tweeluik"),
    @ApiResponse(responseCode = "401", description = "Ongeldig/verlopen/al geroteerd token")
  })
  public LoginResponse refresh(@Valid @RequestBody RefreshRequest request) {
    return useCases.refresh(request);
  }

  @PostMapping("/auth/logout")
  @Operation(
      summary = "Uitloggen — revoket alle refresh-tokens van user+huishouden",
      security = {})
  public ResponseEntity<Void> logout(@Valid @RequestBody RefreshRequest request) {
    useCases.logout(request);
    return ResponseEntity.noContent().build();
  }

  // ---------- JWT endpoints ----------

  @GetMapping("/auth/me")
  @Operation(summary = "Huidige user + huishoudens + rollen")
  @SecurityRequirement(name = "bearerAuth")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "OK"),
    @ApiResponse(responseCode = "401", description = "Geen/ongeldig token")
  })
  public MeResponse me(@AuthenticationPrincipal Jwt jwt) {
    return useCases.me(UUID.fromString(jwt.getSubject()));
  }

  @PostMapping("/api/households")
  @Operation(summary = "Huishouden aanmaken (maker = OWNER)")
  @SecurityRequirement(name = "bearerAuth")
  public ResponseEntity<HouseholdResponse> createHousehold(
      @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreateHouseholdRequest request) {
    HouseholdResponse response =
        useCases.createHousehold(UUID.fromString(jwt.getSubject()), request);
    return ResponseEntity.status(HttpStatus.CREATED).body(response);
  }

  @GetMapping("/api/households")
  @Operation(summary = "Huishoudens waar ik lid van ben")
  @SecurityRequirement(name = "bearerAuth")
  public List<HouseholdSummary> myHouseholds(@AuthenticationPrincipal Jwt jwt) {
    return useCases.myHouseholds(UUID.fromString(jwt.getSubject()));
  }

  @GetMapping("/api/households/{id}")
  @Operation(summary = "Huishouden-details")
  @SecurityRequirement(name = "bearerAuth")
  public HouseholdResponse household(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
    return useCases.household(id, UUID.fromString(jwt.getSubject()));
  }

  @PostMapping("/api/households/{id}/invites")
  @Operation(summary = "Uitnodiging versturen (token, TTL 7d)")
  @SecurityRequirement(name = "bearerAuth")
  public ResponseEntity<InviteResponse> createInvite(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID id,
      @Valid @RequestBody CreateInviteRequest request) {
    InviteResponse response = useCases.createInvite(id, UUID.fromString(jwt.getSubject()), request);
    return ResponseEntity.status(HttpStatus.CREATED).body(response);
  }

  @DeleteMapping("/api/households/{id}/members/{userId}")
  @Operation(summary = "Lid verwijderen (OWNER)")
  @SecurityRequirement(name = "bearerAuth")
  public ResponseEntity<Void> removeMember(
      @AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable UUID userId) {
    useCases.removeMember(id, UUID.fromString(jwt.getSubject()), userId);
    return ResponseEntity.noContent().build();
  }

  @DeleteMapping("/api/households/{id}/members/me")
  @Operation(summary = "Zelf het huishouden verlaten")
  @SecurityRequirement(name = "bearerAuth")
  public ResponseEntity<Void> leave(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
    useCases.leaveHousehold(id, UUID.fromString(jwt.getSubject()));
    return ResponseEntity.noContent().build();
  }

  // ---------- dependents (fase 2d) ----------

  @PostMapping("/api/households/{id}/dependents")
  @Operation(summary = "Kind zonder profiel aanmaken")
  @SecurityRequirement(name = "bearerAuth")
  public ResponseEntity<DependentResponse> createDependent(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID id,
      @Valid @RequestBody CreateDependentRequest request) {
    DependentResponse response =
        useCases.createDependent(id, UUID.fromString(jwt.getSubject()), request);
    return ResponseEntity.status(HttpStatus.CREATED).body(response);
  }

  @GetMapping("/api/households/{id}/dependents")
  @Operation(summary = "Dependents van dit huishouden")
  @SecurityRequirement(name = "bearerAuth")
  public List<DependentResponse> listDependents(
      @AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
    return useCases.listDependents(id, UUID.fromString(jwt.getSubject()));
  }

  @PutMapping("/api/households/{id}/dependents/{dependentId}")
  @Operation(summary = "Dependent-profiel wijzigen")
  @SecurityRequirement(name = "bearerAuth")
  public DependentResponse updateDependent(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID id,
      @PathVariable UUID dependentId,
      @Valid @RequestBody UpdateDependentRequest request) {
    return useCases.updateDependent(id, dependentId, UUID.fromString(jwt.getSubject()), request);
  }

  @DeleteMapping("/api/households/{id}/dependents/{dependentId}")
  @Operation(summary = "Dependent verwijderen")
  @SecurityRequirement(name = "bearerAuth")
  public ResponseEntity<Void> deleteDependent(
      @AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable UUID dependentId) {
    useCases.deleteDependent(id, dependentId, UUID.fromString(jwt.getSubject()));
    return ResponseEntity.noContent().build();
  }

  // ---------- member-preferences (fase 2e) ----------

  @GetMapping("/api/households/{id}/preferences")
  @Operation(summary = "Eigen dieetprofiel (allergenen/preferenties/dislikes)")
  @SecurityRequirement(name = "bearerAuth")
  public MemberPreferencesResponse myPreferences(
      @AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
    return useCases.myPreferences(id, UUID.fromString(jwt.getSubject()));
  }

  @PutMapping("/api/households/{id}/preferences")
  @Operation(summary = "Eigen dieetprofiel aanmaken of overschrijven")
  @SecurityRequirement(name = "bearerAuth")
  public MemberPreferencesResponse upsertMyPreferences(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID id,
      @Valid @RequestBody UpsertMemberPreferencesRequest request) {
    return useCases.upsertMyPreferences(id, UUID.fromString(jwt.getSubject()), request);
  }
}
