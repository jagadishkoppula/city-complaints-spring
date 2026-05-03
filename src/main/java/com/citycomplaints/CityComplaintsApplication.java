package com.citycomplaints;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.event.EventListener;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.scheduling.annotation.EnableAsync;

/**
 * Application entry point.
 *
 * @EnableAsync activates the @Async executor used by WebhookService for
 * fire-and-forget webhook delivery — mirrors Python's asyncio.create_task().
 *
 * Virtual threads are enabled via spring.threads.virtual.enabled=true in
 * application.yml, which means all servlet request threads and @Async tasks
 * run as virtual threads (Java 21). Blocking JDBC calls are therefore cheap.
 */
@SpringBootApplication
@EnableAsync
public class CityComplaintsApplication {

    private static final Logger log = LoggerFactory.getLogger(CityComplaintsApplication.class);

    public static void main(String[] args) {
        SpringApplication.run(CityComplaintsApplication.class, args);
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onReady() {
        log.info("city_complaints_ready — all services initialized");
    }
}
