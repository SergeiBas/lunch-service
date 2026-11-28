package com.lunch.delivery.model;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public class CardForm {

    @NotBlank(message = "Вкажіть номер картки")
    @Pattern(regexp = "^[0-9 ]{13,23}$", message = "Некоректний номер картки")
    private String cardNumber;

    @NotBlank(message = "Вкажіть термін дії")
    @Pattern(regexp = "^(0[1-9]|1[0-2])/[0-9]{2}$", message = "Формат: ММ/РР")
    private String expiry;

    @NotBlank(message = "Вкажіть CVV")
    @Pattern(regexp = "^[0-9]{3,4}$", message = "CVV: 3 або 4 цифри")
    private String cvv;

    public String getCardNumber() { return cardNumber; }
    public void setCardNumber(String cardNumber) { this.cardNumber = cardNumber; }
    public String getExpiry() { return expiry; }
    public void setExpiry(String expiry) { this.expiry = expiry; }
    public String getCvv() { return cvv; }
    public void setCvv(String cvv) { this.cvv = cvv; }
}