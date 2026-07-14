package com.manabihub.identity.service.impl;

import com.manabihub.audit.entity.AuditLog;
import com.manabihub.audit.repository.AuditLogRepository;
import com.manabihub.common.exception.BusinessException;
import com.manabihub.identity.dto.request.LoginRequest;
import com.manabihub.identity.dto.response.LoginResponse;
import com.manabihub.identity.entity.InternalAdminAccount;
import com.manabihub.identity.entity.Role;
import com.manabihub.identity.enums.AccountStatus;
import com.manabihub.identity.enums.RoleCode;
import com.manabihub.identity.repository.InternalAdminAccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@TestMethodOrder(MethodOrderer.MethodName.class)
@ExtendWith(MockitoExtension.class)
class AdminAuthServiceImplTest {

    @Mock
    private InternalAdminAccountRepository adminAccountRepository;

    @Mock
    private AuditLogRepository auditLogRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtEncoder jwtEncoder;

    @InjectMocks
    private AdminAuthServiceImpl adminAuthService;

    private InternalAdminAccount activeAccount;
    private InternalAdminAccount disabledAccount;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        ReflectionTestUtils.setField(adminAuthService, "jwtExpirationMinutes", 1440L);
        ReflectionTestUtils.setField(adminAuthService, "maxFailedAttempts", 5);
        ReflectionTestUtils.setField(adminAuthService, "lockoutDurationMinutes", 30L);

        // Clear in-memory maps before each test to prevent test pollution
        Map<String, Integer> failedAttempts = (Map<String, Integer>) ReflectionTestUtils.getField(adminAuthService, "failedAttempts");
        Map<String, Instant> lockedAccounts = (Map<String, Instant>) ReflectionTestUtils.getField(adminAuthService, "lockedAccounts");
        if (failedAttempts != null) failedAttempts.clear();
        if (lockedAccounts != null) lockedAccounts.clear();

        Role adminRole = new Role();
        adminRole.setCode(RoleCode.SYSTEM_ADMIN);

        activeAccount = new InternalAdminAccount();
        activeAccount.setId(UUID.randomUUID());
        activeAccount.setEmail("valid_email@domain.com");
        activeAccount.setPasswordHash("hashed_password");
        activeAccount.setAccountStatus(AccountStatus.ACTIVE);
        activeAccount.setRole(adminRole);

