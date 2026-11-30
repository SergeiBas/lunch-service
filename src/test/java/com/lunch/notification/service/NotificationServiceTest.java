package com.lunch.notification.service;

import com.lunch.auth.model.Role;
import com.lunch.auth.model.User;
import com.lunch.auth.repository.UserRepository;
import com.lunch.notification.model.Notification;
import com.lunch.notification.model.NotificationChannel;
import com.lunch.notification.repository.NotificationRepository;
import com.lunch.order.model.Order;
import com.lunch.order.model.OrderStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    @Mock
    private NotificationRepository notificationRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private EmailSender emailSender;

    private NotificationService service;

    @BeforeEach
    void setUp() {
        service = new NotificationService(notificationRepository, userRepository, emailSender);
    }

    // ---------- допоміжні методи ----------

    private Order order(long id, OrderStatus status, Long userId) {
        Order o = new Order();
        ReflectionTestUtils.setField(o, "id", id);
        o.setStatus(status);
        o.setUserId(userId);
        o.setTotal(250.0);
        return o;
    }

    private User user(long id, String email, String roleName) {
        User u = new User();
        ReflectionTestUtils.setField(u, "id", id);
        u.setEmail(email);
        Role role = new Role();
        role.setName(roleName);
        u.setRole(role);
        return u;
    }

    private Notification notification(Long userId) {
        Notification n = new Notification();
        n.setUserId(userId);
        return n;
    }

    // ---------- зміна статусу ----------

    @Test
    void notifyStatusChange_registeredUserGetsScreenNotificationAndEmail() {
        when(userRepository.findById(5L)).thenReturn(Optional.of(user(5, "anna@test.com", "CLIENT")));

        service.notifyStatusChange(order(10, OrderStatus.ACCEPTED, 5L));

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository).save(captor.capture());
        Notification saved = captor.getValue();
        assertThat(saved.getUserId()).isEqualTo(5L);
        assertThat(saved.getOrderId()).isEqualTo(10L);
        assertThat(saved.getChannel()).isEqualTo(NotificationChannel.SCREEN);
        assertThat(saved.getMessage()).contains("№10").contains("підтверджено");
        assertThat(saved.isRead()).isFalse();
        verify(emailSender).send(eq("anna@test.com"), contains("№10"), contains("підтверджено"));
    }

    @Test
    void notifyStatusChange_guestGetsOnlyEmail() {
        Order o = order(11, OrderStatus.ON_THE_WAY, null);
        o.setGuestEmail("guest@test.com");

        service.notifyStatusChange(o);

        verify(notificationRepository, never()).save(any());
        verify(emailSender).send(eq("guest@test.com"), anyString(), contains("в дорозі"));
    }

    @Test
    void notifyStatusChange_rejectedOrderMentionsBonusRefundForRegisteredUser() {
        Order o = order(12, OrderStatus.REJECTED, 5L);
        o.setBonusUsed(30);
        when(userRepository.findById(5L)).thenReturn(Optional.of(user(5, "anna@test.com", "CLIENT")));

        service.notifyStatusChange(o);

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository).save(captor.capture());
        assertThat(captor.getValue().getMessage()).contains("відхилено").contains("бонуси повернуто");
    }

    @Test
    void notifyStatusChange_ordersStillCollectingAreIgnored() {
        service.notifyStatusChange(order(13, OrderStatus.COLLECTING, 5L));

        verifyNoInteractions(notificationRepository, emailSender, userRepository);
    }

    // ---------- нове замовлення та кур'єр ----------

    @Test
    void notifyOrderPlaced_notifiesCustomerAndAllOrderManagers() {
        when(userRepository.findById(5L)).thenReturn(Optional.of(user(5, "anna@test.com", "CLIENT")));
        when(userRepository.findByRole_NameOrderByFullNameAsc("ORDER_MANAGER")).thenReturn(List.of(
                user(7, "m1@test.com", "ORDER_MANAGER"), user(8, "m2@test.com", "ORDER_MANAGER")));

        service.notifyOrderPlaced(order(14, OrderStatus.NEW, 5L));

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository, times(3)).save(captor.capture());
        List<Notification> saved = captor.getAllValues();

        assertThat(saved.stream().map(Notification::getUserId).toList())
                .containsExactlyInAnyOrder(5L, 7L, 8L);
        Notification forManager = saved.stream().filter(n -> n.getUserId() == 7L).findFirst().orElseThrow();
        assertThat(forManager.getMessage()).contains("Нове замовлення №14").contains("250.00");
    }

    @Test
    void notifyCourierAssigned_sendsAddressToCourier() {
        Order o = order(15, OrderStatus.PREPARING, null);
        o.setDeliveryAddress("вул. Шевченка, 5");

        service.notifyCourierAssigned(o, 9L);

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository).save(captor.capture());
        assertThat(captor.getValue().getUserId()).isEqualTo(9L);
        assertThat(captor.getValue().getMessage()).contains("№15").contains("вул. Шевченка, 5");
    }

    // ---------- перегляд ----------

    @Test
    void unreadCount_returnsCountOfCurrentUser() {
        when(userRepository.findByEmail("anna@test.com"))
                .thenReturn(Optional.of(user(5, "anna@test.com", "CLIENT")));
        when(notificationRepository.countByUserIdAndReadFlagFalse(5L)).thenReturn(3L);

        assertThat(service.unreadCount("anna@test.com")).isEqualTo(3L);
    }

    @Test
    void unreadCount_isZeroForUnknownUser() {
        when(userRepository.findByEmail("nobody@test.com")).thenReturn(Optional.empty());

        assertThat(service.unreadCount("nobody@test.com")).isZero();
        verifyNoInteractions(notificationRepository);
    }

    @Test
    void open_marksOwnNotificationAsRead() {
        Notification n = notification(5L);
        when(userRepository.findByEmail("anna@test.com"))
                .thenReturn(Optional.of(user(5, "anna@test.com", "CLIENT")));
        when(notificationRepository.findById(1L)).thenReturn(Optional.of(n));

        Notification result = service.open(1L, "anna@test.com");

        assertThat(result.isRead()).isTrue();
        verify(notificationRepository).save(n);
    }

    @Test
    void open_deniesAccessToForeignNotification() {
        Notification n = notification(6L);
        when(userRepository.findByEmail("anna@test.com"))
                .thenReturn(Optional.of(user(5, "anna@test.com", "CLIENT")));
        when(notificationRepository.findById(1L)).thenReturn(Optional.of(n));

        assertThatThrownBy(() -> service.open(1L, "anna@test.com"))
                .isInstanceOf(AccessDeniedException.class);

        assertThat(n.isRead()).isFalse();
        verify(notificationRepository, never()).save(any());
    }

    @Test
    void markAllRead_marksEveryUnreadNotification() {
        Notification a = notification(5L);
        Notification b = notification(5L);
        when(userRepository.findByEmail("anna@test.com"))
                .thenReturn(Optional.of(user(5, "anna@test.com", "CLIENT")));
        when(notificationRepository.findByUserIdAndReadFlagFalse(5L)).thenReturn(List.of(a, b));

        service.markAllRead("anna@test.com");

        assertThat(a.isRead()).isTrue();
        assertThat(b.isRead()).isTrue();
        verify(notificationRepository).saveAll(anyList());
    }
}