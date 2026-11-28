package com.lunch.delivery.controller;

import com.lunch.delivery.model.CardForm;
import com.lunch.delivery.model.GatewayResult;
import com.lunch.delivery.model.Payment;
import com.lunch.delivery.service.PaymentService;
import com.lunch.order.controller.CartController;
import com.lunch.order.model.Order;
import com.lunch.order.service.OrderService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/payment")
public class PaymentController {

    private final PaymentService paymentService;
    private final OrderService orderService;

    public PaymentController(PaymentService paymentService, OrderService orderService) {
        this.paymentService = paymentService;
        this.orderService = orderService;
    }

    @GetMapping("/{orderId}")
    public String form(@PathVariable Long orderId, Authentication auth, HttpSession session, Model model) {
        Order order = viewable(orderId, auth, session);
        Payment payment = paymentService.findByOrderId(orderId).orElseThrow();
        if (!payment.isAwaitingCardPayment()) {
            return "redirect:/cart/confirmation/" + orderId;
        }
        model.addAttribute("form", new CardForm());
        model.addAttribute("order", order);
        model.addAttribute("payment", payment);
        return "payment/card";
    }

    @PostMapping("/{orderId}")
    public String pay(@PathVariable Long orderId, @Valid @ModelAttribute("form") CardForm form,
                      BindingResult result, Authentication auth, HttpSession session,
                      Model model, RedirectAttributes redirectAttributes) {
        Order order = viewable(orderId, auth, session);

        if (!result.hasErrors()) {
            try {
                GatewayResult gatewayResult = paymentService.payByCard(orderId, form);
                if (gatewayResult.approved()) {
                    redirectAttributes.addFlashAttribute("message",
                            "Оплату прийнято. Номер транзакції: " + gatewayResult.reference());
                    return "redirect:/cart/confirmation/" + orderId;
                }
                result.reject("declined", gatewayResult.message());
            } catch (IllegalStateException e) {
                result.reject("state", e.getMessage());
            }
        }

        form.setCvv(null); // не повертаємо CVV на сторінку
        model.addAttribute("order", order);
        model.addAttribute("payment", paymentService.findByOrderId(orderId).orElseThrow());
        return "payment/card";
    }

    @PostMapping("/{orderId}/cash")
    public String switchToCash(@PathVariable Long orderId, Authentication auth, HttpSession session,
                               RedirectAttributes redirectAttributes) {
        viewable(orderId, auth, session);
        try {
            paymentService.switchToCash(orderId);
            redirectAttributes.addFlashAttribute("message", "Обрано оплату готівкою кур'єру.");
        } catch (IllegalStateException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/cart/confirmation/" + orderId;
    }

    /** Той самий контроль доступу, що й на сторінці підтвердження: власник або гість цієї сесії. */
    private Order viewable(Long orderId, Authentication auth, HttpSession session) {
        boolean loggedIn = auth != null && auth.isAuthenticated()
                && !(auth instanceof AnonymousAuthenticationToken);
        return orderService.getOrderForViewer(orderId, loggedIn ? auth.getName() : null,
                session.getAttribute(CartController.LAST_ORDER_ATTR));
    }
}