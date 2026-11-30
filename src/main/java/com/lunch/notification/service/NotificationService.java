package com.lunch.notification.service;

import com.lunch.auth.model.User;
import com.lunch.auth.repository.UserRepository;
import com.lunch.notification.model.Notification;
import com.lunch.notification.model.NotificationChannel;
import com.lunch.notification.repository.NotificationRepository;
import com.lunch.order.model.Order;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

@Service
public class NotificationService {

    private static final String BRAND = "ОбідСервіс";
    private static final String MANAGER_ROLE = "ORDER_MANAGER";

    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;
    private final EmailSender emailSender;

    public NotificationService(NotificationRepository notificationRepository,
                               UserRepository userRepository, EmailSender emailSender) {
        this.notificationRepository = notificationRepository;
        this.userRepository = userRepository;
        this.emailSender = emailSender;
    }

    // ---------- створення сповіщень ----------

    /** Нове замовлення: замовник отримує підтвердження, менеджери прийому отримують сповіщення. */
    @Transactional
    public void notifyOrderPlaced(Order order) {
        notifyStatusChange(order);

        String text = String.format(Locale.US, "Нове замовлення №%d на суму %.2f грн.",
                order.getId(), order.getTotal());
        for (User manager : userRepository.findByRole_NameOrderByFullNameAsc(MANAGER_ROLE)) {
            saveScreen(manager.getId(), order.getId(), text);
        }
    }

    /** Зміна статусу: екранне сповіщення зареєстрованому замовнику й лист (клієнту та гостю). */
    @Transactional
    public void notifyStatusChange(Order order) {
        String message = statusMessage(order);
        if (message == null) {
            return;
        }

        String email = null;
        if (order.getUserId() != null) {
            User user = userRepository.findById(order.getUserId()).orElse(null);
            if (user != null) {
                saveScreen(user.getId(), order.getId(), message);
                email = user.getEmail();
            }
        } else {
            email = order.getGuestEmail();
        }

        if (email != null && !email.isBlank()) {
            emailSender.send(email,
                    BRAND + ": замовлення №" + order.getId() + " — " + order.getStatus().getLabel(),
                    "Вітаємо!\n\n" + message + "\n\nКоманда " + BRAND);
        }
    }

    @Transactional
    public void notifyCourierAssigned(Order order, Long courierId) {
        saveScreen(courierId, order.getId(), "Вам призначено доставку: замовлення №"
                + order.getId() + ", адреса: " + order.getDeliveryAddress() + ".");
    }

    // ---------- перегляд сповіщень ----------

    @Transactional(readOnly = true)
    public List<Notification> getForUser(String email) {
        return findUser(email)
                .map(u -> notificationRepository.findTop50ByUserIdOrderByIdDesc(u.getId()))
                .orElse(List.of());
    }

    @Transactional(readOnly = true)
    public long unreadCount(String email) {
        return findUser(email)
                .map(u -> notificationRepository.countByUserIdAndReadFlagFalse(u.getId()))
                .orElse(0L);
    }

    /** Відкриває сповіщення й позначає його прочитаним. Чужі сповіщення відкрити не можна. */
    @Transactional
    public Notification open(Long id, String email) {
        User user = userRepository.findByEmail(email).orElseThrow();
        Notification notification = notificationRepository.findById(id).orElseThrow();
        if (notification.getUserId() == null || !notification.getUserId().equals(user.getId())) {
            throw new AccessDeniedException("Немає доступу до цього сповіщення");
        }
        if (!notification.isRead()) {
            notification.setRead(true);
            notificationRepository.save(notification);
        }
        return notification;
    }

    @Transactional
    public void markAllRead(String email) {
        findUser(email).ifPresent(user -> {
            List<Notification> unread = notificationRepository.findByUserIdAndReadFlagFalse(user.getId());
            unread.forEach(n -> n.setRead(true));
            notificationRepository.saveAll(unread);
        });
    }

    // ---------- допоміжні ----------

    private Optional<User> findUser(String email) {
        return email == null ? Optional.empty() : userRepository.findByEmail(email);
    }

    private void saveScreen(Long userId, Long orderId, String message) {
        Notification notification = new Notification();
        notification.setUserId(userId);
        notification.setOrderId(orderId);
        notification.setChannel(NotificationChannel.SCREEN);
        notification.setMessage(message);
        notificationRepository.save(notification);
    }

    private String statusMessage(Order order) {
        long id = order.getId();
        return switch (order.getStatus()) {
            case COLLECTING -> null;
            case NEW -> "Замовлення №" + id + " оформлено. Очікуйте підтвердження.";
            case ACCEPTED -> "Замовлення №" + id + " підтверджено.";
            case PREPARING -> "Замовлення №" + id + " готується.";
            case ON_THE_WAY -> "Кур'єр виїхав: замовлення №" + id + " вже в дорозі.";
            case ARRIVED -> "Кур'єр прибув за вашою адресою: замовлення №" + id + ".";
            case COMPLETED -> "Замовлення №" + id + " доставлено. Смачного!";
            case REJECTED -> "Замовлення №" + id + " відхилено."
                    + (order.getUserId() != null && order.getBonusUsed() > 0
                    ? " Списані бонуси повернуто." : "");
        };
    }
}