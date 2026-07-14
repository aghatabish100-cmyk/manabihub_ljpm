package com.manabihub.kyc.service;

import com.manabihub.common.constants.MessageCodes;
import com.manabihub.common.exception.BusinessException;
import com.manabihub.kyc.domain.*;
import com.manabihub.kyc.dto.KycCertificateSubmissionResponse;
import com.manabihub.kyc.dto.KycIdentityVerificationRequest;
import com.manabihub.kyc.dto.KycIdentityVerificationResponse;
import com.manabihub.kyc.dto.KycRestartVerificationResponse;
import com.manabihub.kyc.repository.KycDocumentRepository;
import com.manabihub.kyc.repository.KycRequestRepository;
import com.manabihub.kyc.repository.TeacherProfileRepository;
import com.manabihub.audit.repository.AuditLogRepository;
import com.manabihub.kyc.port.JlptRegistryPort;
import com.manabihub.kyc.port.NationalIdRecordDto;
import com.manabihub.kyc.port.NationalIdRegistryPort;
import com.manabihub.kyc.port.JlptRecordDto;
import com.manabihub.audit.entity.AuditLog;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@TestMethodOrder(MethodOrderer.MethodName.class)
@ExtendWith(MockitoExtension.class)
class TeacherKycServiceTest {

    @Mock private TeacherProfileRepository teacherProfileRepository;
    @Mock private KycRequestRepository kycRequestRepository;
    @Mock private KycDocumentRepository kycDocumentRepository;
    @Mock private AuditLogRepository auditLogRepository;
    @Mock private NationalIdRegistryPort nationalIdRegistryPort;
    @Mock private JlptRegistryPort jlptRegistryPort;
    @Mock private EntityManager entityManager;

    private TeacherKycService teacherKycService;

    private UUID userId;
    private AppUser appUser;
    private TeacherProfile teacherProfile;
    private KycRequest kycRequest;

    private Map<String, Object> sdkResultVerified;
    private Map<String, Object> sdkResultFailed;

    @BeforeEach
    void setUp() {
        teacherKycService = new TeacherKycService(
                teacherProfileRepository,
                kycRequestRepository,
                kycDocumentRepository,
                auditLogRepository,
                nationalIdRegistryPort,
                jlptRegistryPort,
                entityManager,
                "target/test-kyc-storage"
        );

        userId = UUID.randomUUID();
        appUser = new AppUser();
        appUser.setId(userId);
        appUser.setUserStatus(UserStatus.ACTIVE);

        teacherProfile = new TeacherProfile();
        teacherProfile.setId(UUID.randomUUID());
        teacherProfile.setUser(appUser);
        teacherProfile.setKycStatus(TeacherKycStatus.NOT_SUBMITTED);

        kycRequest = new KycRequest();
        kycRequest.setId(UUID.randomUUID());
        kycRequest.setTeacherProfile(teacherProfile);
        kycRequest.setStatus(KycRequestStatus.DRAFT);
        kycRequest.setIdentityStatus(IdentityVerificationStatus.NOT_STARTED);
        kycRequest.setCertificateStatus(CertificateVerificationStatus.LOCKED);
        kycRequest.setEkycProvider("VNPT_EKYC_WEB_SDK");

        sdkResultVerified = Map.of(
                "idNumber", "123456789012",
                "fullName", "Nguyen Van A",
                "dateOfBirth", "01/01/1990",
                "face", 90.0,
                "validation", true
        );

        sdkResultFailed = Map.of(
                "idNumber", "123456789012",
                "fullName", "Nguyen Van A",
                "dateOfBirth", "01/01/1990",
                "face", 50.0, // Below 80 = failed
                "validation", true
        );
    }

    // ========================================================
    // 1. verifyIdentity
    // ========================================================

    @Test
    @DisplayName("verifyIdentity UTC01 - Null or empty sdkResult throws MSG_KYC_002")
    void testVerifyIdentity_UTC01_EmptySdkResult() {
        KycIdentityVerificationRequest request = new KycIdentityVerificationRequest(null, null, Map.of());
        
        BusinessException exception = assertThrows(BusinessException.class, () ->
                teacherKycService.verifyIdentity(userId, request, "127.0.0.1", "test")
        );
        assertEquals(MessageCodes.MSG_KYC_002, exception.getMessageCode());
        verify(kycRequestRepository, never()).save(any());
    }

