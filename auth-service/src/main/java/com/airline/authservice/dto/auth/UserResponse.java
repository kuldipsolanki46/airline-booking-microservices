package com.airline.authservice.dto.auth;

import com.airline.authservice.entity.Role;
import java.time.Instant;

public record UserResponse(
        Long id,
        String name,
        String email,
        Role role,
        Instant createdAt
) {}