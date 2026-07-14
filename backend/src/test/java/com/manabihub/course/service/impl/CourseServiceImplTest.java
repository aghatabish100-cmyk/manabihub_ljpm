package com.manabihub.course.service.impl;

import com.manabihub.common.constants.MessageCodes;
import com.manabihub.common.exception.BusinessException;
import com.manabihub.course.dto.request.CreateCourseDraftRequest;
import com.manabihub.course.dto.response.CourseDraftResponse;
import com.manabihub.course.entity.Course;
import com.manabihub.course.enums.CourseStatus;
import com.manabihub.course.enums.JlptLevel;
import com.manabihub.course.repository.CourseCategoryRepository;
import com.manabihub.course.repository.CourseRepository;
import com.manabihub.identity.service.CurrentUserService;
import com.manabihub.kyc.domain.TeacherKycStatus;
import com.manabihub.kyc.domain.TeacherProfile;
import com.manabihub.kyc.repository.TeacherProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class CourseServiceImplTest {

    @Mock
    private CourseRepository courseRepository;

    @Mock
    private CourseCategoryRepository courseCategoryRepository;

    @Mock
    private TeacherProfileRepository teacherProfileRepository;

    @Mock
    private CurrentUserService currentUserService;

    @InjectMocks
    private CourseServiceImpl courseService;

    private UUID currentUserId;
    private UUID teacherId;
    private UUID draftId;
    private TeacherProfile teacherProfile;

    @BeforeEach
    void setUp() {
        currentUserId = UUID.randomUUID();
        teacherId = UUID.randomUUID();
        draftId = UUID.randomUUID();

        teacherProfile = new TeacherProfile();
        teacherProfile.setId(teacherId);
        teacherProfile.setKycStatus(TeacherKycStatus.APPROVED);
        teacherProfile.setCanPublishCourse(true);
    }

    private CreateCourseDraftRequest createValidRequest() {
        return new CreateCourseDraftRequest(
                "Khóa học ngữ pháp N3",
                "Giới thiệu khóa học",
                JlptLevel.N3,
                "Ngữ pháp tiếng Nhật",
                "thumbnail.png",
                "outcomes",
                BigDecimal.valueOf(499000),
                "Đã có bằng JLPT N4",
                "Học viên mục tiêu thi đậu N3",
                List.of("Nắm vững Kanji N3", "Giao tiếp được với người bản xứ", "Thi đậu JLPT N3", "Đọc hiểu cơ bản", "Viết email")
        );
    }

    private Course createValidDraftCourse() {
        Course course = Course.builder()
                .id(draftId)
                .teacher(teacherProfile)
                .title("Khóa học ngữ pháp N3")
                .slug("khoa-hoc-ngu-phap-n3")
                .status(CourseStatus.DRAFT)
                .build();
        return course;
    }

    // ==========================================
    // 1. createDraft Tests (Order: 1xx)
    // ==========================================

    @Test
    @Order(101)
    @DisplayName("UTC01: Teacher KYC is NOT_SUBMITTED / PENDING")
    void testCreateDraft_UTC01_KycNotApproved() {
        teacherProfile.setKycStatus(TeacherKycStatus.PENDING);
        when(currentUserService.getCurrentUserId()).thenReturn(currentUserId);
        when(teacherProfileRepository.findByUserId(currentUserId)).thenReturn(Optional.of(teacherProfile));

        CreateCourseDraftRequest request = createValidRequest();

        BusinessException ex = assertThrows(BusinessException.class, () -> courseService.createDraft(request));
        assertEquals(MessageCodes.MSG_KYC_010, ex.getMessageCode());
        verify(courseRepository, never()).save(any());
    }

    @Test
    @Order(102)
    @DisplayName("UTC02: Teacher KYC APPROVED but canPublishCourse=false")
    void testCreateDraft_UTC02_CannotPublish() {
        teacherProfile.setCanPublishCourse(false);
        when(currentUserService.getCurrentUserId()).thenReturn(currentUserId);
        when(teacherProfileRepository.findByUserId(currentUserId)).thenReturn(Optional.of(teacherProfile));

        CreateCourseDraftRequest request = createValidRequest();

        BusinessException ex = assertThrows(BusinessException.class, () -> courseService.createDraft(request));
        assertEquals(MessageCodes.MSG_KYC_010, ex.getMessageCode());
        verify(courseRepository, never()).save(any());
    }

    @Test
    @Order(103)
    @DisplayName("UTC03: category is empty")
    void testCreateDraft_UTC03_CategoryEmpty() {
        when(currentUserService.getCurrentUserId()).thenReturn(currentUserId);
        when(teacherProfileRepository.findByUserId(currentUserId)).thenReturn(Optional.of(teacherProfile));

        CreateCourseDraftRequest request = new CreateCourseDraftRequest(
                "Title", "Intro", JlptLevel.N3, "", "thumb", "out",
                BigDecimal.valueOf(499000), "Pre", "Target", List.of("G1", "G2", "G3", "G4", "G5"));

        BusinessException ex = assertThrows(BusinessException.class, () -> courseService.createDraft(request));
        assertEquals(MessageCodes.MSG_COURSE_004, ex.getMessageCode());
        verify(courseRepository, never()).save(any());
    }

    @Test
    @Order(104)
    @DisplayName("UTC04: category is INVALID_CAT (not exists)")
    void testCreateDraft_UTC04_CategoryInvalid() {
        when(currentUserService.getCurrentUserId()).thenReturn(currentUserId);
        when(teacherProfileRepository.findByUserId(currentUserId)).thenReturn(Optional.of(teacherProfile));
        when(courseCategoryRepository.existsByCodeAndActiveTrue("INVALID_CAT")).thenReturn(false);

        CreateCourseDraftRequest request = new CreateCourseDraftRequest(
                "Title", "Intro", JlptLevel.N3, "INVALID_CAT", "thumb", "out",
                BigDecimal.valueOf(499000), "Pre", "Target", List.of("G1", "G2", "G3", "G4", "G5"));

        BusinessException ex = assertThrows(BusinessException.class, () -> courseService.createDraft(request));
        assertEquals(MessageCodes.MSG_COURSE_004, ex.getMessageCode());
        verify(courseRepository, never()).save(any());
    }

    @Test
    @Order(105)
    @DisplayName("UTC05: price is -10 (Abnormal)")
    void testCreateDraft_UTC05_PriceNegative() {
        when(currentUserService.getCurrentUserId()).thenReturn(currentUserId);
        when(teacherProfileRepository.findByUserId(currentUserId)).thenReturn(Optional.of(teacherProfile));
        when(courseCategoryRepository.existsByCodeAndActiveTrue("Ngữ pháp tiếng Nhật")).thenReturn(true);

        CreateCourseDraftRequest request = new CreateCourseDraftRequest(
                "Title", "Intro", JlptLevel.N3, "Ngữ pháp tiếng Nhật", "thumb", "out",
                BigDecimal.valueOf(-10), "Pre", "Target", List.of("G1", "G2", "G3", "G4", "G5"));

        BusinessException ex = assertThrows(BusinessException.class, () -> courseService.createDraft(request));
        assertEquals(MessageCodes.MSG_COURSE_003, ex.getMessageCode());
        verify(courseRepository, never()).save(any());
    }

    @Test
    @Order(106)
    @DisplayName("UTC06: prerequisites is empty (Abnormal)")
    void testCreateDraft_UTC06_PrerequisitesEmpty() {
        when(currentUserService.getCurrentUserId()).thenReturn(currentUserId);
        when(teacherProfileRepository.findByUserId(currentUserId)).thenReturn(Optional.of(teacherProfile));
        when(courseCategoryRepository.existsByCodeAndActiveTrue("Ngữ pháp tiếng Nhật")).thenReturn(true);

        CreateCourseDraftRequest request = new CreateCourseDraftRequest(
                "Title", "Intro", JlptLevel.N3, "Ngữ pháp tiếng Nhật", "thumb", "out",
                BigDecimal.valueOf(499000), "", "Target", List.of("G1", "G2", "G3", "G4", "G5"));

        BusinessException ex = assertThrows(BusinessException.class, () -> courseService.createDraft(request));
        assertEquals(MessageCodes.MSG_GOAL_003, ex.getMessageCode());
        verify(courseRepository, never()).save(any());
    }

    @Test
    @Order(107)
    @DisplayName("UTC07: targetStudents is empty (Abnormal)")
    void testCreateDraft_UTC07_TargetStudentsEmpty() {
        when(currentUserService.getCurrentUserId()).thenReturn(currentUserId);
        when(teacherProfileRepository.findByUserId(currentUserId)).thenReturn(Optional.of(teacherProfile));
        when(courseCategoryRepository.existsByCodeAndActiveTrue("Ngữ pháp tiếng Nhật")).thenReturn(true);

        CreateCourseDraftRequest request = new CreateCourseDraftRequest(
                "Title", "Intro", JlptLevel.N3, "Ngữ pháp tiếng Nhật", "thumb", "out",
                BigDecimal.valueOf(499000), "Đã có bằng N4", "", List.of("G1", "G2", "G3", "G4", "G5"));

        BusinessException ex = assertThrows(BusinessException.class, () -> courseService.createDraft(request));
        assertEquals(MessageCodes.MSG_GOAL_004, ex.getMessageCode());
        verify(courseRepository, never()).save(any());
    }

    @Test
    @Order(108)
    @DisplayName("UTC08: learningGoals size is 3 (Abnormal)")
    void testCreateDraft_UTC08_LearningGoalsSize3() {
        when(currentUserService.getCurrentUserId()).thenReturn(currentUserId);
        when(teacherProfileRepository.findByUserId(currentUserId)).thenReturn(Optional.of(teacherProfile));
        when(courseCategoryRepository.existsByCodeAndActiveTrue("Ngữ pháp tiếng Nhật")).thenReturn(true);

        CreateCourseDraftRequest request = new CreateCourseDraftRequest(
                "Title", "Intro", JlptLevel.N3, "Ngữ pháp tiếng Nhật", "thumb", "out",
                BigDecimal.valueOf(499000), "Đã có bằng N4", "Target", List.of("G1", "G2", "G3"));

        BusinessException ex = assertThrows(BusinessException.class, () -> courseService.createDraft(request));
        assertEquals(MessageCodes.MSG_GOAL_001, ex.getMessageCode());
        verify(courseRepository, never()).save(any());
    }

    @Test
    @Order(109)
    @DisplayName("UTC09: learningGoals length is 161 (Abnormal)")
    void testCreateDraft_UTC09_LearningGoalsLength161() {
        when(currentUserService.getCurrentUserId()).thenReturn(currentUserId);
        when(teacherProfileRepository.findByUserId(currentUserId)).thenReturn(Optional.of(teacherProfile));
        when(courseCategoryRepository.existsByCodeAndActiveTrue("Ngữ pháp tiếng Nhật")).thenReturn(true);

        String tooLongGoal = "A".repeat(161);
        CreateCourseDraftRequest request = new CreateCourseDraftRequest(
                "Title", "Intro", JlptLevel.N3, "Ngữ pháp tiếng Nhật", "thumb", "out",
                BigDecimal.valueOf(499000), "Đã có bằng N4", "Target", List.of("G1", "G2", "G3", "G4", tooLongGoal));

        BusinessException ex = assertThrows(BusinessException.class, () -> courseService.createDraft(request));
        assertEquals(MessageCodes.MSG_GOAL_002, ex.getMessageCode());
        verify(courseRepository, never()).save(any());
    }

    @Test
    @Order(110)
    @DisplayName("UTC10: price is 0 (Boundary)")
    void testCreateDraft_UTC10_PriceZero() {
        when(currentUserService.getCurrentUserId()).thenReturn(currentUserId);
        when(teacherProfileRepository.findByUserId(currentUserId)).thenReturn(Optional.of(teacherProfile));
        when(courseCategoryRepository.existsByCodeAndActiveTrue("Ngữ pháp tiếng Nhật")).thenReturn(true);
        when(courseRepository.save(any(Course.class))).thenAnswer(i -> i.getArgument(0));

        CreateCourseDraftRequest request = new CreateCourseDraftRequest(
                "Title", "Intro", JlptLevel.N3, "Ngữ pháp tiếng Nhật", "thumb", "out",
                BigDecimal.ZERO, "Đã có bằng JLPT N4", "Học viên mục tiêu thi đậu N3",
                List.of("Nắm vững Kanji N3", "Giao tiếp được với người bản xứ", "Thi đậu JLPT N3", "Đọc hiểu cơ bản", "Viết email"));

        CourseDraftResponse response = courseService.createDraft(request);

        assertNotNull(response);
        assertEquals(BigDecimal.ZERO, response.price());
        verify(courseRepository, times(1)).save(any(Course.class));
    }

    @Test
    @Order(111)
    @DisplayName("UTC11: learningGoals size is 4 (Boundary)")
    void testCreateDraft_UTC11_LearningGoalsSize4() {
        when(currentUserService.getCurrentUserId()).thenReturn(currentUserId);
        when(teacherProfileRepository.findByUserId(currentUserId)).thenReturn(Optional.of(teacherProfile));
        when(courseCategoryRepository.existsByCodeAndActiveTrue("Ngữ pháp tiếng Nhật")).thenReturn(true);
        when(courseRepository.save(any(Course.class))).thenAnswer(i -> i.getArgument(0));

        CreateCourseDraftRequest request = new CreateCourseDraftRequest(
                "Title", "Intro", JlptLevel.N3, "Ngữ pháp tiếng Nhật", "thumb", "out",
                BigDecimal.valueOf(499000), "Đã có bằng N4", "Target", List.of("G1", "G2", "G3", "G4"));

        CourseDraftResponse response = courseService.createDraft(request);

        assertNotNull(response);
        assertEquals(4, response.learningGoals().size());
        verify(courseRepository, times(1)).save(any(Course.class));
    }

    @Test
    @Order(112)
    @DisplayName("UTC12: learningGoals length is 160 (Boundary)")
    void testCreateDraft_UTC12_LearningGoalsLength160() {
        when(currentUserService.getCurrentUserId()).thenReturn(currentUserId);
        when(teacherProfileRepository.findByUserId(currentUserId)).thenReturn(Optional.of(teacherProfile));
        when(courseCategoryRepository.existsByCodeAndActiveTrue("Ngữ pháp tiếng Nhật")).thenReturn(true);
        when(courseRepository.save(any(Course.class))).thenAnswer(i -> i.getArgument(0));

        String exactGoal = "A".repeat(160);
        CreateCourseDraftRequest request = new CreateCourseDraftRequest(
                "Title", "Intro", JlptLevel.N3, "Ngữ pháp tiếng Nhật", "thumb", "out",
                BigDecimal.valueOf(499000), "Đã có bằng N4", "Target", List.of("G1", "G2", "G3", "G4", exactGoal));

        CourseDraftResponse response = courseService.createDraft(request);

        assertNotNull(response);
        verify(courseRepository, times(1)).save(any(Course.class));
    }

    @Test
    @Order(113)
    @DisplayName("UTC13: All Normal inputs - Success")
    void testCreateDraft_UTC13_Success() {
        when(currentUserService.getCurrentUserId()).thenReturn(currentUserId);
        when(teacherProfileRepository.findByUserId(currentUserId)).thenReturn(Optional.of(teacherProfile));
        when(courseCategoryRepository.existsByCodeAndActiveTrue("Ngữ pháp tiếng Nhật")).thenReturn(true);
        when(courseRepository.save(any(Course.class))).thenAnswer(i -> {
            Course c = i.getArgument(0);
            c.setId(UUID.randomUUID());
            return c;
        });

        CreateCourseDraftRequest request = createValidRequest();

        CourseDraftResponse response = courseService.createDraft(request);

        assertNotNull(response);
        assertEquals("Khóa học ngữ pháp N3", response.title());
        assertEquals("Ngữ pháp tiếng Nhật", response.category());
        assertEquals(5, response.learningGoals().size());
        verify(courseRepository, times(1)).save(any(Course.class));
    }

    // ==========================================
    // 2. updateDraft Tests (Order: 2xx)
    // ==========================================

    @Test
    @Order(201)
    @DisplayName("UTC01: Teacher KYC is NOT_SUBMITTED / PENDING")
    void testUpdateDraft_UTC01_KycNotApproved() {
        teacherProfile.setKycStatus(TeacherKycStatus.PENDING);
        when(currentUserService.getCurrentUserId()).thenReturn(currentUserId);
        when(teacherProfileRepository.findByUserId(currentUserId)).thenReturn(Optional.of(teacherProfile));

        CreateCourseDraftRequest request = createValidRequest();

        BusinessException ex = assertThrows(BusinessException.class, () -> courseService.updateDraft(draftId, request));
        assertEquals(MessageCodes.MSG_KYC_010, ex.getMessageCode());
    }

    @Test
    @Order(202)
    @DisplayName("UTC02: Draft not found or wrong owner")
    void testUpdateDraft_UTC02_DraftNotFound() {
        when(currentUserService.getCurrentUserId()).thenReturn(currentUserId);
        when(teacherProfileRepository.findByUserId(currentUserId)).thenReturn(Optional.of(teacherProfile));
        when(courseRepository.findByIdAndTeacher_IdAndStatus(draftId, teacherId, CourseStatus.DRAFT))
                .thenReturn(Optional.empty());

        CreateCourseDraftRequest request = createValidRequest();

        BusinessException ex = assertThrows(BusinessException.class, () -> courseService.updateDraft(draftId, request));
        assertEquals(MessageCodes.COMMON_NOT_FOUND, ex.getMessageCode());
    }

    @Test
    @Order(203)
    @DisplayName("UTC03: category is empty (Abnormal)")
    void testUpdateDraft_UTC03_CategoryEmpty() {
        when(currentUserService.getCurrentUserId()).thenReturn(currentUserId);
        when(teacherProfileRepository.findByUserId(currentUserId)).thenReturn(Optional.of(teacherProfile));
        when(courseRepository.findByIdAndTeacher_IdAndStatus(draftId, teacherId, CourseStatus.DRAFT))
                .thenReturn(Optional.of(createValidDraftCourse()));

        CreateCourseDraftRequest request = new CreateCourseDraftRequest(
                "Title", "Intro", JlptLevel.N3, "", "thumb", "out",
                BigDecimal.valueOf(200000), "Pre", "Target", List.of("G1", "G2", "G3", "G4", "G5"));

        BusinessException ex = assertThrows(BusinessException.class, () -> courseService.updateDraft(draftId, request));
        assertEquals(MessageCodes.MSG_COURSE_004, ex.getMessageCode());
    }

    @Test
    @Order(204)
    @DisplayName("UTC04: price is -1 (Abnormal)")
    void testUpdateDraft_UTC04_PriceNegative() {
        when(currentUserService.getCurrentUserId()).thenReturn(currentUserId);
        when(teacherProfileRepository.findByUserId(currentUserId)).thenReturn(Optional.of(teacherProfile));
        when(courseRepository.findByIdAndTeacher_IdAndStatus(draftId, teacherId, CourseStatus.DRAFT))
                .thenReturn(Optional.of(createValidDraftCourse()));
        when(courseCategoryRepository.existsByCodeAndActiveTrue("Từ vựng tiếng Nhật")).thenReturn(true);

        CreateCourseDraftRequest request = new CreateCourseDraftRequest(
                "Title", "Intro", JlptLevel.N3, "Từ vựng tiếng Nhật", "thumb", "out",
                BigDecimal.valueOf(-1), "Pre", "Target", List.of("G1", "G2", "G3", "G4", "G5"));

        BusinessException ex = assertThrows(BusinessException.class, () -> courseService.updateDraft(draftId, request));
        assertEquals(MessageCodes.MSG_COURSE_003, ex.getMessageCode());
    }

    @Test
    @Order(205)
    @DisplayName("UTC05: learningGoals size is 3 (Abnormal)")
    void testUpdateDraft_UTC05_LearningGoalsSize3() {
        when(currentUserService.getCurrentUserId()).thenReturn(currentUserId);
        when(teacherProfileRepository.findByUserId(currentUserId)).thenReturn(Optional.of(teacherProfile));
        when(courseRepository.findByIdAndTeacher_IdAndStatus(draftId, teacherId, CourseStatus.DRAFT))
                .thenReturn(Optional.of(createValidDraftCourse()));
        when(courseCategoryRepository.existsByCodeAndActiveTrue("Từ vựng tiếng Nhật")).thenReturn(true);

        CreateCourseDraftRequest request = new CreateCourseDraftRequest(
                "Title", "Intro", JlptLevel.N3, "Từ vựng tiếng Nhật", "thumb", "out",
                BigDecimal.valueOf(200000), "Pre", "Target", List.of("G1", "G2", "G3"));

        BusinessException ex = assertThrows(BusinessException.class, () -> courseService.updateDraft(draftId, request));
        assertEquals(MessageCodes.MSG_GOAL_001, ex.getMessageCode());
    }

    @Test
    @Order(206)
    @DisplayName("UTC06: learningGoals length is 161 (Abnormal)")
    void testUpdateDraft_UTC06_LearningGoalsLength161() {
        when(currentUserService.getCurrentUserId()).thenReturn(currentUserId);
        when(teacherProfileRepository.findByUserId(currentUserId)).thenReturn(Optional.of(teacherProfile));
        when(courseRepository.findByIdAndTeacher_IdAndStatus(draftId, teacherId, CourseStatus.DRAFT))
                .thenReturn(Optional.of(createValidDraftCourse()));
        when(courseCategoryRepository.existsByCodeAndActiveTrue("Từ vựng tiếng Nhật")).thenReturn(true);

        String tooLongGoal = "A".repeat(161);
        CreateCourseDraftRequest request = new CreateCourseDraftRequest(
                "Title", "Intro", JlptLevel.N3, "Từ vựng tiếng Nhật", "thumb", "out",
                BigDecimal.valueOf(200000), "Pre", "Target", List.of("G1", "G2", "G3", "G4", tooLongGoal));

        BusinessException ex = assertThrows(BusinessException.class, () -> courseService.updateDraft(draftId, request));
        assertEquals(MessageCodes.MSG_GOAL_002, ex.getMessageCode());
    }

    @Test
    @Order(207)
    @DisplayName("UTC07: price is 0 (Boundary)")
    void testUpdateDraft_UTC07_PriceZero() {
        when(currentUserService.getCurrentUserId()).thenReturn(currentUserId);
        when(teacherProfileRepository.findByUserId(currentUserId)).thenReturn(Optional.of(teacherProfile));
        Course course = createValidDraftCourse();
        when(courseRepository.findByIdAndTeacher_IdAndStatus(draftId, teacherId, CourseStatus.DRAFT))
                .thenReturn(Optional.of(course));
        when(courseCategoryRepository.existsByCodeAndActiveTrue("Từ vựng tiếng Nhật")).thenReturn(true);

        CreateCourseDraftRequest request = new CreateCourseDraftRequest(
                "Title", "Intro", JlptLevel.N3, "Từ vựng tiếng Nhật", "thumb", "out",
                BigDecimal.ZERO, "Pre", "Target", List.of("G1", "G2", "G3", "G4", "G5"));

        CourseDraftResponse response = courseService.updateDraft(draftId, request);

        assertEquals(BigDecimal.ZERO, response.price());
    }

    @Test
    @Order(208)
    @DisplayName("UTC08: learningGoals size is 4 (Boundary)")
    void testUpdateDraft_UTC08_LearningGoalsSize4() {
        when(currentUserService.getCurrentUserId()).thenReturn(currentUserId);
        when(teacherProfileRepository.findByUserId(currentUserId)).thenReturn(Optional.of(teacherProfile));
        Course course = createValidDraftCourse();
        when(courseRepository.findByIdAndTeacher_IdAndStatus(draftId, teacherId, CourseStatus.DRAFT))
                .thenReturn(Optional.of(course));
        when(courseCategoryRepository.existsByCodeAndActiveTrue("Từ vựng tiếng Nhật")).thenReturn(true);

        CreateCourseDraftRequest request = new CreateCourseDraftRequest(
                "Title", "Intro", JlptLevel.N3, "Từ vựng tiếng Nhật", "thumb", "out",
                BigDecimal.valueOf(200000), "Pre", "Target", List.of("G1", "G2", "G3", "G4"));

        CourseDraftResponse response = courseService.updateDraft(draftId, request);

        assertEquals(4, response.learningGoals().size());
    }

    @Test
    @Order(209)
    @DisplayName("UTC09: learningGoals length is 160 (Boundary)")
    void testUpdateDraft_UTC09_LearningGoalsLength160() {
        when(currentUserService.getCurrentUserId()).thenReturn(currentUserId);
        when(teacherProfileRepository.findByUserId(currentUserId)).thenReturn(Optional.of(teacherProfile));
        Course course = createValidDraftCourse();
        when(courseRepository.findByIdAndTeacher_IdAndStatus(draftId, teacherId, CourseStatus.DRAFT))
                .thenReturn(Optional.of(course));
        when(courseCategoryRepository.existsByCodeAndActiveTrue("Từ vựng tiếng Nhật")).thenReturn(true);

        String exactGoal = "A".repeat(160);
        CreateCourseDraftRequest request = new CreateCourseDraftRequest(
                "Title", "Intro", JlptLevel.N3, "Từ vựng tiếng Nhật", "thumb", "out",
                BigDecimal.valueOf(200000), "Pre", "Target", List.of("G1", "G2", "G3", "G4", exactGoal));

        CourseDraftResponse response = courseService.updateDraft(draftId, request);

        assertNotNull(response);
    }

    @Test
    @Order(210)
    @DisplayName("UTC10: All Normal inputs - Success")
    void testUpdateDraft_UTC10_Success() {
        when(currentUserService.getCurrentUserId()).thenReturn(currentUserId);
        when(teacherProfileRepository.findByUserId(currentUserId)).thenReturn(Optional.of(teacherProfile));
        Course course = createValidDraftCourse();
        when(courseRepository.findByIdAndTeacher_IdAndStatus(draftId, teacherId, CourseStatus.DRAFT))
                .thenReturn(Optional.of(course));
        when(courseCategoryRepository.existsByCodeAndActiveTrue("Từ vựng tiếng Nhật")).thenReturn(true);

        CreateCourseDraftRequest request = new CreateCourseDraftRequest(
                "Khóa học cập nhật", "Intro", JlptLevel.N3, "Từ vựng tiếng Nhật", "thumb", "out",
                BigDecimal.valueOf(200000), "Pre", "Target", List.of("G1", "G2", "G3", "G4", "G5"));

        CourseDraftResponse response = courseService.updateDraft(draftId, request);

        assertEquals("Khóa học cập nhật", response.title());
        assertEquals("Từ vựng tiếng Nhật", response.category());
    }

    // ==========================================
    // 3. listMyDrafts Tests (Order: 3xx)
    // ==========================================

    @Test
    @Order(301)
    @DisplayName("UTC01: Teacher KYC is NOT_SUBMITTED / PENDING")
    void testListMyDrafts_UTC01_KycNotApproved() {
        teacherProfile.setKycStatus(TeacherKycStatus.PENDING);
        when(currentUserService.getCurrentUserId()).thenReturn(currentUserId);
        when(teacherProfileRepository.findByUserId(currentUserId)).thenReturn(Optional.of(teacherProfile));

        BusinessException ex = assertThrows(BusinessException.class, () -> courseService.listMyDrafts());
        assertEquals(MessageCodes.MSG_KYC_010, ex.getMessageCode());
    }

    @Test
    @Order(302)
    @DisplayName("UTC02: List successfully")
    void testListMyDrafts_UTC02_Success() {
        when(currentUserService.getCurrentUserId()).thenReturn(currentUserId);
        when(teacherProfileRepository.findByUserId(currentUserId)).thenReturn(Optional.of(teacherProfile));
        when(courseRepository.findByTeacher_IdAndStatusOrderByCreatedAtDesc(teacherId, CourseStatus.DRAFT))
                .thenReturn(List.of(createValidDraftCourse()));

        List<CourseDraftResponse> responses = courseService.listMyDrafts();

        assertEquals(1, responses.size());
        assertEquals("Khóa học ngữ pháp N3", responses.get(0).title());
    }

    // ==========================================
    // 4. deleteDraft Tests (Order: 4xx)
    // ==========================================

    @Test
    @Order(401)
    @DisplayName("UTC01: Teacher KYC is NOT_SUBMITTED / PENDING")
    void testDeleteDraft_UTC01_KycNotApproved() {
        teacherProfile.setKycStatus(TeacherKycStatus.PENDING);
        when(currentUserService.getCurrentUserId()).thenReturn(currentUserId);
        when(teacherProfileRepository.findByUserId(currentUserId)).thenReturn(Optional.of(teacherProfile));

        BusinessException ex = assertThrows(BusinessException.class, () -> courseService.deleteDraft(draftId));
        assertEquals(MessageCodes.MSG_KYC_010, ex.getMessageCode());
    }

    @Test
    @Order(402)
    @DisplayName("UTC02: Draft not found or wrong owner")
    void testDeleteDraft_UTC02_DraftNotFound() {
        when(currentUserService.getCurrentUserId()).thenReturn(currentUserId);
        when(teacherProfileRepository.findByUserId(currentUserId)).thenReturn(Optional.of(teacherProfile));
        when(courseRepository.findByIdAndTeacher_IdAndStatus(draftId, teacherId, CourseStatus.DRAFT))
                .thenReturn(Optional.empty());

        BusinessException ex = assertThrows(BusinessException.class, () -> courseService.deleteDraft(draftId));
        assertEquals(MessageCodes.COMMON_NOT_FOUND, ex.getMessageCode());
    }

    @Test
    @Order(403)
    @DisplayName("UTC03: Delete successfully")
    void testDeleteDraft_UTC03_Success() {
        when(currentUserService.getCurrentUserId()).thenReturn(currentUserId);
        when(teacherProfileRepository.findByUserId(currentUserId)).thenReturn(Optional.of(teacherProfile));
        Course course = createValidDraftCourse();
        when(courseRepository.findByIdAndTeacher_IdAndStatus(draftId, teacherId, CourseStatus.DRAFT))
                .thenReturn(Optional.of(course));

        courseService.deleteDraft(draftId);

        verify(courseRepository, times(1)).delete(course);
    }
}
