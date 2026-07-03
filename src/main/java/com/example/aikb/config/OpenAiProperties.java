package com.example.aikb.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Data
@ConfigurationProperties(prefix = "openai")
public class OpenAiProperties {

    /**
     * OpenAI API key, recommended to inject through environment variable OPENAI_API_KEY.
     */
    private String apiKey;

    /**
     * OpenAI base URL, default is https://api.openai.com.
     */
    private String baseUrl = "https://api.openai.com";

    /**
     * Model name, for example gpt-4o-mini.
     */
    private String model = "gpt-4o-mini";

    /**
     * HTTP connection timeout in seconds.
     */
    private int connectTimeoutSeconds = 10;

    /**
     * HTTP read timeout in seconds.
     */
    private int readTimeoutSeconds = 120;

    /**
     * Sampling temperature.
     */
    private double temperature = 0.2D;
}
