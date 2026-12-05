package com.kitchensync.auth.application;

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
import com.kitchensync.auth.application.AuthDtos.MemberResponse;
import com.kitchensync.auth.application.AuthDtos.RefreshRequest;
import com.kitchensync.auth.application.AuthDtos.RegisterRequest;
import com.kitchensync.auth.application.AuthDtos.SetRoleRequest;
import com.kitchensync.auth.application.AuthDtos.UpdateDependentRequest;
import com.kitchensync.auth.application.AuthDtos.UpsertMemberPreferencesRequest;
import com.kitchensync.auth.application.AuthDtos.UserSummary;
import com.kitchensync.auth.domain.Dependent;
import com.kitchensync.auth.domain.DependentRepository;
import com.kitchensync.auth.domain.GlobalRole;
import com.kitchensync.auth.domain.Household;
import com.kitchensync.auth.domain.HouseholdRepository;
import com.kitchensync.auth.domain.Invite;
import com.kitchensync.auth.domain.InviteRepository;
import com.kitchensync.auth.domain.MemberPreferences;
import com.kitchensync.auth.domain.MemberPreferencesRepository;
import com.kitchensync.auth.domain.MemberRole;
import com.kitchensync.auth.domain.Membership;
import com.kitchensync.auth.domain.MembershipRepository;
import com.kitchensync.auth.domain.User;
import com.kitchensync.auth.domain.UserRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Use-cases voor Identity & Household: registratie, login, huishoudens, leden, rollen. */
@Service
public class AuthUseCases {

  private final UserRepository users;
  private final HouseholdRepository households;
  private final MembershipRepository memberships;
  private final InviteRepository invites;
  private final DependentRepository dependents;
  private final MemberPreferencesRepository preferences;
  private final PasswordEncoder passwordEncoder;
  private final JwtTokenIssuer jwtIssuer;
  private final InviteMailer inviteMailer;
  private final RefreshTokens refreshTokens;

  public AuthUseCases(
      UserRepository users,
      HouseholdRepository households,
      MembershipRepository memberships,
      InviteRepository invites,
      DependentRepository dependents,
      MemberPreferencesRepository preferences,
      PasswordEncoder passwordEncoder,
      JwtTokenIssuer jwtIssuer,
      InviteMailer inviteMailer,
      RefreshTokens refreshTokens) {
    this.users = users;
    this.households = households;
    this.memberships = memberships;
    this.invites = invites;
    this.dependents = dependents;
    this.preferences = preferences;
    this.passwordEncoder = passwordEncoder;
    this.jwtIssuer = jwtIssuer;
    this.inviteMailer = inviteMailer;
    this.refreshTokens = refreshTokens;
  }

  // ---------- auth ----------

  @Transactional
  public LoginResponse register(RegisterRequest request) {
    if (users.existsByEmail(request.email())) {
      throw new ApiException("Email al in gebruik", ApiException.Code.EMAIL_TAKEN, 409);
    }
    User user =
        users.save(
            new User(
                UUID.randomUUID(),
                request.email(),
                passwordEncoder.encode(request.password()),
                request.displayName(),
                GlobalRole.USER));
    // Bootstrap: verse user heeft nog geen huishouden maar krijgt wél een token
    // (zonder hh-claim) zodat die zijn eerste huishouden kan aanmaken.
    JwtTokenIssuer.Token token = jwtIssuer.issueWithoutHousehold(user);
    return new LoginResponse(
        token.value(), "Bearer", null, null, null, null, user.globalRole().name());
  }

  /**
   * Login (spec §4.1): credentials → token-tweeluik. Huishouden-selectie: één huishouden → direct
   * inloggen; meerdere + geen {@code householdId} → 409 met de lijst (de client kiest en logt
   * opnieuw); een user zonder huishouden (bv. admin) logt zonder hh-context in.
   */
  @Transactional
  public LoginResponse login(LoginRequest request) {
    User user =
        users
            .findByEmail(request.email())
            .orElseThrow(
                () ->
                    new ApiException(
                        "Ongeldige login", ApiException.Code.INVALID_CREDENTIALS, 401));
    if (!passwordEncoder.matches(request.password(), user.passwordHash())) {
      throw new ApiException("Ongeldige login", ApiException.Code.INVALID_CREDENTIALS, 401);
    }
    List<Membership> mine = memberships.findByUserId(user.id());
    if (mine.isEmpty()) {
      // User zonder huishouden (admin/seed-admin/verse registratie): token zonder hh-claim —
      // de bootstrap-flow laat die gebruiker zijn eerste huishouden aanmaken.
      JwtTokenIssuer.Token token = jwtIssuer.issueWithoutHousehold(user);
      return new LoginResponse(
          token.value(), "Bearer", null, null, null, null, user.globalRole().name());
    }
    Membership membership = selectMembership(mine, request.householdId());
    return issueTokens(user, membership);
  }

