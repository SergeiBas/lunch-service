package com.lunch.common.config;

import com.lunch.notification.service.NotificationService;
import com.lunch.order.service.Cart;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

@ControllerAdvice
public class GlobalModelAttributes {

    private final Cart cart;
    private final NotificationService notificationService;

    public GlobalModelAttributes(Cart cart, NotificationService notificationService) {
        this.cart = cart;
        this.notificationService = notificationService;
    }

    @ModelAttribute("currentUser")
    public String currentUser(Authentication auth) {
        return isLoggedIn(auth) ? auth.getName() : null;
    }

    @ModelAttribute("userRole")
    public String userRole(Authentication auth) {
        if (!isLoggedIn(auth)) {
            return null;
        }
        return auth.getAuthorities().stream()
                .findFirst()
                .map(a -> a.getAuthority().replace("ROLE_", ""))
                .orElse(null);
    }

    @ModelAttribute("cartCount")
    public int cartCount() {
        return cart.totalCount();
    }

    @ModelAttribute("unreadCount")
    public long unreadCount(Authentication auth) {
        return isLoggedIn(auth) ? notificationService.unreadCount(auth.getName()) : 0;
    }

    /** Поточна адреса: для підсвічування активного пункту шапки. */
    @ModelAttribute("currentPath")
    public String currentPath(HttpServletRequest request) {
        return request.getRequestURI();
    }

    /** Куди веде логотип: кожна роль потрапляє на свою стартову сторінку. */
    @ModelAttribute("homeUrl")
    public String homeUrl(Authentication auth) {
        String role = userRole(auth);
        if (role == null) {
            return "/";
        }
        return switch (role) {
            case "ORDER_MANAGER" -> "/manager/orders";
            case "COURIER" -> "/courier/deliveries";
            case "COLLECTOR_MANAGER" -> "/collector/rooms";
            default -> "/";
        };
    }

    private boolean isLoggedIn(Authentication auth) {
        return auth != null && auth.isAuthenticated()
                && !(auth instanceof AnonymousAuthenticationToken);
    }
}