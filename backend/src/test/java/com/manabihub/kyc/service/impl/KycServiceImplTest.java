package com.manabihub.kyc.service.impl;

import com.manabihub.common.exception.BusinessException;
import com.manabihub.kyc.domain.*;
import com.manabihub.kyc.dto.request.KycReviewRequest;
import com.manabihub.kyc.dto.response.KycRequestResponse;
import com.manabihub.kyc.repository.*;
import com.manabihub.audit.repository.AuditLogRepository;
import com.manabihub.notification.repository.NotificationRepository;
import com.manabihub.identity.repository.UserRepository;
import com.manabihub.identity.entity.User;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class KycServiceImplTest {

    @Mock
    private KycRequestRepository kycRequestRepository;

    @Mock
    private InternalAdminAccountRepository adminAccountRepository;

    @Mock
    private TeacherProfileRepository teacherProfileRepository;

    @Mock
    private KycDocumentRepository kycDocumentRepository;

    @Mock
    private AuditLogRepository auditLogRepository;

    @Mock
    private NotificationRepository notificationRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private ObjectMapper objectMapper;

    @InjectMocks
    private KycServiceImpl kycService;

    private InternalAdminAccount courseManager;
    private AppUser teacherUser;
    private TeacherProfile teacherProfile;
    private KycRequest pendingKycRequest;
    private UUID kycId;

    @BeforeEach
    void setUp() {
        kycId = UUID.randomUUID();

        courseManager = new InternalAdminAccount();
        courseManager.setId(UUID.randomUUID());
        courseManager.setEmail("manager@manabihub.local");
        courseManager.setAccountStatus("ACTIVE");

        teacherUser = new AppUser();
        teacherUser.setId(UUID.randomUUID());
        teacherUser.setEmail("teacher@manabihub.local");

        teacherProfile = new TeacherProfile();
        teacherProfile.setId(UUID.randomUUID());
        teacherProfile.setUser(teacherUser);
        teacherProfile.setKycStatus(TeacherKycStatus.PENDING);

        pendingKycRequest = new KycRequest();
        pendingKycRequest.setId(kycId);
        pendingKycRequest.setTeacherProfile(teacherProfile);
        pendingKycRequest.setStatus(KycRequestStatus.PENDING);
        pendingKycRequest.setCreatedAt(Instant.now());
        pendingKycRequest.setUpdatedAt(Instant.now());
    }

    @Test
    @DisplayName("UTC02 - Should throw exception when status is PENDING (Invalid logic)")
    void testReviewKyc_UTC02_InvalidStatusPending() {
        when(adminAccountRepository.existsByAdminIdAndRoleCodes(eq(courseManager.getId()), anyList())).thenReturn(true);
        when(kycRequestRepository.findById(kycId)).thenReturn(Optional.of(pendingKycRequest));
        when(adminAccountRepository.findById(courseManager.getId())).thenReturn(Optional.of(courseManager));

        KycReviewRequest request = new KycReviewRequest(KycRequestStatus.PENDING, "Pending Note");

        BusinessException exception = assertThrows(BusinessException.class, () ->
                kycService.reviewKyc(kycId, request, courseManager.getId(), "COURSE_MANAGER", "manager@manabihub.local")
        );

        assertEquals("VALIDATION_FAILED", exception.getMessageCode());
        assertEquals(HttpStatus.BAD_REQUEST, exception.getHttpStatus());
        verify(kycRequestRepository, never()).save(any());
    }

    @Test
    @DisplayName("UTC03 - Should throw exception when Rejecting without note")
    void testReviewKyc_UTC03_RejectWithoutNote() {
        when(adminAccountRepository.existsByAdminIdAndRoleCodes(eq(courseManager.getId()), anyList())).thenReturn(true);
        when(kycRequestRepository.findById(kycId)).thenReturn(Optional.of(pendingKycRequest));
        when(adminAccountRepository.findById(courseManager.getId())).thenReturn(Optional.of(courseManager));

        KycReviewRequest request = new KycReviewRequest(KycRequestStatus.REJECTED, "   ");

        BusinessException exception = assertThrows(BusinessException.class, () ->
                kycService.reviewKyc(kycId, request, courseManager.getId(), "COURSE_MANAGER", "manager@manabihub.local")
        );

        assertEquals("VALIDATION_FAILED", exception.getMessageCode());
        assertEquals(HttpStatus.BAD_REQUEST, exception.getHttpStatus());
        verify(kycRequestRepository, never()).save(any());
    }

    @Test
    @DisplayName("UTC04 - Should throw exception when Correction Required without note")
    void testReviewKyc_UTC04_CorrectionWithoutNote() {
        when(adminAccountRepository.existsByAdminIdAndRoleCodes(eq(courseManager.getId()), anyList())).thenReturn(true);
        when(kycRequestRepository.findById(kycId)).thenReturn(Optional.of(pendingKycRequest));
        when(adminAccountRepository.findById(courseManager.getId())).thenReturn(Optional.of(courseManager));

        KycReviewRequest request = new KycReviewRequest(KycRequestStatus.CORRECTION_REQUIRED, ""); // empty note

        BusinessException exception = assertThrows(BusinessException.class, () ->
                kycService.reviewKyc(kycId, request, courseManager.getId(), "COURSE_MANAGER", "manager@manabihub.local")
        );

        assertEquals("VALIDATION_FAILED", exception.getMessageCode());
        assertEquals(HttpStatus.BAD_REQUEST, exception.getHttpStatus());
        verify(kycRequestRepository, never()).save(any());
    }

    @Test
    @DisplayName("UTC05 - Should reject KYC successfully and save entities")
    void testReviewKyc_UTC05_RejectSuccess() throws Exception {
        when(adminAccountRepository.existsByAdminIdAndRoleCodes(eq(courseManager.getId()), anyList())).thenReturn(true);
        when(adminAccountRepository.findById(courseManager.getId())).thenReturn(Optional.of(courseManager));
        when(kycRequestRepository.findById(kycId)).thenReturn(Optional.of(pendingKycRequest));
        when(kycRequestRepository.save(any(KycRequest.class))).thenAnswer(i -> i.getArguments()[0]);

        KycReviewRequest request = new KycReviewRequest(KycRequestStatus.REJECTED, "Invalid documents");

        KycRequestResponse response = kycService.reviewKyc(kycId, request, courseManager.getId(), "COURSE_MANAGER", "manager@manabihub.local");

        assertNotNull(response);
        assertEquals(KycRequestStatus.REJECTED, response.getStatus());

        assertEquals(TeacherKycStatus.REJECTED, teacherProfile.getKycStatus());
        assertFalse(teacherProfile.isCanPublishCourse());
        verify(teacherProfileRepository).save(teacherProfile);
    }

    @Test
    @DisplayName("UTC06 - Should set Correction Required successfully and save entities")
    void testReviewKyc_UTC06_CorrectionSuccess() throws Exception {
        when(adminAccountRepository.existsByAdminIdAndRoleCodes(eq(courseManager.getId()), anyList())).thenReturn(true);
        when(adminAccountRepository.findById(courseManager.getId())).thenReturn(Optional.of(courseManager));
        when(kycRequestRepository.findById(kycId)).thenReturn(Optional.of(pendingKycRequest));
        when(kycRequestRepository.save(any(KycRequest.class))).thenAnswer(i -> i.getArguments()[0]);
        when(kycDocumentRepository.findByKycRequestIdOrderByCreatedAtAsc(any())).thenReturn(List.of());

        KycReviewRequest request = new KycReviewRequest(KycRequestStatus.CORRECTION_REQUIRED, "ID Card is blurry");

        KycRequestResponse response = kycService.reviewKyc(kycId, request, courseManager.getId(), "COURSE_MANAGER", "manager@manabihub.local");

        assertNotNull(response);
        assertEquals(KycRequestStatus.CORRECTION_REQUIRED, response.getStatus());
        assertEquals(TeacherKycStatus.CORRECTION_REQUIRED, teacherProfile.getKycStatus());
        verify(teacherProfileRepository).save(teacherProfile);
    }

    @Test
    @DisplayName("UTC07 - Should approve KYC successfully and save entities")
    void testReviewKyc_UTC07_ApproveSuccess() throws Exception {
        when(adminAccountRepository.existsByAdminIdAndRoleCodes(eq(courseManager.getId()), anyList())).thenReturn(true);
        when(adminAccountRepository.findById(courseManager.getId())).thenReturn(Optional.of(courseManager));
        when(kycRequestRepository.findById(kycId)).thenReturn(Optional.of(pendingKycRequest));
        when(kycRequestRepository.save(any(KycRequest.class))).thenAnswer(i -> i.getArguments()[0]);
        when(kycDocumentRepository.findByKycRequestIdOrderByCreatedAtAsc(any())).thenReturn(List.of());

        // removed userRepository mocks

        KycReviewRequest request = new KycReviewRequest(KycRequestStatus.APPROVED, "Looks good");

        KycRequestResponse response = kycService.reviewKyc(kycId, request, courseManager.getId(), "COURSE_MANAGER", "manager@manabihub.local");

        assertNotNull(response);
        assertEquals(KycRequestStatus.APPROVED, response.getStatus());

        assertEquals(TeacherKycStatus.APPROVED, teacherProfile.getKycStatus());
        assertTrue(teacherProfile.isCanPublishCourse());
        verify(teacherProfileRepository).save(teacherProfile);
    }

    @Test
    @DisplayName("UTC08 - Should throw exception when Admin is unauthorized")
    void testReviewKyc_UTC08_Unauthorized() {
        UUID randomAdminId = UUID.randomUUID();
        when(adminAccountRepository.existsByAdminIdAndRoleCodes(any(UUID.class), anyList())).thenReturn(false);

        KycReviewRequest request = new KycReviewRequest(KycRequestStatus.APPROVED, "OK");

        BusinessException exception = assertThrows(BusinessException.class, () ->
                kycService.reviewKyc(kycId, request, randomAdminId, "SYSTEM_ADMIN", "admin@manabihub.local")
        );

        assertEquals("ADMIN_PERMISSION_DENIED", exception.getMessageCode());
        assertEquals(HttpStatus.FORBIDDEN, exception.getHttpStatus());
        verify(kycRequestRepository, never()).save(any());
    }

    @Test
    @DisplayName("UTC09 - Should throw COMMON_NOT_FOUND when KYC ID does not exist")
    void testReviewKyc_UTC09_NotFound() {
        when(adminAccountRepository.existsByAdminIdAndRoleCodes(eq(courseManager.getId()), anyList())).thenReturn(true);
        when(kycRequestRepository.findById(kycId)).thenReturn(Optional.empty());

        KycReviewRequest request = new KycReviewRequest(KycRequestStatus.APPROVED, "OK");

        BusinessException exception = assertThrows(BusinessException.class, () ->
                kycService.reviewKyc(kycId, request, courseManager.getId(), "COURSE_MANAGER", "manager@manabihub.local")
        );

        assertEquals("COMMON_NOT_FOUND", exception.getMessageCode());
        verify(kycRequestRepository, never()).save(any());
    }

    @Test
    @DisplayName("UTC10 - Should throw COMMON_CONFLICT when KYC is not PENDING")
    void testReviewKyc_UTC10_StatusNotPendingConflict() {
        when(adminAccountRepository.existsByAdminIdAndRoleCodes(eq(courseManager.getId()), anyList())).thenReturn(true);

        KycRequest approvedRequest = new KycRequest();
        approvedRequest.setId(kycId);
        approvedRequest.setStatus(KycRequestStatus.APPROVED);
        when(kycRequestRepository.findById(kycId)).thenReturn(Optional.of(approvedRequest));

        KycReviewRequest request = new KycReviewRequest(KycRequestStatus.REJECTED, "Bad");

        BusinessException exception = assertThrows(BusinessException.class, () ->
                kycService.reviewKyc(kycId, request, courseManager.getId(), "COURSE_MANAGER", "manager@manabihub.local")
        );

        assertEquals("COMMON_CONFLICT", exception.getMessageCode());
    }







    @Test
    @DisplayName("UTC11 - Should throw exception when database save fails")
    void testReviewKyc_UTC11_DatabaseError() {
        when(adminAccountRepository.existsByAdminIdAndRoleCodes(eq(courseManager.getId()), anyList())).thenReturn(true);
        when(adminAccountRepository.findById(courseManager.getId())).thenReturn(Optional.of(courseManager));
        when(kycRequestRepository.findById(kycId)).thenReturn(Optional.of(pendingKycRequest));
        when(kycRequestRepository.save(any(KycRequest.class))).thenThrow(new RuntimeException("Database connection error"));

        KycReviewRequest request = new KycReviewRequest(KycRequestStatus.APPROVED, "OK");

        RuntimeException exception = assertThrows(RuntimeException.class, () ->
                kycService.reviewKyc(kycId, request, courseManager.getId(), "COURSE_MANAGER", "manager@manabihub.local")
        );

        assertEquals("Database connection error", exception.getMessage());
    }
}
