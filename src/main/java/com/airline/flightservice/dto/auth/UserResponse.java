package com.airline.flightservice.dto.auth;

import com.airline.flightservice.entity.Role;
import java.time.Instant;

public record UserResponse(
        Long id,
        String name,
        String email,
        Role role,
        Instant createdAt
) {}