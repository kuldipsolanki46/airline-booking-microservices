package com.airline.flightservice.security;

import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.server.ResponseStatusException;

public final class CurrentUser {

    private CurrentUser() {
    }

    public static Long getId(Jwt jwt) {

        if (jwt == null) {
            throw unauthorized();
        }

        Object claim = jwt.getClaims().get("userId");

        if (claim == null) {
            throw unauthorized();
        }

        try {

            long userId = Long.parseLong(
                    claim.toString()
            );

            if (userId <= 0) {
                throw unauthorized();
            }

            return userId;

        } catch (NumberFormatException ex) {

            throw unauthorized();
        }
    }

    private static ResponseStatusException unauthorized() {

        return new ResponseStatusException(
                HttpStatus.UNAUTHORIZED,
                "Invalid authenticated user"
        );
    }
}