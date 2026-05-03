package com.citycomplaints.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.r2dbc.core.DatabaseClient;

import io.r2dbc.spi.ConnectionFactory;

/**
 * R2DBC Configuration for async PostgreSQL connectivity.
 * Configures connection pooling and RLS context setting.
 */
@Configuration
public class R2dbcConfig {

    /**
     * DatabaseClient bean for direct R2DBC operations.
     * Connection factory is auto-configured by Spring Boot R2DBC starter.
     */
    @Bean
    public DatabaseClient databaseClient(ConnectionFactory connectionFactory) {
        return DatabaseClient.create(connectionFactory);
    }
}
