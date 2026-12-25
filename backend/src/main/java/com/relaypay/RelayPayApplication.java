package com.relaypay;

import com.relaypay.util.CurrencyUtils;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.util.Locale;

@SpringBootApplication
@EnableScheduling
public class RelayPayApplication {
    public static void main(String[] args) {
        Locale.setDefault(CurrencyUtils.DEFAULT_LOCALE);
        SpringApplication.run(RelayPayApplication.class, args);
    }
}