  /** Meervoudige huishoudens zonder selectie → 409 + lijst; selectie moet bestaand lid zijn. */
  private Membership selectMembership(List<Membership> mine, UUID requestedHouseholdId) {
    if (requestedHouseholdId == null) {
      if (mine.size() == 1) {
        return mine.get(0);
      }
      List<HouseholdSummary> summaries =
          mine.stream()
              .map(
                  m -> {
                    Household h = households.findById(m.householdId()).orElseThrow();
                    return new HouseholdSummary(h.id(), h.name(), m.role().name());
                  })
              .toList();
      throw new ApiException(
          "Kies een huishouden",
          ApiException.Code.HOUSEHOLD_SELECTION_REQUIRED,
          409,
          java.util.Map.of("households", summaries));
    }
    return mine.stream()
        .filter(m -> m.householdId().equals(requestedHouseholdId))
        .findFirst()
        .orElseThrow(
            () ->
                new ApiException("Geen lid van dit huishouden", ApiException.Code.FORBIDDEN, 403));
  }

  private LoginResponse issueTokens(User user, Membership membership) {
    Household household = households.findById(membership.householdId()).orElseThrow();
    JwtTokenIssuer.Token access = jwtIssuer.issue(user, membership);
    RefreshTokens.Issued refresh = refreshTokens.issue(user, membership, Instant.now());
    long accessTtlSeconds = access.expiresAt().getEpochSecond() - Instant.now().getEpochSecond();
    return new LoginResponse(
        access.value(),
        "Bearer",
        refresh.value(),
        accessTtlSeconds,
        household.id(),
        household.name(),
        membership.role().name());
  }

  /**
   * Refresh (spec §4.1.1): wissel een geldige refresh-token voor een nieuwe access- én
   * refresh-token; de gebruikte token wordt ge revoket (single-use, rotatie).
   */
  @Transactional
  public LoginResponse refresh(RefreshRequest request) {
    Instant now = Instant.now();
    RefreshTokens.Rotation rotation = refreshTokens.rotate(request.refreshToken(), now);
    if (rotation == null) {
      throw new ApiException(
          "Ongeldig of verlopen refresh-token", ApiException.Code.INVALID_REFRESH_TOKEN, 401);
    }
    User user =
        users
            .findById(rotation.userId())
            .orElseThrow(
                () ->
                    new ApiException(
                        "Ongeldig refresh-token", ApiException.Code.INVALID_REFRESH_TOKEN, 401));
    Membership membership =
        memberships
            .findByUserIdAndHouseholdId(rotation.userId(), rotation.householdId())
            .orElseThrow(
                () ->
                    new ApiException(
                        "Lidmaatschap niet meer geldig",
                        ApiException.Code.INVALID_REFRESH_TOKEN,
                        401));
    return issueTokens(user, membership);
  }

  /** Logout (spec §4.1.1): revoket alle refresh-tokens van user + huishouden. */
  @Transactional
  public void logout(RefreshRequest request) {
    refreshTokens.logout(request.refreshToken(), Instant.now());
  }

  @Transactional(readOnly = true)
  public MeResponse me(UUID userId) {
    User user =
        users
            .findById(userId)
            .orElseThrow(
                () -> new ApiException("User niet gevonden", ApiException.Code.NOT_FOUND, 404));
    List<Membership> mine = memberships.findByUserId(userId);
    List<HouseholdSummary> summaries =
        mine.stream()
            .map(
                m -> {
                  Household h = households.findById(m.householdId()).orElseThrow();
                  return new HouseholdSummary(h.id(), h.name(), m.role().name());
                })
            .toList();
    return new MeResponse(
        user.id(), user.email(), user.displayName(), user.globalRole().name(), summaries);
  }

