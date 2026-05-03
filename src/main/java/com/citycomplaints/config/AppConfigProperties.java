package com.citycomplaints.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Type-safe application configuration properties bound from application.yml
 * under the "app" prefix. Replaces Python app/config.py settings.
 */
@Component
@ConfigurationProperties(prefix = "app")
public class AppConfigProperties {

    // JWT settings
    private JwtConfig jwt = new JwtConfig();

    // Admin authentication
    private AdminConfig admin = new AdminConfig();

    // Embedding model configuration
    private EmbeddingConfig embedding = new EmbeddingConfig();

    // Geospatial settings
    private GeoConfig geo = new GeoConfig();

    // Grouping pipeline settings
    private GroupingConfig grouping = new GroupingConfig();

    // Webhook settings
    private WebhookConfig webhook = new WebhookConfig();

    // Getters and Setters
    public JwtConfig getJwt() { return jwt; }
    public void setJwt(JwtConfig jwt) { this.jwt = jwt; }

    public AdminConfig getAdmin() { return admin; }
    public void setAdmin(AdminConfig admin) { this.admin = admin; }

    public EmbeddingConfig getEmbedding() { return embedding; }
    public void setEmbedding(EmbeddingConfig embedding) { this.embedding = embedding; }

    public GeoConfig getGeo() { return geo; }
    public void setGeo(GeoConfig geo) { this.geo = geo; }

    public GroupingConfig getGrouping() { return grouping; }
    public void setGrouping(GroupingConfig grouping) { this.grouping = grouping; }

    public WebhookConfig getWebhook() { return webhook; }
    public void setWebhook(WebhookConfig webhook) { this.webhook = webhook; }

    public static class JwtConfig {
        private String secret = "change-me-in-production-use-256-bit-random-string";
        private String algorithm = "HS256";
        private Integer expireMinutes = 1440;

        public String getSecret() { return secret; }
        public void setSecret(String secret) { this.secret = secret; }
        public String getAlgorithm() { return algorithm; }
        public void setAlgorithm(String algorithm) { this.algorithm = algorithm; }
        public Integer getExpireMinutes() { return expireMinutes; }
        public void setExpireMinutes(Integer expireMinutes) { this.expireMinutes = expireMinutes; }
    }

    public static class AdminConfig {
        private String secret = "admin-secret-change-in-production";
        public String getSecret() { return secret; }
        public void setSecret(String secret) { this.secret = secret; }
    }

    public static class EmbeddingConfig {
        private String model = "all-MiniLM-L6-v2";
        private String modelPath = "models/all-MiniLM-L6-v2.onnx";
        private String vocabPath = "models/vocab.txt";
        public String getModel() { return model; }
        public void setModel(String model) { this.model = model; }
        public String getModelPath() { return modelPath; }
        public void setModelPath(String modelPath) { this.modelPath = modelPath; }
        public String getVocabPath() { return vocabPath; }
        public void setVocabPath(String vocabPath) { this.vocabPath = vocabPath; }
    }

    public static class GeoConfig {
        private Double radiusMeters = 200.0;
        private Integer h3Resolution = 10;
        public Double getRadiusMeters() { return radiusMeters; }
        public void setRadiusMeters(Double radiusMeters) { this.radiusMeters = radiusMeters; }
        public Integer getH3Resolution() { return h3Resolution; }
        public void setH3Resolution(Integer h3Resolution) { this.h3Resolution = h3Resolution; }
    }

    public static class GroupingConfig {
        private Integer windowDays = 30;
        private Double cosineThresholdAuto = 0.80;
        private Double cosineThresholdReview = 0.70;
        public Integer getWindowDays() { return windowDays; }
        public void setWindowDays(Integer windowDays) { this.windowDays = windowDays; }
        public Double getCosineThresholdAuto() { return cosineThresholdAuto; }
        public void setCosineThresholdAuto(Double cosineThresholdAuto) { this.cosineThresholdAuto = cosineThresholdAuto; }
        public Double getCosineThresholdReview() { return cosineThresholdReview; }
        public void setCosineThresholdReview(Double cosineThresholdReview) { this.cosineThresholdReview = cosineThresholdReview; }
    }

    public static class WebhookConfig {
        private Integer timeoutSeconds = 5;
        public Integer getTimeoutSeconds() { return timeoutSeconds; }
        public void setTimeoutSeconds(Integer timeoutSeconds) { this.timeoutSeconds = timeoutSeconds; }
    }
}
