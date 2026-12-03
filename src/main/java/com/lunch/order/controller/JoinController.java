package com.lunch.order.controller;

import com.lunch.auth.model.User;
import com.lunch.auth.service.ProfileService;
import com.lunch.menu.model.Allergen;
import com.lunch.menu.model.Dish;
import com.lunch.menu.model.MenuFilter;
import com.lunch.menu.service.MenuService;
import com.lunch.order.model.GroupOrder;
import com.lunch.order.model.Order;
import com.lunch.order.model.OrderItem;
import com.lunch.order.model.ParticipantItemForm;
import com.lunch.order.model.ParticipantProfile;
import com.lunch.order.model.ParticipantProfileForm;
import com.lunch.order.service.DishUnavailableException;
import com.lunch.order.service.GroupOrderService;
import com.lunch.order.service.RoomClosedException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@Controller
@RequestMapping("/join")
public class JoinController {

    private static final String PROFILE_PREFIX = "participant:";
    private static final int MAX_WISHES = 255;
    private static final int MAX_QUANTITY = 20;

    private final GroupOrderService groupOrderService;
    private final MenuService menuService;
    private final ProfileService profileService;

    public JoinController(GroupOrderService groupOrderService, MenuService menuService,
                          ProfileService profileService) {
        this.groupOrderService = groupOrderService;
        this.menuService = menuService;
        this.profileService = profileService;
    }

    // ---------- вхід за кодом ----------

    @GetMapping
    public String enterCode() {
        return "join/join";
    }

    @PostMapping
    public String goToRoom(@RequestParam String code, RedirectAttributes redirectAttributes) {
        String normalized = code == null ? "" : code.trim().toUpperCase();
        if (!normalized.matches("[A-Z0-9]{4,12}")) {
            redirectAttributes.addFlashAttribute("error", "Введіть коректний код кімнати.");
            return "redirect:/join";
        }
        return "redirect:/join/" + normalized;
    }

    // ---------- ім'я й алергени учасника ----------

    @GetMapping("/{code}/profile")
    public String profileForm(@PathVariable String code, HttpSession session,
                              Authentication auth, Model model) {
        GroupOrder group = groupOrderService.getRoomByCode(code);
        model.addAttribute("form", prefill(session, group, auth));
        fillProfileModel(model, group, session);
        return "join/profile";
    }

    @PostMapping("/{code}/profile")
    public String saveProfile(@PathVariable String code,
                              @Valid @ModelAttribute("form") ParticipantProfileForm form,
                              BindingResult result, HttpSession session, Model model) {
        GroupOrder group = groupOrderService.getRoomByCode(code);
        if (result.hasErrors()) {
            fillProfileModel(model, group, session);
            return "join/profile";
        }
        ParticipantProfile existing = profile(session, group);
        // Ім'я не змінюємо, щоб не втратити вже додані позиції
        String name = existing != null ? existing.getName() : form.getName().trim();
        session.setAttribute(sessionKey(group), new ParticipantProfile(name, form.getAllergenIds()));
        return "redirect:/join/" + group.getRoomCode();
    }

    // ---------- кімната учасника ----------

    @GetMapping("/{code}")
    public String room(@PathVariable String code, HttpSession session, Model model) {
        GroupOrder group = groupOrderService.getRoomByCode(code);
        ParticipantProfile profile = profile(session, group);
        if (profile == null) {
            return "redirect:/join/" + group.getRoomCode() + "/profile";
        }

        Order order = groupOrderService.getOrder(group);
        List<OrderItem> myItems = order.getItems().stream()
                .filter(i -> i.getParticipantName() != null
                        && i.getParticipantName().equalsIgnoreCase(profile.getName()))
                .toList();
        double myTotal = Math.round(myItems.stream().mapToDouble(OrderItem::getLineTotal).sum() * 100.0) / 100.0;

        model.addAttribute("group", group);
        model.addAttribute("participantName", profile.getName());
        model.addAttribute("myAllergens", allergenNames(profile));
        model.addAttribute("myItems", myItems);
        model.addAttribute("myTotal", myTotal);
        return "join/room";
    }

    // ---------- меню в режимі кімнати ----------

    @GetMapping("/{code}/menu")
    public String menu(@PathVariable String code, @ModelAttribute("filter") MenuFilter filter,
                       HttpSession session, Model model) {
        GroupOrder group = groupOrderService.getRoomByCode(code);
        ParticipantProfile profile = profile(session, group);
        if (profile == null) {
            return "redirect:/join/" + group.getRoomCode() + "/profile";
        }
        if (!group.isOpen()) {
            return "redirect:/join/" + group.getRoomCode();
        }

        filter.setFavoritesOnly(false);
        List<Dish> dishes = menuService.getMenu(filter, null);

        model.addAttribute("dishes", dishes);
        model.addAttribute("categories", menuService.getCategories());
        model.addAttribute("allergens", menuService.getAllergens());
        model.addAttribute("dietLabels", menuService.getDietLabels());
        model.addAttribute("favoriteIds", Set.of());
        model.addAttribute("conflicts", menuService.getAllergenConflictsFor(dishes, profile.getAllergenIds()));
        model.addAttribute("roomMode", true);
        model.addAttribute("group", group);
        model.addAttribute("participantName", profile.getName());
        model.addAttribute("filterAction", "/join/" + group.getRoomCode() + "/menu");
        return "menu/menu";
    }