  // ---------- households ----------

  @Transactional
  public HouseholdResponse createHousehold(UUID userId, CreateHouseholdRequest request) {
    User creator =
        users
            .findById(userId)
            .orElseThrow(
                () -> new ApiException("User niet gevonden", ApiException.Code.NOT_FOUND, 404));
    Household household =
        households.save(new Household(UUID.randomUUID(), request.name(), creator.id()));
    memberships.save(
        new Membership(UUID.randomUUID(), creator.id(), household.id(), MemberRole.OWNER));
    return new HouseholdResponse(
        household.id(),
        household.name(),
        household.createdAt().toString(),
        List.of(toMember(creator, MemberRole.OWNER)));
  }

  @Transactional(readOnly = true)
  public List<HouseholdSummary> myHouseholds(UUID userId) {
    return memberships.findByUserId(userId).stream()
        .map(
            m -> {
              Household h = households.findById(m.householdId()).orElseThrow();
              return new HouseholdSummary(h.id(), h.name(), m.role().name());
            })
        .toList();
  }

  @Transactional(readOnly = true)
  public HouseholdResponse household(UUID householdId, UUID requesterId) {
    requireMembership(householdId, requesterId);
    Household household =
        households
            .findById(householdId)
            .orElseThrow(
                () ->
                    new ApiException("Huishouden niet gevonden", ApiException.Code.NOT_FOUND, 404));
    List<MemberResponse> members =
        memberships.findByHouseholdId(householdId).stream()
            .map(
                m -> {
                  User u = users.findById(m.userId()).orElseThrow();
                  return toMember(u, m.role());
                })
            .toList();
    return new HouseholdResponse(
        household.id(), household.name(), household.createdAt().toString(), members);
  }

  // ---------- invites ----------

  @Transactional
  public InviteResponse createInvite(
      UUID householdId, UUID requesterId, CreateInviteRequest request) {
    requireRole(householdId, requesterId, MemberRole.OWNER, MemberRole.MEMBER);
    Invite invite =
        invites.save(
            Invite.issue(
                UUID.randomUUID().toString(),
                householdId,
                request.email(),
                MemberRole.MEMBER,
                requesterId));
    // Fase 5: notification-service stuurt de echte mail + QR; nu logging-stub.
    inviteMailer.send(invite);
    return new InviteResponse(
        invite.token(),
        householdId.toString(),
        invite.email(),
        invite.role().name(),
        invite.expiresAt().toString());
  }

  @Transactional(readOnly = true)
  public List<InviteResponse> listInvites(UUID householdId, UUID requesterId) {
    requireMembership(householdId, requesterId);
    return invites.findPendingByHouseholdId(householdId).stream()
        .map(
            i ->
                new InviteResponse(
                    i.token(),
                    i.householdId().toString(),
                    i.email(),
                    i.role().name(),
                    i.expiresAt().toString()))
        .toList();
  }

  @Transactional
  public void revokeInvite(UUID householdId, UUID requesterId, String token) {
    requireMembership(householdId, requesterId);
    Invite invite =
        invites
            .findByToken(token)
            .orElseThrow(
                () -> new ApiException("Invite niet gevonden", ApiException.Code.NOT_FOUND, 404));
    if (!invite.householdId().equals(householdId)) {
      // Token bestaat maar hoort niet bij dit huishouden — niet lekken (404 i.p.v. 403).
      throw new ApiException("Invite niet gevonden", ApiException.Code.NOT_FOUND, 404);
    }
    invites.save(invite.revoke());
  }

