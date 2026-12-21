package com.skyroute.ignav;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/** Entry point of the SkyRoute Ignav provider adapter. */
@SpringBootApplication
@ConfigurationPropertiesScan
public class ProviderIgnavApplication {

    public static void main(String[] args) {
        SpringApplication.run(ProviderIgnavApplication.class, args);
    }
}
