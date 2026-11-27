package io.github.srvnt.settleup.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("settleup.cors")
public record CorsProperties(List<String> allowedOrigins) {
}
