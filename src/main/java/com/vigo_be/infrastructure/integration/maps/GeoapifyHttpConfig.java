package com.vigo_be.infrastructure.integration.maps;

import java.net.http.HttpClient;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
public class GeoapifyHttpConfig {
    @Bean("geoapifyRestClient")
    RestClient geoapifyRestClient(GeoapifySettings settings) {
        HttpClient http = HttpClient.newBuilder().connectTimeout(settings.getConnectTimeout())
                .followRedirects(HttpClient.Redirect.NEVER).build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(settings.getReadTimeout());
        return RestClient.builder().baseUrl("https://api.geoapify.com").requestFactory(factory).build();
    }
}
