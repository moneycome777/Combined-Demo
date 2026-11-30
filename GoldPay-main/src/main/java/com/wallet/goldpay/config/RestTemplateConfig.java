package com.wallet.goldpay.config;

import com.wallet.goldpay.portal.OutboundTrafficInterceptor;
import com.wallet.goldpay.portal.TrafficLog;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;
import org.springframework.web.client.RestTemplate;
import org.apache.http.impl.client.CloseableHttpClient;
import org.apache.http.impl.client.HttpClients;
import org.apache.http.client.config.RequestConfig;
import org.apache.http.impl.conn.PoolingHttpClientConnectionManager;

@Configuration
public class RestTemplateConfig {

    private final TrafficLog trafficLog;

    @Value("${rest.template.connection.timeout:30000}")
    private int connectionTimeout;

    @Value("${rest.template.read.timeout:30000}")
    private int readTimeout;

    @Value("${rest.template.max.total.connections:100}")
    private int maxTotalConnections;

    @Value("${rest.template.max.connections.per.route:20}")
    private int maxConnectionsPerRoute;

    public RestTemplateConfig(TrafficLog trafficLog) {
        this.trafficLog = trafficLog;
    }

    @Bean
    public RestTemplate restTemplate() {
        PoolingHttpClientConnectionManager connectionManager = new PoolingHttpClientConnectionManager();
        connectionManager.setMaxTotal(maxTotalConnections);
        connectionManager.setDefaultMaxPerRoute(maxConnectionsPerRoute);

        RequestConfig requestConfig = RequestConfig.custom()
                .setConnectTimeout(connectionTimeout)
                .setConnectionRequestTimeout(connectionTimeout)
                .setSocketTimeout(readTimeout)
                .build();

        CloseableHttpClient httpClient = HttpClients.custom()
                .setConnectionManager(connectionManager)
                .setDefaultRequestConfig(requestConfig)
                .build();

        HttpComponentsClientHttpRequestFactory requestFactory = new HttpComponentsClientHttpRequestFactory(httpClient);
        requestFactory.setConnectTimeout(connectionTimeout);
        requestFactory.setReadTimeout(readTimeout);

        RestTemplate restTemplate = new RestTemplate(requestFactory);
        restTemplate.getInterceptors().add(new OutboundTrafficInterceptor(trafficLog));
        return restTemplate;
    }
}