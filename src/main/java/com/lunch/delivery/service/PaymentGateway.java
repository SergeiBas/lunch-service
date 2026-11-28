package com.lunch.delivery.service;

import com.lunch.delivery.model.GatewayResult;

/** Зовнішній платіжний шлюз. У проєкті замість реального використовується імітація. */
public interface PaymentGateway {
    GatewayResult charge(String cardNumber, String expiry, String cvv, double amount);
}