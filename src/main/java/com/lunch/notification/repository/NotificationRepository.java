package com.lunch.notification.repository;

import com.lunch.notification.model.Notification;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface NotificationRepository extends JpaRepository<Notification, Long> {
    List<Notification> findTop50ByUserIdOrderByIdDesc(Long userId);
    List<Notification> findByUserIdAndReadFlagFalse(Long userId);
    long countByUserIdAndReadFlagFalse(Long userId);
}