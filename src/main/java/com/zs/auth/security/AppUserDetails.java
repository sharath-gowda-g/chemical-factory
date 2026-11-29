package com.zs.auth.security;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.User;

import java.util.Collection;

/**
 * Spring Security user that also carries the account's current token version, so the JWT filter
 * can reject tokens that were revoked (logout, password change, deactivation).
 */
public class AppUserDetails extends User {

    private final int tokenVersion;

    public AppUserDetails(String username, String password, Collection<? extends GrantedAuthority> authorities,
                          int tokenVersion) {
        super(username, password, authorities);
        this.tokenVersion = tokenVersion;
    }

    public int getTokenVersion() {
        return tokenVersion;
    }
}
