package com.kitchensync.auth.application;

import com.kitchensync.auth.application.AuthDtos.CreateHouseholdRequest;
import com.kitchensync.auth.application.AuthDtos.CreateInviteRequest;
import com.kitchensync.auth.application.AuthDtos.HouseholdResponse;
import com.kitchensync.auth.application.AuthDtos.HouseholdSummary;
import com.kitchensync.auth.application.AuthDtos.InviteResponse;
import com.kitchensync.auth.application.AuthDtos.LoginRequest;
import com.kitchensync.auth.application.AuthDtos.LoginResponse;
import com.kitchensync.auth.application.AuthDtos.MeResponse;
import com.kitchensync.auth.application.AuthDtos.MemberResponse;
import com.kitchensync.auth.application.AuthDtos.RegisterRequest;
import com.kitchensync.auth.application.AuthDtos.SetRoleRequest;
import com.kitchensync.auth.application.AuthDtos.UserSummary;
import com.kitchensync.auth.domain.GlobalRole;
import com.kitchensync.auth.domain.Household;
import com.kitchensync.auth.domain.HouseholdRepository;
import com.kitchensync.auth.domain.Invite;
import com.kitchensync.auth.domain.InviteRepository;
import com.kitchensync.auth.domain.MemberRole;
import com.kitchensync.auth.domain.Membership;
import com.kitchensync.auth.domain.MembershipRepository;
import com.kitchensync.auth.domain.User;
import com.kitchensync.auth.domain.UserRepository;
import java.util.Comparator;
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
  private final PasswordEncoder passwordEncoder;
  private final JwtTokenIssuer jwtIssuer;
  private final InviteMailer inviteMailer;

  public AuthUseCases(
      UserRepository users,
      HouseholdRepository households,
      MembershipRepository memberships,
      InviteRepository invites,
      PasswordEncoder passwordEncoder,
      JwtTokenIssuer jwtIssuer,
      InviteMailer inviteMailer) {
    this.users = users;
    this.households = households;
    this.memberships = memberships;
    this.invites = invites;
    this.passwordEncoder = passwordEncoder;
    this.jwtIssuer = jwtIssuer;
    this.inviteMailer = inviteMailer;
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
    return new LoginResponse(null, "Bearer", null, null, user.globalRole().name());
  }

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
      return new LoginResponse(null, "Bearer", null, null, user.globalRole().name());
    }
    Membership first = mine.stream().min(Comparator.comparing(Membership::joinedAt)).orElseThrow();
    Household household = households.findById(first.householdId()).orElseThrow();
    JwtTokenIssuer.Token token = jwtIssuer.issue(user, first);
    return new LoginResponse(
        token.value(), "Bearer", household.id(), household.name(), first.role().name());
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

  // ---------- leden ----------

  @Transactional
  public void removeMember(UUID householdId, UUID requesterId, UUID targetUserId) {
    requireRole(householdId, requesterId, MemberRole.OWNER);
    memberships.deleteByUserIdAndHouseholdId(targetUserId, householdId);
  }

  @Transactional
  public void leaveHousehold(UUID householdId, UUID userId) {
    memberships.deleteByUserIdAndHouseholdId(userId, householdId);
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

  /** Domein-exception met HTTP-status en code (RFC-7807-mapping volgt in adapter.in). */
  public static class ApiException extends RuntimeException {

    public enum Code {
      EMAIL_TAKEN,
      INVALID_CREDENTIALS,
      NOT_FOUND,
      FORBIDDEN
    }

    private final Code code;
    private final int status;

    public ApiException(String message, Code code, int status) {
      super(message);
      this.code = code;
      this.status = status;
    }

    public Code code() {
      return code;
    }

    public int status() {
      return status;
    }
  }
}
