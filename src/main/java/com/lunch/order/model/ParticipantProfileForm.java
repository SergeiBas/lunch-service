package com.lunch.order.model;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.ArrayList;
import java.util.List;

public class ParticipantProfileForm {

    @NotBlank(message = "Вкажіть ваше ім'я")
    @Size(max = 60, message = "Ім'я занадто довге")
    private String name;

    private List<Long> allergenIds = new ArrayList<>();

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public List<Long> getAllergenIds() { return allergenIds; }
    public void setAllergenIds(List<Long> allergenIds) { this.allergenIds = allergenIds; }
}