    // ---------- позиції ----------

    @PostMapping("/{code}/add/{dishId}")
    public String add(@PathVariable String code, @PathVariable Long dishId,
                      @RequestParam(defaultValue = "1") int quantity,
                      @RequestParam(required = false) String wishes,
                      HttpSession session, HttpServletRequest request,
                      RedirectAttributes redirectAttributes) {
        GroupOrder group = groupOrderService.getRoomByCode(code);
        ParticipantProfile profile = profile(session, group);
        if (profile == null) {
            return "redirect:/join/" + group.getRoomCode() + "/profile";
        }

        ParticipantItemForm form = new ParticipantItemForm();
        form.setParticipantName(profile.getName());
        form.setDishId(dishId);
        form.setQuantity(Math.max(1, Math.min(quantity, MAX_QUANTITY)));
        form.setAllergenIds(profile.getAllergenIds());
        form.setWishes(limit(wishes));

        try {
            List<String> conflicts = groupOrderService.addItem(code, form);
            redirectAttributes.addFlashAttribute("message", "Страву додано до групи.");
            if (!conflicts.isEmpty()) {
                redirectAttributes.addFlashAttribute("warning",
                        "Увага: ця страва містить ваші алергени: " + String.join(", ", conflicts) + ".");
            }
        } catch (RoomClosedException | DishUnavailableException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return backToRoomMenu(request, group);
    }

    @PostMapping("/{code}/items/{itemId}/update")
    public String update(@PathVariable String code, @PathVariable Long itemId,
                         @RequestParam int quantity, @RequestParam(required = false) String wishes,
                         HttpSession session, RedirectAttributes redirectAttributes) {
        GroupOrder group = groupOrderService.getRoomByCode(code);
        ParticipantProfile profile = profile(session, group);
        if (profile != null) {
            try {
                groupOrderService.updateItem(code, itemId, profile.getName(), quantity, limit(wishes));
                redirectAttributes.addFlashAttribute("message", "Зміни збережено.");
            } catch (RoomClosedException e) {
                redirectAttributes.addFlashAttribute("error", e.getMessage());
            }
        }
        return "redirect:/join/" + group.getRoomCode();
    }

    @PostMapping("/{code}/items/{itemId}/remove")
    public String remove(@PathVariable String code, @PathVariable Long itemId,
                         HttpSession session, RedirectAttributes redirectAttributes) {
        GroupOrder group = groupOrderService.getRoomByCode(code);
        ParticipantProfile profile = profile(session, group);
        try {
            if (profile != null) {
                groupOrderService.removeItem(code, itemId, profile.getName());
                redirectAttributes.addFlashAttribute("message", "Позицію видалено.");
            }
        } catch (RoomClosedException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/join/" + group.getRoomCode();
    }

    // ---------- допоміжні методи ----------

    private ParticipantProfile profile(HttpSession session, GroupOrder group) {
        Object value = session.getAttribute(sessionKey(group));
        return value instanceof ParticipantProfile p ? p : null;
    }

    private String sessionKey(GroupOrder group) {
        return PROFILE_PREFIX + group.getRoomCode();
    }

    private ParticipantProfileForm prefill(HttpSession session, GroupOrder group, Authentication auth) {
        ParticipantProfileForm form = new ParticipantProfileForm();
        ParticipantProfile existing = profile(session, group);
        if (existing != null) {
            form.setName(existing.getName());
            form.setAllergenIds(new ArrayList<>(existing.getAllergenIds()));
        } else if (isLoggedIn(auth)) {
            User user = profileService.getUser(auth.getName());
            form.setName(user.getFullName());
            form.setAllergenIds(new ArrayList<>(user.getAllergens().stream().map(Allergen::getId).toList()));
        }
        return form;
    }

    private void fillProfileModel(Model model, GroupOrder group, HttpSession session) {
        model.addAttribute("group", group);
        model.addAttribute("allergens", menuService.getAllergens());
        model.addAttribute("nameLocked", profile(session, group) != null);
    }

    private List<String> allergenNames(ParticipantProfile profile) {
        return menuService.getAllergens().stream()
                .filter(a -> profile.getAllergenIds().contains(a.getId()))
                .map(Allergen::getName)
                .toList();
    }

    private String limit(String wishes) {
        if (wishes == null) {
            return null;
        }
        String trimmed = wishes.trim();
        return trimmed.length() > MAX_WISHES ? trimmed.substring(0, MAX_WISHES) : trimmed;
    }

    private boolean isLoggedIn(Authentication auth) {
        return auth != null && auth.isAuthenticated() && !(auth instanceof AnonymousAuthenticationToken);
    }

    /** Повертає на меню кімнати з тими самими фільтрами. */
    private String backToRoomMenu(HttpServletRequest request, GroupOrder group) {
        String base = "/join/" + group.getRoomCode() + "/menu";
        String referer = request.getHeader("Referer");
        if (referer != null) {
            try {
                URI uri = URI.create(referer);
                if (base.equalsIgnoreCase(uri.getRawPath())) {
                    return "redirect:" + base + (uri.getRawQuery() != null ? "?" + uri.getRawQuery() : "");
                }
            } catch (IllegalArgumentException ignored) {
                // некоректний Referer, повертаємо на меню без фільтрів
            }
        }
        return "redirect:" + base;
    }
}