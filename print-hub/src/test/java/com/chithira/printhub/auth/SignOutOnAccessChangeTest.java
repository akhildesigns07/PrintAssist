package com.chithira.printhub.auth;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.test.context.ActiveProfiles;

import java.util.EnumSet;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** A user who is deactivated, loses a role or gets a password reset is signed out of every open browser. */
@SpringBootTest
@ActiveProfiles("test")
class SignOutOnAccessChangeTest {

    @Autowired private UserService userService;
    @Autowired private AppUserRepository users;
    @Autowired private SessionRegistry sessions;

    @Test
    void deactivatingAUserExpiresTheirSessions() {
        AppUser user = newUser(Role.ADMIN);
        String sessionId = loggedIn(user);

        userService.update(user.getId(), "Bob", EnumSet.of(Role.ADMIN), false, -1);

        assertThat(sessions.getSessionInformation(sessionId).isExpired()).isTrue();
    }

    @Test
    void removingARoleExpiresTheirSessionsButRenamingDoesNot() {
        AppUser user = newUser(Role.FRONT_STAFF);
        String sessionId = loggedIn(user);

        userService.update(user.getId(), "New name", EnumSet.of(Role.FRONT_STAFF), true, -1);
        assertThat(sessions.getSessionInformation(sessionId).isExpired()).isFalse();

        userService.update(user.getId(), "New name", EnumSet.of(Role.PRINT_ROOM), true, -1);
        assertThat(sessions.getSessionInformation(sessionId).isExpired()).isTrue();
    }

    @Test
    void passwordResetExpiresTheirSessions() {
        AppUser user = newUser(Role.PRINT_ROOM);
        String sessionId = loggedIn(user);

        userService.resetPassword(user.getId());

        assertThat(sessions.getSessionInformation(sessionId).isExpired()).isTrue();
    }

    private AppUser newUser(Role role) {
        AppUser user = new AppUser();
        user.setUsername("bob-" + UUID.randomUUID().toString().substring(0, 8));
        user.setDisplayName("Bob");
        user.setRoles(EnumSet.of(role));
        user.setPasswordHash("{noop}x");
        return users.save(user);
    }

    /** Registers a browser session for the user, as a real login does. */
    private String loggedIn(AppUser user) {
        String sessionId = UUID.randomUUID().toString();
        sessions.registerNewSession(sessionId, new HubUser(user));
        SessionInformation information = sessions.getSessionInformation(sessionId);
        assertThat(information.isExpired()).isFalse();
        return sessionId;
    }
}
