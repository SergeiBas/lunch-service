package com.lunch.delivery.service;

import com.lunch.delivery.model.GatewayResult;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.YearMonth;
import java.util.UUID;

@Service
public class PaymentGatewayStub implements PaymentGateway {

    private static final String INSUFFICIENT_FUNDS_CARD = "4000000000000002";

    private final Clock clock;

    public PaymentGatewayStub() {
        this(Clock.systemDefaultZone());
    }

    // для тестів із фіксованим часом
    PaymentGatewayStub(Clock clock) {
        this.clock = clock;
    }

    @Override
    public GatewayResult charge(String cardNumber, String expiry, String cvv, double amount) {
        String digits = cardNumber == null ? "" : cardNumber.replaceAll("\\s", "");

        if (!digits.matches("[0-9]{13,19}") || !passesLuhn(digits)) {
            return declined("Некоректний номер картки");
        }
        if (isExpired(expiry)) {
            return declined("Термін дії картки минув");
        }
        if (INSUFFICIENT_FUNDS_CARD.equals(digits)) {
            return declined("Недостатньо коштів на картці");
        }
        String reference = "TX-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        return new GatewayResult(true, reference, "Оплату прийнято");
    }

    private GatewayResult declined(String message) {
        return new GatewayResult(false, null, message);
    }

    private boolean isExpired(String expiry) {
        try {
            String[] parts = expiry.split("/");
            YearMonth validUntil = YearMonth.of(2000 + Integer.parseInt(parts[1]), Integer.parseInt(parts[0]));
            return validUntil.isBefore(YearMonth.now(clock));
        } catch (RuntimeException e) {
            return true;
        }
    }

    /** Алгоритм Луна: перевірка контрольної суми номера картки. */
    private boolean passesLuhn(String digits) {
        int sum = 0;
        boolean doubleIt = false;
        for (int i = digits.length() - 1; i >= 0; i--) {
            int n = digits.charAt(i) - '0';
            if (doubleIt) {
                n *= 2;
                if (n > 9) {
                    n -= 9;
                }
            }
            sum += n;
            doubleIt = !doubleIt;
        }
        return sum % 10 == 0;
    }
}