  /**
   * Accepteer een uitnodiging (spec §4.1): bestaande user → MEMBER; onbekend email → registreren +
   * MEMBER. Foutgevallen: onbekend token (404), verlopen of al geaccepteerd/ge revoked (409).
   */
  @Transactional
  public LoginResponse acceptInvite(AcceptInviteRequest request) {
    Invite invite =
        invites
            .findByToken(request.token())
            .orElseThrow(
                () ->
                    new ApiException(
                        "Invite niet gevonden of ongeldig", ApiException.Code.NOT_FOUND, 404));
    if (!invite.isUsableAt(Instant.now())) {
      throw new ApiException(
          "Invite is verlopen of niet meer open", ApiException.Code.INVITE_NOT_USABLE, 409);
    }

    User user =
        users
            .findByEmail(request.email())
            .orElseGet(
                () ->
                    users.save(
                        new User(
                            UUID.randomUUID(),
                            request.email(),
                            passwordEncoder.encode(request.password()),
                            displayNameOrDefault(request),
                            GlobalRole.USER)));

    memberships.save(
        new Membership(UUID.randomUUID(), user.id(), invite.householdId(), invite.role()));
    invites.save(invite.accept());

    Membership membership =
        memberships
            .findByUserIdAndHouseholdId(user.id(), invite.householdId())
            .orElseThrow(
                () ->
                    new ApiException(
                        "Lidmaatschap niet aangemaakt", ApiException.Code.NOT_FOUND, 404));
    return issueTokens(user, membership);
  }

  private static String displayNameOrDefault(AcceptInviteRequest request) {
    return request.displayName() == null || request.displayName().isBlank()
        ? request.email()
        : request.displayName();
  }

  // ---------- dependents (fase 2d) ----------

  @Transactional
  public DependentResponse createDependent(
      UUID householdId, UUID requesterId, CreateDependentRequest request) {
    requireMembership(householdId, requesterId);
    Dependent saved =
        dependents.save(
            new Dependent(
                UUID.randomUUID(),
                householdId,
                request.name(),
                request.birthYear(),
                nullSafe(request.allergens()),
                nullSafe(request.preferences()),
                request.notes(),
                requesterId));
    return toDependentResponse(saved);
  }

  @Transactional(readOnly = true)
  public List<DependentResponse> listDependents(UUID householdId, UUID requesterId) {
    requireMembership(householdId, requesterId);
    return dependents.findByHouseholdId(householdId).stream()
        .map(AuthUseCases::toDependentResponse)
        .toList();
  }

  @Transactional
  public DependentResponse updateDependent(
      UUID householdId, UUID dependentId, UUID requesterId, UpdateDependentRequest request) {
    requireMembership(householdId, requesterId);
    Dependent existing =
        dependents
            .findByIdAndHouseholdId(dependentId, householdId)
            .orElseThrow(
                () ->
                    new ApiException("Dependent niet gevonden", ApiException.Code.NOT_FOUND, 404));
    return toDependentResponse(
        dependents.save(
            existing.updateProfile(
                request.name(),
                request.birthYear(),
                nullSafe(request.allergens()),
                nullSafe(request.preferences()),
                request.notes())));
  }

  @Transactional
  public void deleteDependent(UUID householdId, UUID dependentId, UUID requesterId) {
    requireMembership(householdId, requesterId);
    dependents.deleteByIdAndHouseholdId(dependentId, householdId);
  }

  private static List<String> nullSafe(List<String> values) {
    return values == null ? List.of() : values;
  }

  private static DependentResponse toDependentResponse(Dependent d) {
    return new DependentResponse(
        d.id(),
        d.name(),
        d.birthYear(),
        d.allergens(),
        d.preferences(),
        d.notes(),
        d.managedByUserId());
  }

  // ---------- member-preferences (fase 2e) ----------

  /** GET /api/households/{id}/preferences — eigen profiel; leeg object als er nog geen is. */
  @Transactional(readOnly = true)
  public MemberPreferencesResponse myPreferences(UUID householdId, UUID requesterId) {
    requireMembership(householdId, requesterId);
    return preferences
        .findByUserIdAndHouseholdId(requesterId, householdId)
        .map(
            p ->
                new MemberPreferencesResponse(
                    p.userId(), p.householdId(), p.allergens(), p.preferences(), p.dislikes()))
        .orElseGet(
            () ->
                new MemberPreferencesResponse(
                    requesterId, householdId, List.of(), List.of(), List.of()));
  }

