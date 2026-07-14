package com.manabihub.identity.service.impl;

import com.manabihub.common.constants.MessageCodes;
import com.manabihub.common.exception.BusinessException;
import com.manabihub.identity.dto.request.UpdateStudentProfileRequest;
import com.manabihub.identity.dto.response.StudentProfileResponse;
import com.manabihub.identity.entity.AppUser;
import com.manabihub.identity.entity.StudentProfile;
import com.manabihub.identity.mapper.StudentProfileMapper;
import com.manabihub.identity.repository.AppUserRepository;
import com.manabihub.identity.repository.StudentProfileRepository;
import com.manabihub.identity.service.CurrentUserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@TestMethodOrder(MethodOrderer.MethodName.class)
@ExtendWith(MockitoExtension.class)
class StudentProfileServiceImplTest {

    @Mock
    private AppUserRepository appUserRepository;

    @Mock
    private StudentProfileRepository studentProfileRepository;

    @Mock
    private StudentProfileMapper studentProfileMapper;

    @Mock
    private CurrentUserService currentUserService;

    @InjectMocks
    private StudentProfileServiceImpl studentProfileService;

    private UUID userId;
    private AppUser appUser;
    private StudentProfile studentProfile;
    private UpdateStudentProfileRequest request;
    private StudentProfileResponse response;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
        
        appUser = new AppUser();
        appUser.setId(userId);
        
        studentProfile = new StudentProfile();
        studentProfile.setId(UUID.randomUUID());
        
        request = new UpdateStudentProfileRequest();
        
        response = new StudentProfileResponse();
    }

    @Test
    @DisplayName("UTC01 - Should throw BusinessException when User not found")
    void testUpdateMyProfile_UTC01_UserNotFound() {
        when(currentUserService.getCurrentUserId()).thenReturn(userId);
        when(appUserRepository.findById(userId)).thenReturn(Optional.empty());

        BusinessException exception = assertThrows(BusinessException.class, () -> 
                studentProfileService.updateMyProfile(request)
        );

        assertEquals(MessageCodes.COMMON_NOT_FOUND, exception.getMessageCode());
        assertEquals(HttpStatus.NOT_FOUND, exception.getHttpStatus());
        
        verify(studentProfileRepository, never()).findByUser_Id(any());
        verify(appUserRepository, never()).save(any());
    }

    @Test
    @DisplayName("UTC02 - Should throw BusinessException when Student profile not found")
    void testUpdateMyProfile_UTC02_ProfileNotFound() {
        when(currentUserService.getCurrentUserId()).thenReturn(userId);
        when(appUserRepository.findById(userId)).thenReturn(Optional.of(appUser));
        when(studentProfileRepository.findByUser_Id(userId)).thenReturn(Optional.empty());

        BusinessException exception = assertThrows(BusinessException.class, () -> 
                studentProfileService.updateMyProfile(request)
        );

        assertEquals(MessageCodes.COMMON_NOT_FOUND, exception.getMessageCode());
        assertEquals(HttpStatus.NOT_FOUND, exception.getHttpStatus());
        
        verify(appUserRepository, never()).save(any());
        verify(studentProfileRepository, never()).save(any());
    }

    @Test
    @DisplayName("UTC03 - Should throw BusinessException when DB save throws Exception")
    void testUpdateMyProfile_UTC03_SaveFailed() {
        when(currentUserService.getCurrentUserId()).thenReturn(userId);
        when(appUserRepository.findById(userId)).thenReturn(Optional.of(appUser));
        when(studentProfileRepository.findByUser_Id(userId)).thenReturn(Optional.of(studentProfile));
        
        doThrow(new RuntimeException("DB Connection Lost")).when(appUserRepository).save(any(AppUser.class));

        BusinessException exception = assertThrows(BusinessException.class, () -> 
                studentProfileService.updateMyProfile(request)
        );

        assertEquals(MessageCodes.MSG_COM_004, exception.getMessageCode());
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, exception.getHttpStatus());
    }

    @Test
    @DisplayName("UTC04 - Should update and save successfully")
    void testUpdateMyProfile_UTC04_Success() {
        when(currentUserService.getCurrentUserId()).thenReturn(userId);
        when(appUserRepository.findById(userId)).thenReturn(Optional.of(appUser));
        when(studentProfileRepository.findByUser_Id(userId)).thenReturn(Optional.of(studentProfile));
        when(studentProfileMapper.toResponse(appUser, studentProfile)).thenReturn(response);

        StudentProfileResponse actualResponse = studentProfileService.updateMyProfile(request);

        assertNotNull(actualResponse);
        
        verify(studentProfileMapper, times(1)).updateUser(appUser, request);
        verify(studentProfileMapper, times(1)).updateProfile(studentProfile, request);
        verify(appUserRepository, times(1)).save(appUser);
        verify(studentProfileRepository, times(1)).save(studentProfile);
    }
}
