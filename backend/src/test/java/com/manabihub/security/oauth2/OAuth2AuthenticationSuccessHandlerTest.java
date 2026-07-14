package com.manabihub.security.oauth2;

import com.manabihub.identity.entity.AppUser;
import com.manabihub.identity.entity.Role;
import com.manabihub.identity.enums.RoleCode;
import com.manabihub.identity.repository.StudentProfileRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Set;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@TestMethodOrder(MethodOrderer.MethodName.class)
@ExtendWith(MockitoExtension.class)
class OAuth2AuthenticationSuccessHandlerTest {

    @Mock
    private JwtEncoder jwtEncoder;

    @Mock
    private StudentProfileRepository studentProfileRepository;

    @InjectMocks
    private OAuth2AuthenticationSuccessHandler successHandler;

    @Mock
    private HttpServletRequest request;

    @Mock
    private HttpServletResponse response;

    @Mock
    private Authentication authentication;

    @Mock
    private CustomOAuth2User customOAuth2User;

    private AppUser appUser;
    private final String ONBOARDING_URL = "http://localhost:5173/onboarding/student";
    private final String SUCCESS_URL = "http://localhost:5173/auth/callback";

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(successHandler, "frontendOnboardingUrl", ONBOARDING_URL);
        ReflectionTestUtils.setField(successHandler, "frontendSuccessUrl", SUCCESS_URL);

        Role role = new Role();
        role.setCode(RoleCode.STUDENT);

        appUser = new AppUser();
        appUser.setId(UUID.randomUUID());
        appUser.setEmail("test@gmail.com");
        appUser.setRoles(Set.of(role));

        // Mock Authentication returning CustomOAuth2User
        when(authentication.getPrincipal()).thenReturn(customOAuth2User);
        when(customOAuth2User.getAppUser()).thenReturn(appUser);

        // Mock JWT Encoder
        Jwt mockJwt = mock(Jwt.class);
        when(mockJwt.getTokenValue()).thenReturn("mocked_jwt_token");
        when(jwtEncoder.encode(any())).thenReturn(mockJwt);
        
        // Mock encodeRedirectURL for DefaultRedirectStrategy
        when(response.encodeRedirectURL(anyString())).thenAnswer(i -> i.getArgument(0));
    }

    @Test
    @DisplayName("UTC01 - Should redirect to success URL when onboarding is completed")
    void testOnAuthenticationSuccess_UTC01_OnboardingCompleted() throws Exception {
        // Precondition: Profile exists
        when(studentProfileRepository.existsByUserId(appUser.getId())).thenReturn(true);

        successHandler.onAuthenticationSuccess(request, response, authentication);

        String expectedUrl = SUCCESS_URL + "?token=mocked_jwt_token";
        verify(response, times(1)).sendRedirect(expectedUrl);
    }

    @Test
    @DisplayName("UTC02 - Should redirect to onboarding URL when onboarding is NOT completed")
    void testOnAuthenticationSuccess_UTC02_OnboardingNotCompleted() throws Exception {
        // Precondition: Profile does not exist
        when(studentProfileRepository.existsByUserId(appUser.getId())).thenReturn(false);

        successHandler.onAuthenticationSuccess(request, response, authentication);

        String expectedUrl = ONBOARDING_URL + "?token=mocked_jwt_token";
        verify(response, times(1)).sendRedirect(expectedUrl);
    }
}
