package com.lunch.delivery.controller;

import com.lunch.delivery.service.DeliveryService;
import com.lunch.order.model.Order;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/courier/deliveries")
public class CourierController {

    private final DeliveryService deliveryService;

    public CourierController(DeliveryService deliveryService) {
        this.deliveryService = deliveryService;
    }

    @GetMapping
    public String list(Authentication auth, Model model) {
        model.addAttribute("cabinet", deliveryService.getCabinet(auth.getName()));
        return "courier/deliveries";
    }

    @PostMapping("/{id}/advance")
    public String advance(@PathVariable Long id, Authentication auth, RedirectAttributes redirectAttributes) {
        try {
            Order order = deliveryService.advance(id, auth.getName());
            redirectAttributes.addFlashAttribute("message",
                    "Замовлення №" + order.getId() + ": " + order.getStatus().getLabel() + ".");
        } catch (IllegalStateException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/courier/deliveries";
    }

    @PostMapping("/{id}/up")
    public String up(@PathVariable Long id, Authentication auth) {
        deliveryService.moveUp(id, auth.getName());
        return "redirect:/courier/deliveries";
    }

    @PostMapping("/{id}/down")
    public String down(@PathVariable Long id, Authentication auth) {
        deliveryService.moveDown(id, auth.getName());
        return "redirect:/courier/deliveries";
    }
}