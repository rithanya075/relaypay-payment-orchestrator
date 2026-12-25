package com.relaypay;

import com.relaypay.util.CurrencyUtils;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CurrencyUtilsTest {
    @Test
    void defaultsToInrAndValidatesIsoCodes() {
        assertThat(CurrencyUtils.validateAndNormalizeCurrency(null)).isEqualTo("INR");
        assertThat(CurrencyUtils.validateAndNormalizeCurrency("")).isEqualTo("INR");
        assertThat(CurrencyUtils.validateAndNormalizeCurrency("   ")).isEqualTo("INR");
        assertThat(CurrencyUtils.validateAndNormalizeCurrency("inr")).isEqualTo("INR");
        assertThat(CurrencyUtils.validateAndNormalizeCurrency(" inr ")).isEqualTo("INR");
        assertThat(CurrencyUtils.validateAndNormalizeCurrency("sgd")).isEqualTo("SGD");

        assertThatThrownBy(() -> CurrencyUtils.validateAndNormalizeCurrency("IN"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> CurrencyUtils.validateAndNormalizeCurrency("123"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> CurrencyUtils.validateAndNormalizeCurrency("ZZZ"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void formatsInrWithIndianGroupingAndRupeeSymbol() {
        assertThat(CurrencyUtils.formatInr(100000L)).isEqualTo("₹1,000");
        assertThat(CurrencyUtils.formatInr(149950L)).isEqualTo("₹1,499.50");
        assertThat(CurrencyUtils.formatInr(12345600L)).isEqualTo("₹1,23,456");
        assertThat(CurrencyUtils.formatInr(1234567890L)).isEqualTo("₹1,23,45,678.90");
        assertThat(CurrencyUtils.formatInr(-50000L)).isEqualTo("-₹500");
    }
}