    @Test
    @DisplayName("verifyIdentity UTC02 - Valid payload but Mock National ID Mismatch -> FAILED")
    void testVerifyIdentity_UTC02_MockMismatch() {
        when(teacherProfileRepository.findByUserId(userId)).thenReturn(Optional.of(teacherProfile));
        when(kycRequestRepository.findTopByTeacherProfileIdOrderBySubmittedAtDesc(teacherProfile.getId())).thenReturn(Optional.ofNullable(null));
        when(kycRequestRepository.save(any(KycRequest.class))).thenAnswer(i -> i.getArguments()[0]);

        // Mock returns DIFFERENT name
        NationalIdRecordDto mockRecord = new NationalIdRecordDto("123456789012", "Nguyen Van B", LocalDate.of(1990, 1, 1));
        when(nationalIdRegistryPort.findActiveByIdNumber("123456789012")).thenReturn(Optional.of(mockRecord));

        KycIdentityVerificationRequest request = new KycIdentityVerificationRequest("sess1", "tran1", sdkResultVerified);
        KycIdentityVerificationResponse response = teacherKycService.verifyIdentity(userId, request, "127.0.0.1", "test");

        assertNotNull(response);
        assertEquals(IdentityVerificationStatus.FAILED.name(), response.request().identityStatus());
        verify(kycRequestRepository, times(1)).save(any(KycRequest.class));
    }

    @Test
    @DisplayName("verifyIdentity UTC03 - SDK Result verified=false -> FAILED")
    void testVerifyIdentity_UTC03_SdkFailed() {
        when(teacherProfileRepository.findByUserId(userId)).thenReturn(Optional.of(teacherProfile));
        when(kycRequestRepository.findTopByTeacherProfileIdOrderBySubmittedAtDesc(teacherProfile.getId())).thenReturn(Optional.ofNullable(null));
        when(kycRequestRepository.save(any(KycRequest.class))).thenAnswer(i -> i.getArguments()[0]);

        KycIdentityVerificationRequest request = new KycIdentityVerificationRequest("sess1", "tran1", sdkResultFailed);
        KycIdentityVerificationResponse response = teacherKycService.verifyIdentity(userId, request, "127.0.0.1", "test");

        assertEquals(IdentityVerificationStatus.FAILED.name(), response.request().identityStatus());
        verify(nationalIdRegistryPort, never()).findActiveByIdNumber(any());
        verify(kycRequestRepository, times(1)).save(any(KycRequest.class));
    }

    @Test
    @DisplayName("verifyIdentity UTC04 - SDK Verified and Mock Matches -> VERIFIED")
    void testVerifyIdentity_UTC04_Success() {
        when(teacherProfileRepository.findByUserId(userId)).thenReturn(Optional.of(teacherProfile));
        when(kycRequestRepository.findTopByTeacherProfileIdOrderBySubmittedAtDesc(teacherProfile.getId())).thenReturn(Optional.ofNullable(null));
        
        when(kycRequestRepository.save(any(KycRequest.class))).thenAnswer(i -> {
            KycRequest req = (KycRequest) i.getArguments()[0];
            req.setId(UUID.randomUUID());
            return req;
        });

        // Mock returns SAME name
        NationalIdRecordDto mockRecord = new NationalIdRecordDto("123456789012", "Nguyen Van A", LocalDate.of(1990, 1, 1));
        when(nationalIdRegistryPort.findActiveByIdNumber("123456789012")).thenReturn(Optional.of(mockRecord));

        KycIdentityVerificationRequest request = new KycIdentityVerificationRequest("sess1", "tran1", sdkResultVerified);
        KycIdentityVerificationResponse response = teacherKycService.verifyIdentity(userId, request, "127.0.0.1", "test");

        assertEquals(IdentityVerificationStatus.VERIFIED.name(), response.request().identityStatus());
        verify(kycRequestRepository, times(1)).save(any(KycRequest.class));
        verify(auditLogRepository, times(1)).save(any(AuditLog.class));
    }

