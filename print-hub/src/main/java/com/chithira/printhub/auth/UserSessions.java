package com.chithira.printhub.auth;

import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;

/**
 * The browsers a staff member is logged in with. Used to sign them out everywhere when their access changes
 * (deactivated, roles changed, password reset), so old rights never stay in an open session.
 */
@Component
public class UserSessions {

    private final SessionRegistry sessionRegistry;

    public UserSessions(SessionRegistry sessionRegistry) { this.sessionRegistry = sessionRegistry; }

    /** Expires every open session of this username; the next request from those browsers goes to the login page. */
    public void signOutEverywhere(String username) {
        sessionRegistry.getAllPrincipals().stream()
                .filter(principal -> principal instanceof UserDetails details && details.getUsername().equalsIgnoreCase(username))
                .flatMap(principal -> sessionRegistry.getAllSessions(principal, false).stream())
                .forEach(SessionInformation::expireNow);
    }
}