  /** PUT /api/households/{id}/preferences — upsert (aanwezig profiel wordt overschreven). */
  @Transactional
  public MemberPreferencesResponse upsertMyPreferences(
      UUID householdId, UUID requesterId, UpsertMemberPreferencesRequest request) {
    requireMembership(householdId, requesterId);
    MemberPreferences saved =
        preferences.save(
            new MemberPreferences(
                requesterId,
                householdId,
                nullSafe(request.allergens()),
                nullSafe(request.preferences()),
                nullSafe(request.dislikes())));
    return new MemberPreferencesResponse(
        saved.userId(),
        saved.householdId(),
        saved.allergens(),
        saved.preferences(),
        saved.dislikes());
  }

  // ---------- leden ----------

  @Transactional
  public void removeMember(UUID householdId, UUID requesterId, UUID targetUserId) {
    requireRole(householdId, requesterId, MemberRole.OWNER);
    memberships.deleteByUserIdAndHouseholdId(targetUserId, householdId);
    // Spec §4.1.1: bij verwijdering van een lid uit een huishouden worden diens
    // refresh-tokens ge revoked.
    refreshTokens.revokeAll(targetUserId, householdId, Instant.now());
  }

  @Transactional
  public void leaveHousehold(UUID householdId, UUID userId) {
    memberships.deleteByUserIdAndHouseholdId(userId, householdId);
    refreshTokens.revokeAll(userId, householdId, Instant.now());
  }

  // ---------- admin ----------

  @Transactional(readOnly = true)
  public List<UserSummary> allUsers() {
    return users.findAll().stream()
        .map(u -> new UserSummary(u.id(), u.email(), u.displayName(), u.globalRole().name()))
        .toList();
  }

  @Transactional
  public UserSummary setRole(UUID userId, SetRoleRequest request) {
    User user =
        users
            .findById(userId)
            .orElseThrow(
                () -> new ApiException("User niet gevonden", ApiException.Code.NOT_FOUND, 404));
    GlobalRole role = GlobalRole.valueOf(request.role().toUpperCase());
    users.updateGlobalRole(user.id(), role);
    // Spec §4.1.1: een globalRole-wijziging door een admin revoked alle refresh-tokens.
    Instant now = Instant.now();
    for (Membership m : memberships.findByUserId(userId)) {
      refreshTokens.revokeAll(userId, m.householdId(), now);
    }
    return new UserSummary(user.id(), user.email(), user.displayName(), role.name());
  }

  // ---------- helpers ----------

  private void requireMembership(UUID householdId, UUID userId) {
    if (!memberships.existsByUserIdAndHouseholdId(userId, householdId)) {
      throw new ApiException("Geen lid van dit huishouden", ApiException.Code.FORBIDDEN, 403);
    }
  }

  private void requireRole(UUID householdId, UUID userId, MemberRole... roles) {
    Membership m =
        memberships
            .findByUserIdAndHouseholdId(userId, householdId)
            .orElseThrow(
                () ->
                    new ApiException(
                        "Geen lid van dit huishouden", ApiException.Code.FORBIDDEN, 403));
    boolean ok = List.of(roles).contains(m.role());
    if (!ok) {
      throw new ApiException("Onvoldoende rol", ApiException.Code.FORBIDDEN, 403);
    }
  }

  private static MemberResponse toMember(User user, MemberRole role) {
    return new MemberResponse(user.id(), user.displayName(), user.email(), role.name());
  }

  /**
   * Domein-exception met HTTP-status en code (RFC-7807-mapping volgt in adapter.in). {@code data}
   * is optioneel extra probleem-content (bijv. de huishouden-lijst bij
   * HOUSEHOLD_SELECTION_REQUIRED).
   */
  public static class ApiException extends RuntimeException {

    public enum Code {
      EMAIL_TAKEN,
      INVALID_CREDENTIALS,
      NOT_FOUND,
      FORBIDDEN,
      INVITE_NOT_USABLE,
      HOUSEHOLD_SELECTION_REQUIRED,
      INVALID_REFRESH_TOKEN
    }

    private final Code code;
    private final int status;
    private final java.util.Map<String, Object> data;

    public ApiException(String message, Code code, int status) {
      this(message, code, status, java.util.Map.of());
    }

    public ApiException(String message, Code code, int status, java.util.Map<String, Object> data) {
      super(message);
      this.code = code;
      this.status = status;
      this.data = data;
    }

    public Code code() {
      return code;
    }

    public int status() {
      return status;
    }

    public java.util.Map<String, Object> data() {
      return data;
    }
  }
}
