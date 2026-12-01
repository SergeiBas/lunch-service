package com.lunch.common.controller;

import com.lunch.menu.model.Dish;
import com.lunch.menu.model.MenuFilter;
import com.lunch.menu.service.MenuService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import java.util.List;

@Controller
public class HomeController {

    private final MenuService menuService;

    public HomeController(MenuService menuService) {
        this.menuService = menuService;
    }

    @GetMapping("/")
    public String home(Model model) {
        List<Dish> dishes = menuService.getMenu(new MenuFilter(), null);
        dishes.stream().mapToDouble(Dish::getPrice).min()
                .ifPresent(price -> model.addAttribute("minPrice", price));
        // «Вибір шефа», а якщо його немає, перша страва меню
        Dish featured = dishes.stream().filter(d -> d.getName().startsWith("Лосось")).findFirst()
                .orElse(dishes.isEmpty() ? null : dishes.get(0));
        model.addAttribute("featured", featured);
        return "index";
    }
}