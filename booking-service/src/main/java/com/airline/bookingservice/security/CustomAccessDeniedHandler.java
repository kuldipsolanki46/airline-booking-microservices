package com.airline.bookingservice.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;

@Component
public class CustomAccessDeniedHandler
        implements AccessDeniedHandler {

    @Override
    public void handle(
            HttpServletRequest request,
            HttpServletResponse response,
            AccessDeniedException exception)
            throws IOException {

        response.setStatus(403);
        response.setContentType("application/json");

        response.setCharacterEncoding("UTF-8");
        response.getWriter().write("""
            {
                "status": 403,
                "error": "Forbidden",
                "message": "Insufficient permissions"
            }
            """);
    }
}