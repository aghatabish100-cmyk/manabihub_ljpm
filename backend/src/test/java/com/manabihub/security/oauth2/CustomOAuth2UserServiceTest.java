package com.manabihub.security.oauth2;

import com.manabihub.identity.entity.AppUser;
import com.manabihub.identity.entity.Role;
import com.manabihub.identity.enums.RoleCode;
import com.manabihub.identity.repository.AppUserRepository;
import com.manabihub.identity.repository.RoleRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.user.OAuth2User;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@TestMethodOrder(MethodOrderer.MethodName.class)
@ExtendWith(MockitoExtension.class)
class CustomOAuth2UserServiceTest {

    @Mock
    private AppUserRepository appUserRepository;

    @Mock
    private RoleRepository roleRepository;

    @Spy
    @InjectMocks
    private CustomOAuth2UserService customOAuth2UserService;

    @Mock
    private OAuth2UserRequest mockUserRequest;

    @Mock
    private OAuth2User mockOAuth2User;

    private Role studentRole;
    private AppUser existingUser;

    @BeforeEach
    void setUp() {
        studentRole = new Role();
        studentRole.setCode(RoleCode.STUDENT);

        existingUser = new AppUser();
        existingUser.setEmail("test@gmail.com");
        existingUser.setFullName("Old Name");
        existingUser.setAvatarUrl("old_pic.jpg");
    }

    @Test
    @DisplayName("UTC01 - Should throw OAuth2AuthenticationException when email is null")
    void testLoadUser_UTC01_EmailNull() {
        doReturn(mockOAuth2User).when(customOAuth2UserService).getOAuth2User(mockUserRequest);
        when(mockOAuth2User.getAttribute("email")).thenReturn(null);

        OAuth2AuthenticationException exception = assertThrows(OAuth2AuthenticationException.class, () -> 
                customOAuth2UserService.loadUser(mockUserRequest)
        );

        assertTrue(exception.getError().getErrorCode().contains("Email not found from OAuth2 provider") || 
                   "Email not found from OAuth2 provider".equals(exception.getMessage()));
        verify(appUserRepository, never()).findByEmail(any());
    }

    @Test
    @DisplayName("UTC02 - Should save new user when email not found in DB")
    void testLoadUser_UTC02_NewUser() {
        doReturn(mockOAuth2User).when(customOAuth2UserService).getOAuth2User(mockUserRequest);
        when(mockOAuth2User.getAttribute("email")).thenReturn("newuser@gmail.com");
        when(mockOAuth2User.getAttribute("name")).thenReturn("New User");
        when(mockOAuth2User.getAttribute("picture")).thenReturn("new_pic.jpg");
        when(mockOAuth2User.getAttribute("sub")).thenReturn("google_123");

        when(appUserRepository.findByEmail("newuser@gmail.com")).thenReturn(Optional.empty());
        when(roleRepository.findByCode(RoleCode.STUDENT)).thenReturn(Optional.of(studentRole));
        when(appUserRepository.save(any(AppUser.class))).thenAnswer(invocation -> invocation.getArgument(0));

        OAuth2User result = customOAuth2UserService.loadUser(mockUserRequest);

        assertNotNull(result);
        assertTrue(result instanceof CustomOAuth2User);
        CustomOAuth2User customUser = (CustomOAuth2User) result;
        assertEquals("newuser@gmail.com", customUser.getAppUser().getEmail());

        verify(appUserRepository, times(1)).save(any(AppUser.class));
    }

    @Test
    @DisplayName("UTC03 - Should save and update user when Avatar or Name changed from Google")
    void testLoadUser_UTC03_ExistingUserChanged() {
        doReturn(mockOAuth2User).when(customOAuth2UserService).getOAuth2User(mockUserRequest);
        when(mockOAuth2User.getAttribute("email")).thenReturn("test@gmail.com");
        when(mockOAuth2User.getAttribute("name")).thenReturn("New Name"); // Changed
        when(mockOAuth2User.getAttribute("picture")).thenReturn("new_pic.jpg"); // Changed

        when(appUserRepository.findByEmail("test@gmail.com")).thenReturn(Optional.of(existingUser));
        when(appUserRepository.save(any(AppUser.class))).thenAnswer(invocation -> invocation.getArgument(0));

        OAuth2User result = customOAuth2UserService.loadUser(mockUserRequest);

        assertNotNull(result);
        CustomOAuth2User customUser = (CustomOAuth2User) result;
        assertEquals("New Name", customUser.getAppUser().getFullName());
        assertEquals("new_pic.jpg", customUser.getAppUser().getAvatarUrl());

        verify(appUserRepository, times(1)).save(existingUser);
    }

    @Test
    @DisplayName("UTC04 - Should NOT save when Avatar and Name are exactly the same")
    void testLoadUser_UTC04_ExistingUserNoChange() {
        doReturn(mockOAuth2User).when(customOAuth2UserService).getOAuth2User(mockUserRequest);
        when(mockOAuth2User.getAttribute("email")).thenReturn("test@gmail.com");
        when(mockOAuth2User.getAttribute("name")).thenReturn("Old Name");
        when(mockOAuth2User.getAttribute("picture")).thenReturn("old_pic.jpg");

        when(appUserRepository.findByEmail("test@gmail.com")).thenReturn(Optional.of(existingUser));

        OAuth2User result = customOAuth2UserService.loadUser(mockUserRequest);

        assertNotNull(result);
        verify(appUserRepository, never()).save(any(AppUser.class));
    }

    @Test
    @DisplayName("UTC05 - Should throw IllegalStateException when STUDENT role is missing")
    void testLoadUser_UTC05_RoleNotFound() {
        doReturn(mockOAuth2User).when(customOAuth2UserService).getOAuth2User(mockUserRequest);
        when(mockOAuth2User.getAttribute("email")).thenReturn("newuser@gmail.com");

        when(appUserRepository.findByEmail("newuser@gmail.com")).thenReturn(Optional.empty());
        when(roleRepository.findByCode(RoleCode.STUDENT)).thenReturn(Optional.empty()); // Missing role

        IllegalStateException exception = assertThrows(IllegalStateException.class, () -> 
                customOAuth2UserService.loadUser(mockUserRequest)
        );

        assertEquals("STUDENT role not found in database", exception.getMessage());
        verify(appUserRepository, never()).save(any(AppUser.class));
    }
}