        disabledAccount = new InternalAdminAccount();
        disabledAccount.setId(UUID.randomUUID());
        disabledAccount.setEmail("valid_email@domain.com");
        disabledAccount.setPasswordHash("hashed_password");
        disabledAccount.setAccountStatus(AccountStatus.LOCKED);
        disabledAccount.setRole(adminRole);
    }

    @Test
    @DisplayName("UTC01 - Should throw MSG_AUTH_008 when account is locked in memory")
    @SuppressWarnings("unchecked")
    void testLogin_UTC01_AccountLocked() {
        Map<String, Instant> lockedAccounts = (Map<String, Instant>) ReflectionTestUtils.getField(adminAuthService, "lockedAccounts");
        if (lockedAccounts != null) {
            lockedAccounts.put("locked_email@domain.com", Instant.now().plusSeconds(3600));
        }

        LoginRequest request = new LoginRequest();
        request.setEmail("locked_email@domain.com");
        request.setPassword("any_pass");

        BusinessException exception = assertThrows(BusinessException.class, () -> 
                adminAuthService.login(request, "127.0.0.1", "Mozilla/5.0")
        );

        assertEquals("MSG-AUTH-008", exception.getMessageCode());
        verify(adminAccountRepository, never()).findByEmail(any());
    }

    @Test
    @DisplayName("UTC02 - Should throw MSG_AUTH_007 when email is not found")
    void testLogin_UTC02_EmailNotFound() {
        when(adminAccountRepository.findByEmail("not_found@domain.com")).thenReturn(Optional.empty());

        LoginRequest request = new LoginRequest();
        request.setEmail("not_found@domain.com");
        request.setPassword("any_pass");

        BusinessException exception = assertThrows(BusinessException.class, () -> 
                adminAuthService.login(request, "127.0.0.1", "Mozilla/5.0")
        );

        assertEquals("MSG-AUTH-007", exception.getMessageCode());
        verify(passwordEncoder, never()).matches(any(), any());
    }

    @Test
    @DisplayName("UTC03 - Should throw MSG_AUTH_007 and log DISABLED_ACCOUNT when status is not ACTIVE")
    void testLogin_UTC03_AccountNotActive() {
        when(adminAccountRepository.findByEmail("valid_email@domain.com")).thenReturn(Optional.of(disabledAccount));

        LoginRequest request = new LoginRequest();
        request.setEmail("valid_email@domain.com");
        request.setPassword("correct_pass");

        BusinessException exception = assertThrows(BusinessException.class, () -> 
                adminAuthService.login(request, "127.0.0.1", "Mozilla/5.0")
        );

        assertEquals("MSG-AUTH-007", exception.getMessageCode());
        verify(auditLogRepository, times(1)).save(argThat((AuditLog log) -> "DISABLED_ACCOUNT".equals(log.getTargetType())));
    }

    @Test
    @DisplayName("UTC04 - Should throw MSG_AUTH_007 and log INVALID_PASSWORD when password doesn't match")
    void testLogin_UTC04_WrongPassword() {
        when(adminAccountRepository.findByEmail("valid_email@domain.com")).thenReturn(Optional.of(activeAccount));
        when(passwordEncoder.matches("wrong_pass", "hashed_password")).thenReturn(false);

        LoginRequest request = new LoginRequest();
        request.setEmail("valid_email@domain.com");
        request.setPassword("wrong_pass");

        BusinessException exception = assertThrows(BusinessException.class, () -> 
                adminAuthService.login(request, "127.0.0.1", "Mozilla/5.0")
        );

        assertEquals("MSG-AUTH-007", exception.getMessageCode());
        verify(auditLogRepository, times(1)).save(argThat((AuditLog log) -> "INVALID_PASSWORD".equals(log.getTargetType())));
    }

    @Test
    @DisplayName("UTC05 - Should return LoginResponse and log LOGIN_SUCCESS on successful login")
    void testLogin_UTC05_Success() {
        when(adminAccountRepository.findByEmail("valid_email@domain.com")).thenReturn(Optional.of(activeAccount));
        when(passwordEncoder.matches("correct_pass", "hashed_password")).thenReturn(true);
        when(adminAccountRepository.save(any())).thenReturn(activeAccount);
        
        Jwt mockJwt = mock(Jwt.class);
        when(mockJwt.getTokenValue()).thenReturn("mock.jwt.token");
        when(jwtEncoder.encode(any())).thenReturn(mockJwt);

        LoginRequest request = new LoginRequest();
        request.setEmail("valid_email@domain.com");
        request.setPassword("correct_pass");

        LoginResponse response = adminAuthService.login(request, "127.0.0.1", "Mozilla/5.0");

        assertNotNull(response);
        assertEquals("mock.jwt.token", response.getToken());
        verify(auditLogRepository, times(1)).save(argThat((AuditLog log) -> "LOGIN_SUCCESS".equals(log.getAction())));
    }

    @Test
    @DisplayName("UTC06 - Should throw NullPointerException when email is null")
    void testLogin_UTC06_EmailNull() {
        LoginRequest request = new LoginRequest();
        request.setEmail(null);
        request.setPassword("any_pass");

        assertThrows(NullPointerException.class, () -> 
                adminAuthService.login(request, "127.0.0.1", "Mozilla/5.0")
        );
        verify(adminAccountRepository, never()).findByEmail(any());
    }

    @Test
    @DisplayName("UTC07 - Should throw IllegalArgumentException when password is null")
    void testLogin_UTC07_PasswordNull() {
        when(adminAccountRepository.findByEmail("valid_email@domain.com")).thenReturn(Optional.of(activeAccount));
        when(passwordEncoder.matches(null, "hashed_password")).thenThrow(new IllegalArgumentException("rawPassword cannot be null"));

        LoginRequest request = new LoginRequest();
        request.setEmail("valid_email@domain.com");
        request.setPassword(null);

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, () -> 
                adminAuthService.login(request, "127.0.0.1", "Mozilla/5.0")
        );

        assertEquals("rawPassword cannot be null", exception.getMessage());
    }
}
