package com.kitchensync.auth.application;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/** DTO's voor de Identity & Household API (auth-service). */
public final class AuthDtos {

  private AuthDtos() {}

  /** POST /auth/register — open endpoint (geen identificatie bekend). */
  public record RegisterRequest(
      @NotBlank @Email @Schema(example = "jan@kitchensync.be") String email,
      @NotBlank @Size(min = 8) @Schema(example = "welkom08!") String password,
      @NotBlank @Schema(example = "Jan Peeters") String displayName) {}

  /** POST /auth/refresh + /auth/logout — open endpoints; het token zelf is de identificatie. */
  public record RefreshRequest(@NotBlank String refreshToken) {}

  /**
   * POST /auth/login — open endpoint. {@code householdId} is optioneel: vereist bij een user met
   * meerdere huishoudens (anders 409 {@code HOUSEHOLD_SELECTION_REQUIRED} + lijst). Een user zonder
   * huishouden (bv. admin of seed-admin) logt zonder selectie in — die heeft er geen.
   */
  public record LoginRequest(
      @NotBlank @Email String email,
      @NotBlank String password,
      @Schema(description = "Optioneel: huishouden kiezen bij multi-household") UUID householdId) {}

  /**
   * Antwoord op login: tokens + huishouden-context. {@code accessToken} is null voor een user
   * zonder huishouden (admin/seed-admin) — die logt in zonder hh-token; de client kiest dan later
   * een huishouden.
   */
  @Schema(description = "Tokens + huishouden-context na login")
  public record LoginResponse(
      @Schema(description = "RS256 bearer-token (null zonder huishouden)") String accessToken,
      @Schema(description = "Token-type, altijd Bearer") String tokenType,
      @Schema(description = "Refresh-token (null zonder huishouden)") String refreshToken,
      @Schema(description = "Access-token-TTL in seconden (null zonder huishouden)")
          Long expiresInSeconds,
      UUID householdId,
      String householdName,
      String role) {}

  /** GET /auth/me — huidige user + huishoudens + rollen. */
  @Schema(description = "Huidige user met huishoudens en rollen")
  public record MeResponse(
      UUID id,
      String email,
      String displayName,
      @Schema(description = "USER of ADMIN (globalRole)") String globalRole,
      java.util.List<HouseholdSummary> households) {}

  @Schema(description = "Samenvatting van een huishouden waar de user lid van is")
  public record HouseholdSummary(UUID id, String name, String role) {}

  /** POST /api/households — maker wordt OWNER. */
  public record CreateHouseholdRequest(@NotBlank @Size(max = 100) String name) {}

  /** Details van een huishouden. */
  @Schema(description = "Huishouden-details")
  public record HouseholdResponse(
      UUID id, String name, String createdAt, java.util.List<MemberResponse> members) {}

  @Schema(description = "Lid van een huishouden")
  public record MemberResponse(UUID userId, String displayName, String email, String role) {}

  /** POST /api/households/{id}/invites — token, TTL 7d, mail+QR verstuurd. */
  public record CreateInviteRequest(@NotBlank @Email String email) {}

  @Schema(description = "Uitnodiging die verstuurd is")
  public record InviteResponse(
      String token, String householdId, String email, String role, String expiresAt) {}

  /** POST /invites/accept — open endpoint (geen account bekend bij aanname van token). */
  public record AcceptInviteRequest(
      @NotBlank String token,
      @NotBlank @Email String email,
      @NotBlank @Size(min = 8) String password,
      String displayName) {}

  /** Admin: gebruikerslijst. */
  @Schema(description = "Gebruiker (admin-overzicht)")
  public record UserSummary(UUID id, String email, String displayName, String globalRole) {}

  /** Admin: rol toekennen. */
  public record SetRoleRequest(
      @NotBlank @Schema(allowableValues = {"USER", "ADMIN"}) String role) {}

  // ---------- dependents (fase 2d) ----------

  /** POST /api/households/{id}/dependents — kind zonder profiel aanmaken. */
  public record CreateDependentRequest(
      @NotBlank @Size(max = 100) String name,
      @Min(1900) Integer birthYear,
      List<@NotBlank String> allergens,
      List<@NotBlank String> preferences,
      @Size(max = 1000) String notes) {}

  /** PUT /api/households/{id}/dependents/{dependentId} — profiel wijzigen. */
  public record UpdateDependentRequest(
      @NotBlank @Size(max = 100) String name,
      @Min(1900) Integer birthYear,
      List<@NotBlank String> allergens,
      List<@NotBlank String> preferences,
      @Size(max = 1000) String notes) {}

  @Schema(description = "Kind zonder account (beheerd door leden)")
  public record DependentResponse(
      UUID id,
      String name,
      Integer birthYear,
      List<String> allergens,
      List<String> preferences,
      String notes,
      UUID managedByUserId) {}

  // ---------- member-preferences (fase 2e) ----------

  /** PUT /api/households/{id}/preferences — eigen profiel upserten. */
  public record UpsertMemberPreferencesRequest(
      List<@NotBlank String> allergens,
      List<@NotBlank String> preferences,
      List<@NotBlank String> dislikes) {}

  @Schema(description = "Eigen dieetprofiel van een lid binnen het huishouden")
  public record MemberPreferencesResponse(
      UUID userId,
      UUID householdId,
      List<String> allergens,
      List<String> preferences,
      List<String> dislikes) {}
}
