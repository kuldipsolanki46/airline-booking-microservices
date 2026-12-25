package com.airline.flightservice.config;

import org.springframework.beans.factory.annotation.Value;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import org.springframework.core.annotation.Order;

import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;

import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;

import org.springframework.security.core.userdetails.User;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;

import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class InternalSecurityConfig {

    @Bean
    @Order(1)
    public SecurityFilterChain internalSecurityFilterChain(

            HttpSecurity http,

            @Value("${app.internal.booking-password}")
            String bookingPassword

    ) throws Exception {

        if (bookingPassword.isBlank()) {

            throw new IllegalArgumentException(
                    "Booking Service password is required"
            );
        }

        BCryptPasswordEncoder encoder =
                new BCryptPasswordEncoder();

        InMemoryUserDetailsManager users =
                new InMemoryUserDetailsManager(

                        User.withUsername("booking-service")
                                .password(
                                        encoder.encode(bookingPassword)
                                )
                                .roles("INTERNAL_BOOKING")
                                .build()
                );

        DaoAuthenticationProvider provider =
                new DaoAuthenticationProvider(users);

        provider.setPasswordEncoder(encoder);

        http
                .securityMatcher("/internal/**")

                .csrf(csrf -> csrf.disable())

                .sessionManagement(session -> session
                        .sessionCreationPolicy(
                                SessionCreationPolicy.STATELESS
                        )
                )

                .authenticationManager(
                        new ProviderManager(provider)
                )

                .authorizeHttpRequests(auth -> auth

                        .anyRequest()
                        .hasRole("INTERNAL_BOOKING")
                )

                .httpBasic(Customizer.withDefaults())

                .formLogin(form -> form.disable())

                .logout(logout -> logout.disable());

        return http.build();
    }
}