    @Test
    @DisplayName("verifyIdentity UTC05 - BANNED user throws MSG_ADM_002")
    void testVerifyIdentity_UTC05_BannedUser() {
        appUser.setUserStatus(UserStatus.LOCKED);
        when(teacherProfileRepository.findByUserId(userId)).thenReturn(Optional.of(teacherProfile));

        KycIdentityVerificationRequest request = new KycIdentityVerificationRequest("sess1", "tran1", sdkResultVerified);
        BusinessException exception = assertThrows(BusinessException.class, () ->
                teacherKycService.verifyIdentity(userId, request, "127.0.0.1", "test")
        );

        assertEquals(MessageCodes.MSG_ADM_002, exception.getMessageCode());
        verify(kycRequestRepository, never()).save(any());
    }

    @Test
    @DisplayName("verifyIdentity UTC06 - Already PENDING throws KYC_ALREADY_PENDING")
    void testVerifyIdentity_UTC06_AlreadyPending() {
        kycRequest.setStatus(KycRequestStatus.PENDING);
        kycRequest.setIdentityStatus(IdentityVerificationStatus.VERIFIED);
        kycRequest.setCertificateStatus(CertificateVerificationStatus.PENDING_REVIEW);

        when(teacherProfileRepository.findByUserId(userId)).thenReturn(Optional.of(teacherProfile));
        when(kycRequestRepository.findTopByTeacherProfileIdOrderBySubmittedAtDesc(teacherProfile.getId())).thenReturn(Optional.of(kycRequest));

        KycIdentityVerificationRequest request = new KycIdentityVerificationRequest("sess1", "tran1", sdkResultVerified);
        BusinessException exception = assertThrows(BusinessException.class, () ->
                teacherKycService.verifyIdentity(userId, request, "127.0.0.1", "test")
        );

        assertEquals(MessageCodes.KYC_ALREADY_PENDING, exception.getMessageCode());
    }

    @Test
    @DisplayName("verifyIdentity UTC07 - Already APPROVED throws KYC_ALREADY_APPROVED")
    void testVerifyIdentity_UTC07_AlreadyApproved() {
        teacherProfile.setKycStatus(TeacherKycStatus.APPROVED);

        when(teacherProfileRepository.findByUserId(userId)).thenReturn(Optional.of(teacherProfile));
        // Note: findTopByTeacherProfileId... is called after validateIdentityAllowed, so we don't mock it if exception is thrown before.
        // Actually, findLatestRequest is called first.
        when(kycRequestRepository.findTopByTeacherProfileIdOrderBySubmittedAtDesc(teacherProfile.getId())).thenReturn(Optional.ofNullable(null));

        KycIdentityVerificationRequest request = new KycIdentityVerificationRequest("sess1", "tran1", sdkResultVerified);
        BusinessException exception = assertThrows(BusinessException.class, () ->
                teacherKycService.verifyIdentity(userId, request, "127.0.0.1", "test")
        );

        assertEquals(MessageCodes.KYC_ALREADY_APPROVED, exception.getMessageCode());
    }

    // ========================================================
    // 2. submitCertificate
    // ========================================================

    @Test
    @DisplayName("submitCertificate UTC01 - Success Auto-Approve JLPT")
    void testSubmitCertificate_UTC01_Success() {
        kycRequest.setIdentityStatus(IdentityVerificationStatus.VERIFIED);
        kycRequest.setCertificateStatus(CertificateVerificationStatus.NOT_SUBMITTED);
        kycRequest.setVerificationPayload(new HashMap<>(Map.of("identityOcr", Map.of("fullName", "Nguyen Van A", "dateOfBirth", "01/01/1990"))));
        
        when(teacherProfileRepository.findByUserId(userId)).thenReturn(Optional.of(teacherProfile));
        when(kycRequestRepository.findTopByTeacherProfileIdOrderBySubmittedAtDesc(teacherProfile.getId())).thenReturn(Optional.of(kycRequest));
        when(kycDocumentRepository.save(any(KycDocument.class))).thenAnswer(i -> i.getArguments()[0]);
        
        JlptRecordDto mockJlpt = new JlptRecordDto("N1-123", "NGUYEN VAN A", LocalDate.of(1990, 1, 1), "N1", 150, "PASS");
        when(jlptRegistryPort.findActiveByRegistrationNumber("N1-123")).thenReturn(Optional.of(mockJlpt));
        
        Query countQuery = mock(Query.class);
        when(countQuery.setParameter(anyString(), any())).thenReturn(countQuery);
        when(countQuery.getSingleResult()).thenReturn(1L);
        when(entityManager.createNativeQuery(anyString())).thenReturn(countQuery);

        MultipartFile file = new MockMultipartFile("file", "cert.pdf", "application/pdf", "dummy pdf content".getBytes());
        KycCertificateSubmissionResponse response = teacherKycService.submitCertificate(userId, file, "N1-123", true, "127.0.0.1", "test");

        assertEquals(TeacherKycStatus.APPROVED.name(), response.teacherKycStatus());
        verify(kycDocumentRepository, times(1)).save(any(KycDocument.class));
        verify(auditLogRepository, times(1)).save(any(AuditLog.class));
    }

