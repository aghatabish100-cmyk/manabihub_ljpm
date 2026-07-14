package com.manabihub.course.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.manabihub.common.constants.MessageCodes;
import com.manabihub.common.exception.BusinessException;
import com.manabihub.course.dto.request.FlashcardItemRequest;
import com.manabihub.course.dto.request.LessonBlockRequest;
import com.manabihub.course.dto.request.QuizQuestionRequest;
import com.manabihub.course.dto.request.ReorderRequest;
import com.manabihub.course.dto.response.CourseBuilderResponse;
import com.manabihub.course.entity.Course;
import com.manabihub.course.entity.CourseModule;
import com.manabihub.course.entity.LessonBlock;
import com.manabihub.course.enums.CourseStatus;
import com.manabihub.course.enums.LessonBlockType;
import com.manabihub.course.repository.CourseModuleRepository;
import com.manabihub.course.repository.CourseRepository;
import com.manabihub.course.repository.LessonBlockRepository;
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
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class CourseBuilderServiceImplTest {

    @Mock private CourseRepository courseRepository;
    @Mock private CourseModuleRepository courseModuleRepository;
    @Mock private LessonBlockRepository lessonBlockRepository;
    @Mock private TeacherProfileRepository teacherProfileRepository;
    @Mock private CurrentUserService currentUserService;
    @Spy private ObjectMapper objectMapper = new ObjectMapper();

    @InjectMocks
    private CourseBuilderServiceImpl courseBuilderService;

    private UUID currentUserId;
    private UUID teacherId;
    private UUID draftId;
    private UUID moduleId;
    private UUID blockId;
    private TeacherProfile teacherProfile;
    private Course course;
    private CourseModule courseModule;
    private LessonBlock lessonBlock;

    @BeforeEach
    void setUp() {
        currentUserId = UUID.randomUUID();
        teacherId = UUID.randomUUID();
        draftId = UUID.randomUUID();
        moduleId = UUID.randomUUID();
        blockId = UUID.randomUUID();

        teacherProfile = new TeacherProfile();
        teacherProfile.setId(teacherId);
        teacherProfile.setKycStatus(TeacherKycStatus.APPROVED);
        teacherProfile.setCanPublishCourse(true);

        courseModule = CourseModule.builder().id(moduleId).title("Module 1").blocks(new ArrayList<>()).build();
        course = Course.builder().id(draftId).status(CourseStatus.DRAFT).teacher(teacherProfile).modules(new ArrayList<>()).build();
        course.addModule(courseModule);

        lessonBlock = LessonBlock.builder().id(blockId).type(LessonBlockType.VIDEO).title("Video 1").durationMinutes(5).module(courseModule).build();
    }

    private void mockKycPending() {
        teacherProfile.setKycStatus(TeacherKycStatus.PENDING);
        when(currentUserService.getCurrentUserId()).thenReturn(currentUserId);
        when(teacherProfileRepository.findByUserId(currentUserId)).thenReturn(Optional.of(teacherProfile));
    }

    private void mockValidCourseAndModule() {
        when(currentUserService.getCurrentUserId()).thenReturn(currentUserId);
        when(teacherProfileRepository.findByUserId(currentUserId)).thenReturn(Optional.of(teacherProfile));
        when(courseRepository.findByIdAndTeacher_IdAndStatus(draftId, teacherId, CourseStatus.DRAFT)).thenReturn(Optional.of(course));
    }

    private LessonBlockRequest createVideoRequest(Integer durationMinutes) {
        return new LessonBlockRequest(LessonBlockType.VIDEO, "Title", "Content", "https://youtube.com/xyz", durationMinutes, null, null, null, null, null, null, null);
    }

    private LessonBlockRequest createTextRequest(String content) {
        return new LessonBlockRequest(LessonBlockType.TEXT, "Title", content, null, null, null, null, null, null, null, null, null);
    }

    private LessonBlockRequest createQuizRequest(String answer, List<String> options) {
        List<QuizQuestionRequest> items = List.of(new QuizQuestionRequest("Question", options, answer));
        return new LessonBlockRequest(LessonBlockType.QUIZ, "Title", null, null, null, null, null, null, items, null, null, null);
    }

    private LessonBlockRequest createFlashcardRequest(List<FlashcardItemRequest> flashcards) {
        return new LessonBlockRequest(LessonBlockType.FLASHCARD, "Title", null, null, null, null, null, null, null, flashcards, null, null);
    }

    private LessonBlockRequest createWritingRequest(String prompt, String rubric) {
        return new LessonBlockRequest(LessonBlockType.WRITING, "Title", null, null, null, null, null, null, null, null, prompt, rubric);
    }

    // ==========================================
    // 1. createBlock Tests (Order: 1xx)
    // ==========================================

    @Test
    @Order(101)
    @DisplayName("UTC01: Teacher KYC NOT_SUBMITTED / PENDING")
    void testCreateBlock_UTC01_KycNotApproved() {
        mockKycPending();
        BusinessException ex = assertThrows(BusinessException.class, () -> courseBuilderService.createBlock(draftId, moduleId, createVideoRequest(10)));
        assertEquals(MessageCodes.MSG_KYC_010, ex.getMessageCode());
    }

    @Test
    @Order(102)
    @DisplayName("UTC02: Draft NOT FOUND")
    void testCreateBlock_UTC02_DraftNotFound() {
        when(currentUserService.getCurrentUserId()).thenReturn(currentUserId);
        when(teacherProfileRepository.findByUserId(currentUserId)).thenReturn(Optional.of(teacherProfile));
        when(courseRepository.findByIdAndTeacher_IdAndStatus(draftId, teacherId, CourseStatus.DRAFT)).thenReturn(Optional.empty());

        BusinessException ex = assertThrows(BusinessException.class, () -> courseBuilderService.createBlock(draftId, moduleId, createVideoRequest(10)));
        assertEquals(MessageCodes.COURSE_NOT_FOUND, ex.getMessageCode());
    }

    @Test
    @Order(103)
    @DisplayName("UTC03: Module NOT FOUND")
    void testCreateBlock_UTC03_ModuleNotFound() {
        mockValidCourseAndModule();
        BusinessException ex = assertThrows(BusinessException.class, () -> courseBuilderService.createBlock(draftId, UUID.randomUUID(), createVideoRequest(10)));
        assertEquals(MessageCodes.CONTENT_NOT_FOUND, ex.getMessageCode());
    }

    @Test
    @Order(104)
    @DisplayName("UTC04: No Knowledge Block Exists before Practice Block")
    void testCreateBlock_UTC04_NoKnowledgeBlock() {
        mockValidCourseAndModule();
        // courseModule is empty
        BusinessException ex = assertThrows(BusinessException.class, () -> courseBuilderService.createBlock(draftId, moduleId, createQuizRequest("A", List.of("A", "B", "C", "D"))));
        assertEquals(MessageCodes.VALIDATION_FAILED, ex.getMessageCode());
    }

    @Test
    @Order(105)
    @DisplayName("UTC05: VIDEO duration 10 (Normal)")
    void testCreateBlock_UTC05_Video10() {
        mockValidCourseAndModule();
        CourseBuilderResponse response = courseBuilderService.createBlock(draftId, moduleId, createVideoRequest(10));
        assertTrue(response.validationWarnings().isEmpty());
    }

    @Test
    @Order(106)
    @DisplayName("UTC06: VIDEO duration 15 (Boundary)")
    void testCreateBlock_UTC06_Video15() {
        mockValidCourseAndModule();
        CourseBuilderResponse response = courseBuilderService.createBlock(draftId, moduleId, createVideoRequest(15));
        assertTrue(response.validationWarnings().isEmpty());
    }

    @Test
    @Order(107)
    @DisplayName("UTC07: VIDEO duration 16 (Boundary - Requires Interaction)")
    void testCreateBlock_UTC07_Video16_Warning() {
        mockValidCourseAndModule();
        CourseBuilderResponse response = courseBuilderService.createBlock(draftId, moduleId, createVideoRequest(16));
        assertEquals(1, response.validationWarnings().size());
        assertTrue(response.validationWarnings().get(0).contains("dài hơn 15 phút nhưng chưa có bài tập tương tác ngay sau"));
    }

    @Test
    @Order(108)
    @DisplayName("UTC08: VIDEO duration 0 (Abnormal)")
    void testCreateBlock_UTC08_Video0() {
        mockValidCourseAndModule();
        BusinessException ex = assertThrows(BusinessException.class, () -> courseBuilderService.createBlock(draftId, moduleId, createVideoRequest(0)));
        assertEquals(MessageCodes.VALIDATION_FAILED, ex.getMessageCode());
    }

    @Test
    @Order(109)
    @DisplayName("UTC09: TEXT content 'Nội dung' (Normal)")
    void testCreateBlock_UTC09_TextNormal() {
        mockValidCourseAndModule();
        CourseBuilderResponse response = courseBuilderService.createBlock(draftId, moduleId, createTextRequest("Nội dung"));
        assertTrue(response.validationWarnings().isEmpty());
    }

    @Test
    @Order(110)
    @DisplayName("UTC10: TEXT content empty (Abnormal)")
    void testCreateBlock_UTC10_TextEmpty() {
        mockValidCourseAndModule();
        BusinessException ex = assertThrows(BusinessException.class, () -> courseBuilderService.createBlock(draftId, moduleId, createTextRequest("")));
        assertEquals(MessageCodes.VALIDATION_FAILED, ex.getMessageCode());
    }

    @Test
    @Order(111)
    @DisplayName("UTC11: QUIZ answer A, 4 options (Normal)")
    void testCreateBlock_UTC11_QuizNormal() {
        mockValidCourseAndModule();
        courseModule.addBlock(lessonBlock); // Add knowledge block
        CourseBuilderResponse response = courseBuilderService.createBlock(draftId, moduleId, createQuizRequest("A", List.of("A", "B", "C", "D")));
        assertTrue(response.validationWarnings().isEmpty());
    }

    @Test
    @Order(112)
    @DisplayName("UTC12: QUIZ empty answer, 4 options (Abnormal)")
    void testCreateBlock_UTC12_QuizEmptyAnswer() {
        mockValidCourseAndModule();
        courseModule.addBlock(lessonBlock); // Add knowledge block
        BusinessException ex = assertThrows(BusinessException.class, () -> courseBuilderService.createBlock(draftId, moduleId, createQuizRequest("", List.of("A", "B", "C", "D"))));
        assertEquals(MessageCodes.MSG_COURSE_013, ex.getMessageCode());
    }

    @Test
    @Order(113)
    @DisplayName("UTC13: QUIZ answer A, 2 options (Boundary)")
    void testCreateBlock_UTC13_Quiz2Options() {
        mockValidCourseAndModule();
        courseModule.addBlock(lessonBlock); // Add knowledge block
        CourseBuilderResponse response = courseBuilderService.createBlock(draftId, moduleId, createQuizRequest("A", List.of("A", "B")));
        assertTrue(response.validationWarnings().isEmpty());
    }

    @Test
    @Order(114)
    @DisplayName("UTC14: QUIZ answer A, 1 option (Abnormal)")
    void testCreateBlock_UTC14_Quiz1Option() {
        mockValidCourseAndModule();
        courseModule.addBlock(lessonBlock); // Add knowledge block
        BusinessException ex = assertThrows(BusinessException.class, () -> courseBuilderService.createBlock(draftId, moduleId, createQuizRequest("A", List.of("A"))));
        assertEquals(MessageCodes.VALIDATION_FAILED, ex.getMessageCode());
    }

    @Test
    @Order(115)
    @DisplayName("UTC15: FLASHCARD 2 unique items (Normal)")
    void testCreateBlock_UTC15_FlashcardNormal() {
        mockValidCourseAndModule();
        courseModule.addBlock(lessonBlock); // Add knowledge block
        List<FlashcardItemRequest> cards = List.of(new FlashcardItemRequest("Front 1", "Back 1"), new FlashcardItemRequest("Front 2", "Back 2"));
        CourseBuilderResponse response = courseBuilderService.createBlock(draftId, moduleId, createFlashcardRequest(cards));
        assertTrue(response.validationWarnings().isEmpty());
    }

    @Test
    @Order(116)
    @DisplayName("UTC16: FLASHCARD 2 duplicated items (Abnormal)")
    void testCreateBlock_UTC16_FlashcardDuplicate() {
        mockValidCourseAndModule();
        courseModule.addBlock(lessonBlock); // Add knowledge block
        List<FlashcardItemRequest> cards = List.of(new FlashcardItemRequest("Front 1", "Back 1"), new FlashcardItemRequest("Front 1", "Back 2"));
        BusinessException ex = assertThrows(BusinessException.class, () -> courseBuilderService.createBlock(draftId, moduleId, createFlashcardRequest(cards)));
        assertEquals(MessageCodes.MSG_COURSE_010, ex.getMessageCode());
    }

    @Test
    @Order(117)
    @DisplayName("UTC17: FLASHCARD Empty list (Abnormal)")
    void testCreateBlock_UTC17_FlashcardEmpty() {
        mockValidCourseAndModule();
        courseModule.addBlock(lessonBlock); // Add knowledge block
        BusinessException ex = assertThrows(BusinessException.class, () -> courseBuilderService.createBlock(draftId, moduleId, createFlashcardRequest(List.of())));
        assertEquals(MessageCodes.VALIDATION_FAILED, ex.getMessageCode());
    }

    @Test
    @Order(118)
    @DisplayName("UTC18: WRITING Rubric provided (Normal)")
    void testCreateBlock_UTC18_WritingNormal() {
        mockValidCourseAndModule();
        courseModule.addBlock(lessonBlock); // Add knowledge block
        CourseBuilderResponse response = courseBuilderService.createBlock(draftId, moduleId, createWritingRequest("Prompt", "Rubric"));
        assertTrue(response.validationWarnings().isEmpty());
    }

    @Test
    @Order(119)
    @DisplayName("UTC19: WRITING Rubric empty (Abnormal)")
    void testCreateBlock_UTC19_WritingEmptyRubric() {
        mockValidCourseAndModule();
        courseModule.addBlock(lessonBlock); // Add knowledge block
        BusinessException ex = assertThrows(BusinessException.class, () -> courseBuilderService.createBlock(draftId, moduleId, createWritingRequest("Prompt", "")));
        assertEquals(MessageCodes.MSG_WRITE_005, ex.getMessageCode());
    }

    // ==========================================
    // 2. updateBlock Tests (Order: 2xx)
    // ==========================================

    @Test
    @Order(201)
    @DisplayName("UTC01: Teacher KYC NOT_SUBMITTED / PENDING")
    void testUpdateBlock_UTC01_KycNotApproved() {
        mockKycPending();
        BusinessException ex = assertThrows(BusinessException.class, () -> courseBuilderService.updateBlock(draftId, moduleId, blockId, createVideoRequest(10)));
        assertEquals(MessageCodes.MSG_KYC_010, ex.getMessageCode());
    }

    @Test
    @Order(202)
    @DisplayName("UTC02: Draft NOT FOUND")
    void testUpdateBlock_UTC02_DraftNotFound() {
        when(currentUserService.getCurrentUserId()).thenReturn(currentUserId);
        when(teacherProfileRepository.findByUserId(currentUserId)).thenReturn(Optional.of(teacherProfile));
        when(courseRepository.findByIdAndTeacher_IdAndStatus(draftId, teacherId, CourseStatus.DRAFT)).thenReturn(Optional.empty());

        BusinessException ex = assertThrows(BusinessException.class, () -> courseBuilderService.updateBlock(draftId, moduleId, blockId, createVideoRequest(10)));
        assertEquals(MessageCodes.COURSE_NOT_FOUND, ex.getMessageCode());
    }

    @Test
    @Order(203)
    @DisplayName("UTC03: Module NOT FOUND")
    void testUpdateBlock_UTC03_ModuleNotFound() {
        mockValidCourseAndModule();
        BusinessException ex = assertThrows(BusinessException.class, () -> courseBuilderService.updateBlock(draftId, UUID.randomUUID(), blockId, createVideoRequest(10)));
        assertEquals(MessageCodes.CONTENT_NOT_FOUND, ex.getMessageCode());
    }

    @Test
    @Order(204)
    @DisplayName("UTC04: Block NOT FOUND")
    void testUpdateBlock_UTC04_BlockNotFound() {
        mockValidCourseAndModule();
        BusinessException ex = assertThrows(BusinessException.class, () -> courseBuilderService.updateBlock(draftId, moduleId, UUID.randomUUID(), createVideoRequest(10)));
        assertEquals(MessageCodes.CONTENT_NOT_FOUND, ex.getMessageCode());
    }

    @Test
    @Order(205)
    @DisplayName("UTC05: No Knowledge Block Exists before Practice Block")
    void testUpdateBlock_UTC05_NoKnowledgeBlock() {
        mockValidCourseAndModule();
        courseModule.addBlock(lessonBlock); // Video block is the one being updated to Practice
        BusinessException ex = assertThrows(BusinessException.class, () -> courseBuilderService.updateBlock(draftId, moduleId, blockId, createQuizRequest("A", List.of("A", "B", "C", "D"))));
        assertEquals(MessageCodes.VALIDATION_FAILED, ex.getMessageCode());
    }

    @Test
    @Order(206)
    @DisplayName("UTC06: VIDEO duration 10 (Normal)")
    void testUpdateBlock_UTC06_Video10() {
        mockValidCourseAndModule();
        courseModule.addBlock(lessonBlock);
        CourseBuilderResponse response = courseBuilderService.updateBlock(draftId, moduleId, blockId, createVideoRequest(10));
        assertTrue(response.validationWarnings().isEmpty());
    }

    @Test
    @Order(207)
    @DisplayName("UTC07: VIDEO duration 15 (Boundary)")
    void testUpdateBlock_UTC07_Video15() {
        mockValidCourseAndModule();
        courseModule.addBlock(lessonBlock);
        CourseBuilderResponse response = courseBuilderService.updateBlock(draftId, moduleId, blockId, createVideoRequest(15));
        assertTrue(response.validationWarnings().isEmpty());
    }

    @Test
    @Order(208)
    @DisplayName("UTC08: VIDEO duration 16 (Boundary - Requires Interaction)")
    void testUpdateBlock_UTC08_Video16_Warning() {
        mockValidCourseAndModule();
        courseModule.addBlock(lessonBlock);
        CourseBuilderResponse response = courseBuilderService.updateBlock(draftId, moduleId, blockId, createVideoRequest(16));
        assertEquals(1, response.validationWarnings().size());
        assertTrue(response.validationWarnings().get(0).contains("dài hơn 15 phút nhưng chưa có bài tập tương tác ngay sau"));
    }

    @Test
    @Order(209)
    @DisplayName("UTC09: VIDEO duration 0 (Abnormal)")
    void testUpdateBlock_UTC09_Video0() {
        mockValidCourseAndModule();
        courseModule.addBlock(lessonBlock);
        BusinessException ex = assertThrows(BusinessException.class, () -> courseBuilderService.updateBlock(draftId, moduleId, blockId, createVideoRequest(0)));
        assertEquals(MessageCodes.VALIDATION_FAILED, ex.getMessageCode());
    }

    @Test
    @Order(210)
    @DisplayName("UTC10: TEXT content 'Nội dung' (Normal)")
    void testUpdateBlock_UTC10_TextNormal() {
        mockValidCourseAndModule();
        courseModule.addBlock(lessonBlock);
        CourseBuilderResponse response = courseBuilderService.updateBlock(draftId, moduleId, blockId, createTextRequest("Nội dung"));
        assertTrue(response.validationWarnings().isEmpty());
    }

    @Test
    @Order(211)
    @DisplayName("UTC11: TEXT content empty (Abnormal)")
    void testUpdateBlock_UTC11_TextEmpty() {
        mockValidCourseAndModule();
        courseModule.addBlock(lessonBlock);
        BusinessException ex = assertThrows(BusinessException.class, () -> courseBuilderService.updateBlock(draftId, moduleId, blockId, createTextRequest("")));
        assertEquals(MessageCodes.VALIDATION_FAILED, ex.getMessageCode());
    }

    @Test
    @Order(212)
    @DisplayName("UTC12: QUIZ answer A, 4 options (Normal)")
    void testUpdateBlock_UTC12_QuizNormal() {
        mockValidCourseAndModule();
        LessonBlock textBlock = LessonBlock.builder().id(UUID.randomUUID()).type(LessonBlockType.TEXT).module(courseModule).build();
        courseModule.addBlock(textBlock);
        courseModule.addBlock(lessonBlock); // lessonBlock is updated to Quiz
        CourseBuilderResponse response = courseBuilderService.updateBlock(draftId, moduleId, blockId, createQuizRequest("A", List.of("A", "B", "C", "D")));
        assertTrue(response.validationWarnings().isEmpty());
    }

    @Test
    @Order(213)
    @DisplayName("UTC13: QUIZ empty answer, 4 options (Abnormal)")
    void testUpdateBlock_UTC13_QuizEmptyAnswer() {
        mockValidCourseAndModule();
        LessonBlock textBlock = LessonBlock.builder().id(UUID.randomUUID()).type(LessonBlockType.TEXT).module(courseModule).build();
        courseModule.addBlock(textBlock);
        courseModule.addBlock(lessonBlock);
        BusinessException ex = assertThrows(BusinessException.class, () -> courseBuilderService.updateBlock(draftId, moduleId, blockId, createQuizRequest("", List.of("A", "B", "C", "D"))));
        assertEquals(MessageCodes.MSG_COURSE_013, ex.getMessageCode());
    }

    @Test
    @Order(214)
    @DisplayName("UTC14: QUIZ answer A, 2 options (Boundary)")
    void testUpdateBlock_UTC14_Quiz2Options() {
        mockValidCourseAndModule();
        LessonBlock textBlock = LessonBlock.builder().id(UUID.randomUUID()).type(LessonBlockType.TEXT).module(courseModule).build();
        courseModule.addBlock(textBlock);
        courseModule.addBlock(lessonBlock);
        CourseBuilderResponse response = courseBuilderService.updateBlock(draftId, moduleId, blockId, createQuizRequest("A", List.of("A", "B")));
        assertTrue(response.validationWarnings().isEmpty());
    }

    @Test
    @Order(215)
    @DisplayName("UTC15: QUIZ answer A, 1 option (Abnormal)")
    void testUpdateBlock_UTC15_Quiz1Option() {
        mockValidCourseAndModule();
        LessonBlock textBlock = LessonBlock.builder().id(UUID.randomUUID()).type(LessonBlockType.TEXT).module(courseModule).build();
        courseModule.addBlock(textBlock);
        courseModule.addBlock(lessonBlock);
        BusinessException ex = assertThrows(BusinessException.class, () -> courseBuilderService.updateBlock(draftId, moduleId, blockId, createQuizRequest("A", List.of("A"))));
        assertEquals(MessageCodes.VALIDATION_FAILED, ex.getMessageCode());
    }

    @Test
    @Order(216)
    @DisplayName("UTC16: FLASHCARD 2 unique items (Normal)")
    void testUpdateBlock_UTC16_FlashcardNormal() {
        mockValidCourseAndModule();
        LessonBlock textBlock = LessonBlock.builder().id(UUID.randomUUID()).type(LessonBlockType.TEXT).module(courseModule).build();
        courseModule.addBlock(textBlock);
        courseModule.addBlock(lessonBlock);
        List<FlashcardItemRequest> cards = List.of(new FlashcardItemRequest("Front 1", "Back 1"), new FlashcardItemRequest("Front 2", "Back 2"));
        CourseBuilderResponse response = courseBuilderService.updateBlock(draftId, moduleId, blockId, createFlashcardRequest(cards));
        assertTrue(response.validationWarnings().isEmpty());
    }

    @Test
    @Order(217)
    @DisplayName("UTC17: FLASHCARD 2 duplicated items (Abnormal)")
    void testUpdateBlock_UTC17_FlashcardDuplicate() {
        mockValidCourseAndModule();
        LessonBlock textBlock = LessonBlock.builder().id(UUID.randomUUID()).type(LessonBlockType.TEXT).module(courseModule).build();
        courseModule.addBlock(textBlock);
        courseModule.addBlock(lessonBlock);
        List<FlashcardItemRequest> cards = List.of(new FlashcardItemRequest("Front 1", "Back 1"), new FlashcardItemRequest("Front 1", "Back 2"));
        BusinessException ex = assertThrows(BusinessException.class, () -> courseBuilderService.updateBlock(draftId, moduleId, blockId, createFlashcardRequest(cards)));
        assertEquals(MessageCodes.MSG_COURSE_010, ex.getMessageCode());
    }

    @Test
    @Order(218)
    @DisplayName("UTC18: FLASHCARD Empty list (Abnormal)")
    void testUpdateBlock_UTC18_FlashcardEmpty() {
        mockValidCourseAndModule();
        LessonBlock textBlock = LessonBlock.builder().id(UUID.randomUUID()).type(LessonBlockType.TEXT).module(courseModule).build();
        courseModule.addBlock(textBlock);
        courseModule.addBlock(lessonBlock);
        BusinessException ex = assertThrows(BusinessException.class, () -> courseBuilderService.updateBlock(draftId, moduleId, blockId, createFlashcardRequest(List.of())));
        assertEquals(MessageCodes.VALIDATION_FAILED, ex.getMessageCode());
    }

    @Test
    @Order(219)
    @DisplayName("UTC19: WRITING Rubric provided (Normal)")
    void testUpdateBlock_UTC19_WritingNormal() {
        mockValidCourseAndModule();
        LessonBlock textBlock = LessonBlock.builder().id(UUID.randomUUID()).type(LessonBlockType.TEXT).module(courseModule).build();
        courseModule.addBlock(textBlock);
        courseModule.addBlock(lessonBlock);
        CourseBuilderResponse response = courseBuilderService.updateBlock(draftId, moduleId, blockId, createWritingRequest("Prompt", "Rubric"));
        assertTrue(response.validationWarnings().isEmpty());
    }

    @Test
    @Order(220)
    @DisplayName("UTC20: WRITING Rubric empty (Abnormal)")
    void testUpdateBlock_UTC20_WritingEmptyRubric() {
        mockValidCourseAndModule();
        LessonBlock textBlock = LessonBlock.builder().id(UUID.randomUUID()).type(LessonBlockType.TEXT).module(courseModule).build();
        courseModule.addBlock(textBlock);
        courseModule.addBlock(lessonBlock);
        BusinessException ex = assertThrows(BusinessException.class, () -> courseBuilderService.updateBlock(draftId, moduleId, blockId, createWritingRequest("Prompt", "")));
        assertEquals(MessageCodes.MSG_WRITE_005, ex.getMessageCode());
    }

    // ==========================================
    // 3. deleteBlock Tests (Order: 3xx)
    // ==========================================

    @Test
    @Order(301)
    @DisplayName("UTC01: Teacher KYC NOT_SUBMITTED / PENDING")
    void testDeleteBlock_UTC01_KycNotApproved() {
        mockKycPending();
        BusinessException ex = assertThrows(BusinessException.class, () -> courseBuilderService.deleteBlock(draftId, moduleId, blockId));
        assertEquals(MessageCodes.MSG_KYC_010, ex.getMessageCode());
    }

    @Test
    @Order(302)
    @DisplayName("UTC02: Draft NOT FOUND")
    void testDeleteBlock_UTC02_DraftNotFound() {
        when(currentUserService.getCurrentUserId()).thenReturn(currentUserId);
        when(teacherProfileRepository.findByUserId(currentUserId)).thenReturn(Optional.of(teacherProfile));
        when(courseRepository.findByIdAndTeacher_IdAndStatus(draftId, teacherId, CourseStatus.DRAFT)).thenReturn(Optional.empty());

        BusinessException ex = assertThrows(BusinessException.class, () -> courseBuilderService.deleteBlock(draftId, moduleId, blockId));
        assertEquals(MessageCodes.COURSE_NOT_FOUND, ex.getMessageCode());
    }

    @Test
    @Order(303)
    @DisplayName("UTC03: Block NOT FOUND")
    void testDeleteBlock_UTC03_BlockNotFound() {
        mockValidCourseAndModule();
        BusinessException ex = assertThrows(BusinessException.class, () -> courseBuilderService.deleteBlock(draftId, moduleId, UUID.randomUUID()));
        assertEquals(MessageCodes.CONTENT_NOT_FOUND, ex.getMessageCode());
    }

    @Test
    @Order(304)
    @DisplayName("UTC04: Delete Successfully")
    void testDeleteBlock_UTC04_Success() {
        mockValidCourseAndModule();
        courseModule.addBlock(lessonBlock);
        courseBuilderService.deleteBlock(draftId, moduleId, blockId);
        verify(lessonBlockRepository, times(1)).delete(lessonBlock);
    }

    // ==========================================
    // 4. reorderBlocks Tests (Order: 4xx)
    // ==========================================

    @Test
    @Order(401)
    @DisplayName("UTC01: Teacher KYC NOT_SUBMITTED / PENDING")
    void testReorderBlocks_UTC01_KycNotApproved() {
        mockKycPending();
        BusinessException ex = assertThrows(BusinessException.class, () -> courseBuilderService.reorderBlocks(draftId, moduleId, new ReorderRequest(List.of(blockId))));
        assertEquals(MessageCodes.MSG_KYC_010, ex.getMessageCode());
    }

    @Test
    @Order(402)
    @DisplayName("UTC02: IDs do not match existing blocks")
    void testReorderBlocks_UTC02_IdsMismatch() {
        mockValidCourseAndModule();
        courseModule.addBlock(lessonBlock);
        BusinessException ex = assertThrows(BusinessException.class, () -> courseBuilderService.reorderBlocks(draftId, moduleId, new ReorderRequest(List.of(UUID.randomUUID()))));
        assertEquals(MessageCodes.VALIDATION_FAILED, ex.getMessageCode());
    }

    @Test
    @Order(403)
    @DisplayName("UTC03: Size mismatch (missing IDs)")
    void testReorderBlocks_UTC03_SizeMismatch() {
        mockValidCourseAndModule();
        courseModule.addBlock(lessonBlock);
        BusinessException ex = assertThrows(BusinessException.class, () -> courseBuilderService.reorderBlocks(draftId, moduleId, new ReorderRequest(List.of())));
        assertEquals(MessageCodes.VALIDATION_FAILED, ex.getMessageCode());
    }

    @Test
    @Order(404)
    @DisplayName("UTC04: Reorder Successfully")
    void testReorderBlocks_UTC04_Success() {
        mockValidCourseAndModule();
        LessonBlock block2 = LessonBlock.builder().id(UUID.randomUUID()).type(LessonBlockType.TEXT).module(courseModule).build();
        courseModule.addBlock(lessonBlock);
        courseModule.addBlock(block2);

        CourseBuilderResponse response = courseBuilderService.reorderBlocks(draftId, moduleId, new ReorderRequest(List.of(block2.getId(), blockId)));
        assertNotNull(response);
    }
}
