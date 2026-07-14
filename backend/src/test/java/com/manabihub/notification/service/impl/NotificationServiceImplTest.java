package com.manabihub.notification.service.impl;

import com.manabihub.common.constants.MessageCodes;
import com.manabihub.common.exception.BusinessException;
import com.manabihub.common.mail.EmailService;
import com.manabihub.notification.dto.NotificationResponse;
import com.manabihub.notification.entity.Notification;
import com.manabihub.notification.repository.NotificationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.Collections;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@TestMethodOrder(MethodOrderer.MethodName.class)
@ExtendWith(MockitoExtension.class)
class NotificationServiceImplTest {

    @Mock
    private NotificationRepository notificationRepository;

    @Mock
    private EmailService emailService;

    @InjectMocks
    private NotificationServiceImpl notificationService;

    private UUID userId;
    private UUID notificationId;
    private Notification notification;
    private Pageable pageable;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
        notificationId = UUID.randomUUID();
        pageable = PageRequest.of(0, 10);
        
        notification = Notification.builder()
                .id(notificationId)
                .recipientUserId(userId)
                .title("Test Notification")
                .message("Test message")
                .notificationType("SYSTEM")
                .isRead(false)
                .createdAt(Instant.now())
                .build();
    }

    // ==========================================
    // 1. listMyNotifications
    // ==========================================

    @Test
    @DisplayName("UTC01 - listMyNotifications: Type and isRead provided")
    void testListMyNotifications_UTC01_HasTypeAndRead() {
        Page<Notification> page = new PageImpl<>(Collections.singletonList(notification));
        when(notificationRepository.findAllByUserIdAndTypeAndIsReadOrderByCreatedAtDesc(
                eq(userId), eq("SYSTEM"), eq(false), eq(pageable))).thenReturn(page);

        Page<NotificationResponse> result = notificationService.listMyNotifications(userId, "SYSTEM", false, pageable);

        assertNotNull(result);
        assertEquals(1, result.getTotalElements());
        verify(notificationRepository, times(1))
                .findAllByUserIdAndTypeAndIsReadOrderByCreatedAtDesc(any(), any(), anyBoolean(), any());
    }

    @Test
    @DisplayName("UTC02 - listMyNotifications: Only type provided")
    void testListMyNotifications_UTC02_OnlyType() {
        Page<Notification> page = new PageImpl<>(Collections.singletonList(notification));
        when(notificationRepository.findAllByUserIdAndNotificationTypeOrderByCreatedAtDesc(
                eq(userId), eq("SYSTEM"), eq(pageable))).thenReturn(page);

        Page<NotificationResponse> result = notificationService.listMyNotifications(userId, "SYSTEM", null, pageable);

        assertNotNull(result);
        assertEquals(1, result.getTotalElements());
        verify(notificationRepository, times(1))
                .findAllByUserIdAndNotificationTypeOrderByCreatedAtDesc(any(), any(), any());
    }

    @Test
    @DisplayName("UTC03 - listMyNotifications: Only isRead provided")
    void testListMyNotifications_UTC03_OnlyIsRead() {
        Page<Notification> page = new PageImpl<>(Collections.singletonList(notification));
        when(notificationRepository.findAllByUserIdAndIsReadOrderByCreatedAtDesc(
                eq(userId), eq(true), eq(pageable))).thenReturn(page);

        Page<NotificationResponse> result = notificationService.listMyNotifications(userId, "", true, pageable);

        assertNotNull(result);
        assertEquals(1, result.getTotalElements());
        verify(notificationRepository, times(1))
                .findAllByUserIdAndIsReadOrderByCreatedAtDesc(any(), anyBoolean(), any());
    }

    @Test
    @DisplayName("UTC04 - listMyNotifications: No filters provided")
    void testListMyNotifications_UTC04_NoFilters() {
        Page<Notification> page = new PageImpl<>(Collections.singletonList(notification));
        when(notificationRepository.findAllByUserIdOrderByCreatedAtDesc(
                eq(userId), eq(pageable))).thenReturn(page);

        Page<NotificationResponse> result = notificationService.listMyNotifications(userId, null, null, pageable);

        assertNotNull(result);
        assertEquals(1, result.getTotalElements());
        verify(notificationRepository, times(1))
                .findAllByUserIdOrderByCreatedAtDesc(any(), any());
    }

    @Test
    @DisplayName("UTC05 - listMyNotifications: Repository returns empty page")
    void testListMyNotifications_UTC05_EmptyPage() {
        when(notificationRepository.findAllByUserIdAndTypeAndIsReadOrderByCreatedAtDesc(
                eq(userId), eq("SYSTEM"), eq(false), eq(pageable))).thenReturn(Page.empty());

        Page<NotificationResponse> result = notificationService.listMyNotifications(userId, "SYSTEM", false, pageable);

        assertNotNull(result);
        assertEquals(0, result.getTotalElements());
    }

    // ==========================================
    // 2. markAsRead
    // ==========================================

    @Test
    @DisplayName("UTC01 - markAsRead: Success (was unread)")
    void testMarkAsRead_UTC01_Success() {
        when(notificationRepository.findById(notificationId)).thenReturn(Optional.of(notification));
        
        NotificationResponse response = notificationService.markAsRead(notificationId, userId);
        
        assertTrue(response.isRead());
        assertNotNull(response.getReadAt());
        verify(notificationRepository, times(1)).save(notification);
    }

    @Test
    @DisplayName("UTC02 - markAsRead: Success (already read)")
    void testMarkAsRead_UTC02_AlreadyRead() {
        notification.setRead(true);
        notification.setReadAt(Instant.now());
        when(notificationRepository.findById(notificationId)).thenReturn(Optional.of(notification));
        
        NotificationResponse response = notificationService.markAsRead(notificationId, userId);
        
        assertTrue(response.isRead());
        verify(notificationRepository, never()).save(notification);
    }

    @Test
    @DisplayName("UTC03 - markAsRead: Throw AUTH_FORBIDDEN when user mismatch")
    void testMarkAsRead_UTC03_Forbidden() {
        UUID wrongUserId = UUID.randomUUID();
        when(notificationRepository.findById(notificationId)).thenReturn(Optional.of(notification));
        
        BusinessException exception = assertThrows(BusinessException.class, () ->
                notificationService.markAsRead(notificationId, wrongUserId)
        );
        
        assertEquals(MessageCodes.AUTH_FORBIDDEN, exception.getMessageCode());
        assertEquals(HttpStatus.FORBIDDEN, exception.getHttpStatus());
        verify(notificationRepository, never()).save(any());
    }

    @Test
    @DisplayName("UTC04 - markAsRead: Throw NOT_FOUND when notification missing")
    void testMarkAsRead_UTC04_NotFound() {
        when(notificationRepository.findById(notificationId)).thenReturn(Optional.empty());
        
        BusinessException exception = assertThrows(BusinessException.class, () ->
                notificationService.markAsRead(notificationId, userId)
        );
        
        assertEquals(MessageCodes.NOTIFICATION_NOT_FOUND, exception.getMessageCode());
        assertEquals(HttpStatus.NOT_FOUND, exception.getHttpStatus());
    }

    // ==========================================
    // 3. markAsUnread
    // ==========================================

    @Test
    @DisplayName("UTC01 - markAsUnread: Success (was read)")
    void testMarkAsUnread_UTC01_Success() {
        notification.setRead(true);
        notification.setReadAt(Instant.now());
        when(notificationRepository.findById(notificationId)).thenReturn(Optional.of(notification));
        
        NotificationResponse response = notificationService.markAsUnread(notificationId, userId);
        
        assertFalse(response.isRead());
        assertNull(response.getReadAt());
        verify(notificationRepository, times(1)).save(notification);
    }

    @Test
    @DisplayName("UTC02 - markAsUnread: Success (already unread)")
    void testMarkAsUnread_UTC02_AlreadyUnread() {
        when(notificationRepository.findById(notificationId)).thenReturn(Optional.of(notification));
        
        NotificationResponse response = notificationService.markAsUnread(notificationId, userId);
        
        assertFalse(response.isRead());
        verify(notificationRepository, never()).save(notification);
    }

    @Test
    @DisplayName("UTC03 - markAsUnread: Throw AUTH_FORBIDDEN when user mismatch")
    void testMarkAsUnread_UTC03_Forbidden() {
        UUID wrongUserId = UUID.randomUUID();
        when(notificationRepository.findById(notificationId)).thenReturn(Optional.of(notification));
        
        BusinessException exception = assertThrows(BusinessException.class, () ->
                notificationService.markAsUnread(notificationId, wrongUserId)
        );
        
        assertEquals(MessageCodes.AUTH_FORBIDDEN, exception.getMessageCode());
    }

    @Test
    @DisplayName("UTC04 - markAsUnread: Throw NOT_FOUND when notification missing")
    void testMarkAsUnread_UTC04_NotFound() {
        when(notificationRepository.findById(notificationId)).thenReturn(Optional.empty());
        
        BusinessException exception = assertThrows(BusinessException.class, () ->
                notificationService.markAsUnread(notificationId, userId)
        );
        
        assertEquals(MessageCodes.NOTIFICATION_NOT_FOUND, exception.getMessageCode());
    }

    // ==========================================
    // 4. countUnread
    // ==========================================
    
    @Test
    @DisplayName("UTC01 - countUnread: Success")
    void testCountUnread_UTC01() {
        when(notificationRepository.countUnreadByUserId(userId)).thenReturn(5L);
        
        long count = notificationService.countUnread(userId);
        
        assertEquals(5L, count);
        verify(notificationRepository, times(1)).countUnreadByUserId(userId);
    }

    // ==========================================
    // 5. markAllAsRead
    // ==========================================
    
    @Test
    @DisplayName("UTC01 - markAllAsRead: Success")
    void testMarkAllAsRead_UTC01() {
        when(notificationRepository.markAllAsReadByUserId(eq(userId), any(Instant.class))).thenReturn(3);
        
        int count = notificationService.markAllAsRead(userId);
        
        assertEquals(3, count);
        verify(notificationRepository, times(1)).markAllAsReadByUserId(eq(userId), any(Instant.class));
    }
}