    @Test
    @DisplayName("submitCertificate UTC02 - Empty certificateCode throws MSG_KYC_002")
    void testSubmitCertificate_UTC02_EmptyCode() {
        kycRequest.setIdentityStatus(IdentityVerificationStatus.VERIFIED);
        kycRequest.setCertificateStatus(CertificateVerificationStatus.NOT_SUBMITTED);
        
        when(teacherProfileRepository.findByUserId(userId)).thenReturn(Optional.of(teacherProfile));
        when(kycRequestRepository.findTopByTeacherProfileIdOrderBySubmittedAtDesc(teacherProfile.getId())).thenReturn(Optional.of(kycRequest));

        MultipartFile file = new MockMultipartFile("file", "cert.pdf", "application/pdf", "content".getBytes());
        BusinessException exception = assertThrows(BusinessException.class, () ->
                teacherKycService.submitCertificate(userId, file, "", true, "127.0.0.1", "test")
        );

        assertEquals(MessageCodes.MSG_KYC_002, exception.getMessageCode());
        verify(kycDocumentRepository, never()).save(any());
    }

    @Test
    @DisplayName("submitCertificate UTC03 - copyrightAgreementAccepted = false throws MSG_KYC_002")
    void testSubmitCertificate_UTC03_CopyrightFalse() {
        kycRequest.setIdentityStatus(IdentityVerificationStatus.VERIFIED);
        kycRequest.setCertificateStatus(CertificateVerificationStatus.NOT_SUBMITTED);

        when(teacherProfileRepository.findByUserId(userId)).thenReturn(Optional.of(teacherProfile));
        when(kycRequestRepository.findTopByTeacherProfileIdOrderBySubmittedAtDesc(teacherProfile.getId())).thenReturn(Optional.of(kycRequest));

        MultipartFile file = new MockMultipartFile("file", "cert.pdf", "application/pdf", "content".getBytes());
        BusinessException exception = assertThrows(BusinessException.class, () ->
                teacherKycService.submitCertificate(userId, file, "N1-123", false, "127.0.0.1", "test")
        );

        assertEquals(MessageCodes.MSG_KYC_002, exception.getMessageCode());
    }

    @Test
    @DisplayName("submitCertificate UTC04 - Invalid file throws MSG_KYC_002")
    void testSubmitCertificate_UTC04_InvalidFile() {
        kycRequest.setIdentityStatus(IdentityVerificationStatus.VERIFIED);
        kycRequest.setCertificateStatus(CertificateVerificationStatus.NOT_SUBMITTED);

        when(teacherProfileRepository.findByUserId(userId)).thenReturn(Optional.of(teacherProfile));
        when(kycRequestRepository.findTopByTeacherProfileIdOrderBySubmittedAtDesc(teacherProfile.getId())).thenReturn(Optional.of(kycRequest));

        // file size > 5MB or invalid type. We'll use empty file.
        MultipartFile file = new MockMultipartFile("file", "cert.pdf", "application/pdf", new byte[0]);
        BusinessException exception = assertThrows(BusinessException.class, () ->
                teacherKycService.submitCertificate(userId, file, "N1-123", true, "127.0.0.1", "test")
        );

        assertEquals(MessageCodes.MSG_KYC_002, exception.getMessageCode());
    }

