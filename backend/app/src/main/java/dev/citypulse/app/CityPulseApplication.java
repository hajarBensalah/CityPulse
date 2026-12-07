package dev.citypulse.app;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication(scanBasePackages = "dev.citypulse")
public class CityPulseApplication {

    public static void main(String[] args) {
        SpringApplication.run(CityPulseApplication.class, args);
    }
}
