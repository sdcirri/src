package it.sdc.src.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import java.net.URI;

@ConfigurationProperties(prefix = "storage.s3")
public record S3Properties(URI endpoint, String region, String avatarBucket) {}