    @Test
    @DisplayName("submitCertificate UTC05 - Identity FAILED throws MSG_KYC_002")
    void testSubmitCertificate_UTC05_IdentityFailed() {
        kycRequest.setIdentityStatus(IdentityVerificationStatus.FAILED);

        when(teacherProfileRepository.findByUserId(userId)).thenReturn(Optional.of(teacherProfile));
        when(kycRequestRepository.findTopByTeacherProfileIdOrderBySubmittedAtDesc(teacherProfile.getId())).thenReturn(Optional.of(kycRequest));

        MultipartFile file = new MockMultipartFile("file", "cert.pdf", "application/pdf", "content".getBytes());
        BusinessException exception = assertThrows(BusinessException.class, () ->
                teacherKycService.submitCertificate(userId, file, "N1-123", true, "127.0.0.1", "test")
        );

        assertEquals(MessageCodes.MSG_KYC_002, exception.getMessageCode());
    }

    @Test
    @DisplayName("submitCertificate UTC06 - Already PENDING_REVIEW throws KYC_ALREADY_PENDING")
    void testSubmitCertificate_UTC06_AlreadyPending() {
        kycRequest.setIdentityStatus(IdentityVerificationStatus.VERIFIED);
        kycRequest.setCertificateStatus(CertificateVerificationStatus.PENDING_REVIEW);

        when(teacherProfileRepository.findByUserId(userId)).thenReturn(Optional.of(teacherProfile));
        when(kycRequestRepository.findTopByTeacherProfileIdOrderBySubmittedAtDesc(teacherProfile.getId())).thenReturn(Optional.of(kycRequest));

        MultipartFile file = new MockMultipartFile("file", "cert.pdf", "application/pdf", "content".getBytes());
        BusinessException exception = assertThrows(BusinessException.class, () ->
                teacherKycService.submitCertificate(userId, file, "N1-123", true, "127.0.0.1", "test")
        );

        assertEquals(MessageCodes.KYC_ALREADY_PENDING, exception.getMessageCode());
    }

    // ========================================================
    // 3. restartVerification
    // ========================================================

    @Test
    @DisplayName("restartVerification UTC01 - Success (Creates new request)")
    void testRestartVerification_UTC01_Success() {
        kycRequest.setStatus(KycRequestStatus.REJECTED);
        teacherProfile.setKycStatus(TeacherKycStatus.REJECTED);

        when(teacherProfileRepository.findByUserId(userId)).thenReturn(Optional.of(teacherProfile));
        when(kycRequestRepository.save(any(KycRequest.class))).thenAnswer(i -> {
            KycRequest req = (KycRequest) i.getArguments()[0];
            req.setId(UUID.randomUUID());
            return req;
        });

        KycRestartVerificationResponse response = teacherKycService.restartVerification(userId, "127.0.0.1", "test");

        assertNotNull(response);
        verify(kycRequestRepository, times(1)).save(any(KycRequest.class));
        verify(auditLogRepository, times(1)).save(any(AuditLog.class));
    }

    @Test
    @DisplayName("restartVerification UTC02 - BANNED user throws MSG_ADM_002")
    void testRestartVerification_UTC02_BannedUser() {
        appUser.setUserStatus(UserStatus.LOCKED);
        when(teacherProfileRepository.findByUserId(userId)).thenReturn(Optional.of(teacherProfile));

        BusinessException exception = assertThrows(BusinessException.class, () ->
                teacherKycService.restartVerification(userId, "127.0.0.1", "test")
        );

        assertEquals(MessageCodes.MSG_ADM_002, exception.getMessageCode());
        verify(kycRequestRepository, never()).save(any());
    }

    @Test
    @DisplayName("restartVerification UTC03 - Already APPROVED throws KYC_ALREADY_APPROVED")
    void testRestartVerification_UTC03_AlreadyApproved() {
        teacherProfile.setKycStatus(TeacherKycStatus.APPROVED);

        when(teacherProfileRepository.findByUserId(userId)).thenReturn(Optional.of(teacherProfile));

        BusinessException exception = assertThrows(BusinessException.class, () ->
                teacherKycService.restartVerification(userId, "127.0.0.1", "test")
        );

        assertEquals(MessageCodes.KYC_ALREADY_APPROVED, exception.getMessageCode());
        verify(kycRequestRepository, never()).save(any());
    }
}
