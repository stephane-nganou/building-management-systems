package com.bms;

import com.bms.config.ApiVersion;
import com.bms.config.FrontendProperties;
import com.bms.identity.KeycloakProperties;
import com.bms.signing.SigningProperties;
import com.bms.subscription.SubscriptionProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableJpaAuditing
@EnableScheduling
@EnableConfigurationProperties({ApiVersion.class, KeycloakProperties.class, FrontendProperties.class, SubscriptionProperties.class,
        SigningProperties.class})
public class BuildingManagementApplication {

    public static void main(String[] args) {
        SpringApplication.run(BuildingManagementApplication.class, args);
    }
}
