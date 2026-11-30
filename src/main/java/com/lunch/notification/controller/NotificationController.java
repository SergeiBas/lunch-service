package com.lunch.notification.controller;

import com.lunch.notification.model.Notification;
import com.lunch.notification.service.NotificationService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;

@Controller
@RequestMapping("/notifications")
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @GetMapping
    public String list(Authentication auth, Model model) {
        model.addAttribute("notifications", notificationService.getForUser(auth.getName()));
        return "notifications/list";
    }

    @PostMapping("/{id}/open")
    public String open(@PathVariable Long id, Authentication auth) {
        Notification notification = notificationService.open(id, auth.getName());
        return "redirect:" + targetFor(auth, notification);
    }

    @PostMapping("/read-all")
    public String readAll(Authentication auth) {
        notificationService.markAllRead(auth.getName());
        return "redirect:/notifications";
    }

    /** Куди вести з сповіщення залежно від ролі. */
    private String targetFor(Authentication auth, Notification notification) {
        if (notification.getOrderId() == null) {
            return "/notifications";
        }
        if (hasRole(auth, "ROLE_ORDER_MANAGER")) {
            return "/manager/orders/" + notification.getOrderId();
        }
        if (hasRole(auth, "ROLE_COURIER")) {
            return "/courier/deliveries";
        }
        return "/cart/confirmation/" + notification.getOrderId();
    }

    private boolean hasRole(Authentication auth, String role) {
        return auth.getAuthorities().stream().anyMatch(a -> role.equals(a.getAuthority()));
    }
}