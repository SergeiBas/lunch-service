package com.lunch.delivery.service;

import com.lunch.delivery.model.GatewayResult;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class PaymentGatewayStubTest {

    private final Clock clock = Clock.fixed(Instant.parse("2026-11-28T10:00:00Z"), ZoneOffset.UTC);
    private final PaymentGatewayStub gateway = new PaymentGatewayStub(clock);

    @Test
    void approvesValidCard() {
        GatewayResult result = gateway.charge("4242 4242 4242 4242", "12/30", "123", 100);

        assertThat(result.approved()).isTrue();
        assertThat(result.reference()).startsWith("TX-");
    }

    @Test
    void declinesNumberWithWrongChecksum() {
        GatewayResult result = gateway.charge("4242 4242 4242 4241", "12/30", "123", 100);

        assertThat(result.approved()).isFalse();
        assertThat(result.reference()).isNull();
    }

    @Test
    void declinesTooShortNumber() {
        assertThat(gateway.charge("1234", "12/30", "123", 100).approved()).isFalse();
    }

    @Test
    void declinesExpiredCard() {
        GatewayResult result = gateway.charge("4242424242424242", "10/26", "123", 100);

        assertThat(result.approved()).isFalse();
        assertThat(result.message()).contains("Термін");
    }

    @Test
    void acceptsCardValidUntilEndOfCurrentMonth() {
        assertThat(gateway.charge("4242424242424242", "11/26", "123", 100).approved()).isTrue();
    }

    @Test
    void declinesTestCardWithInsufficientFunds() {
        GatewayResult result = gateway.charge("4000 0000 0000 0002", "12/30", "123", 100);

        assertThat(result.approved()).isFalse();
        assertThat(result.message()).contains("коштів");
    }
}