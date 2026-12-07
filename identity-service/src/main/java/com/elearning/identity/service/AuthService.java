package com.elearning.identity.service;

import com.elearning.identity.dto.AuthResponse;
import com.elearning.identity.dto.LoginRequest;
import com.elearning.identity.dto.RegisterRequest;
import com.elearning.identity.entity.RefreshToken;
import com.elearning.identity.entity.Role;
import com.elearning.identity.entity.User;
import com.elearning.identity.repository.RefreshTokenRepository;
import com.elearning.identity.repository.RoleRepository;
import com.elearning.identity.repository.UserRepository;
import com.elearning.identity.security.JwtService;
import io.jsonwebtoken.Claims;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuthService {

    private static final String BLACKLIST_PREFIX = "jwt:blacklist:";

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final StringRedisTemplate redisTemplate;

    @Value("${jwt.refresh-expiration-ms}")
    private long refreshExpirationMs;

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        if (userRepository.existsByEmail(request.email())) {
            throw new IllegalArgumentException("Email already registered: " + request.email());
        }

        String roleName = (request.role() != null && request.role().equalsIgnoreCase("INSTRUCTOR"))
                ? "INSTRUCTOR" : "STUDENT";
        Role role = roleRepository.findByName(roleName)
                .orElseThrow(() -> new IllegalStateException("Role not found: " + roleName));

        User user = User.builder()
                .email(request.email())
                .passwordHash(passwordEncoder.encode(request.password()))
                .fullName(request.fullName())
                .roles(Set.of(role))
                .build();

        user = userRepository.save(user);
        return issueTokens(user);
    }

    @Transactional
    public AuthResponse login(LoginRequest request) {
        User user = userRepository.findByEmail(request.email())
                .orElseThrow(() -> new IllegalArgumentException("Invalid email or password"));

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new IllegalArgumentException("Invalid email or password");
        }
        return issueTokens(user);
    }

    @Transactional
    public AuthResponse refresh(String refreshTokenValue) {
        RefreshToken tokenEntity = refreshTokenRepository.findByToken(refreshTokenValue)
                .orElseThrow(() -> new IllegalArgumentException("Invalid refresh token"));

        if (tokenEntity.isRevoked() || tokenEntity.getExpiresAt().isBefore(LocalDateTime.now())) {
            throw new IllegalArgumentException("Refresh token expired or revoked");
        }

        tokenEntity.setRevoked(true);
        refreshTokenRepository.save(tokenEntity);
        return issueTokens(tokenEntity.getUser());
    }

    public void logout(String bearerToken) {
        if (bearerToken == null || !bearerToken.startsWith("Bearer ")) {
            return;
        }
        String token = bearerToken.substring(7);
        Claims claims = jwtService.parseClaims(token);
        long remainingMs = claims.getExpiration().getTime() - System.currentTimeMillis();
        if (remainingMs > 0) {
            String key = BLACKLIST_PREFIX + (claims.getId() != null ? claims.getId() : token);
            redisTemplate.opsForValue().set(key, "revoked", Duration.ofMillis(remainingMs));
        }
    }

    private AuthResponse issueTokens(User user) {
        String accessToken = jwtService.generateAccessToken(user);
        String refreshTokenValue = UUID.randomUUID().toString();

        RefreshToken refreshToken = RefreshToken.builder()
                .user(user)
                .token(refreshTokenValue)
                .expiresAt(LocalDateTime.now().plusNanos(refreshExpirationMs * 1_000_000L))
                .build();
        refreshTokenRepository.save(refreshToken);

        List<String> roles = user.getRoles().stream().map(Role::getName).toList();
        return new AuthResponse(
                accessToken,
                refreshTokenValue,
                "Bearer",
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                roles
        );
    }
}
