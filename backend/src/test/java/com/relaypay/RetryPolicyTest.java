package com.relaypay;

import com.relaypay.resilience.RetryPolicy;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class RetryPolicyTest {
    @Test
    void computesBoundedExponentialBackoffWithJitter() {
        long d1 = RetryPolicy.computeBackoffMs(1, 100, 1000);
        long d3 = RetryPolicy.computeBackoffMs(3, 100, 1000);
        long d10 = RetryPolicy.computeBackoffMs(10, 100, 1000);

        assertThat(d1).isBetween(25L, 100L);
        assertThat(d3).isBetween(100L, 400L);
        assertThat(d10).isBetween(250L, 1000L);
    }
}
