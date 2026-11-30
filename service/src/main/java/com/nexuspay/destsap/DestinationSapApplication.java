package com.nexuspay.destsap;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** Destination SAP: NexusPay participant service. See the repository README for its role and flows. */
@SpringBootApplication
public class DestinationSapApplication {

    public static void main(String[] args) {
        SpringApplication.run(DestinationSapApplication.class, args);
    }
}
