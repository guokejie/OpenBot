package com.openbot.common.http;

import java.net.InetSocketAddress;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;

import org.springframework.http.client.JdkClientHttpRequestFactory;

public final class OutboundHttp {

    private OutboundHttp() {
    }

    public static JdkClientHttpRequestFactory requestFactory(String proxyUrl, String setting) {
        HttpClient.Builder client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5));
        if (!proxyUrl.isBlank()) {
            client.proxy(httpProxy(proxyUrl.strip(), setting));
        }
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(client.build());
        factory.setReadTimeout(Duration.ofSeconds(15));
        return factory;
    }

    private static ProxySelector httpProxy(String proxyUrl, String setting) {
        try {
            URI uri = URI.create(proxyUrl);
            if ("http".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null
                    && uri.getPort() > 0 && uri.getPort() <= 65535
                    && uri.getUserInfo() == null && uri.getQuery() == null && uri.getFragment() == null
                    && (uri.getPath().isEmpty() || "/".equals(uri.getPath()))) {
                return ProxySelector.of(InetSocketAddress.createUnresolved(uri.getHost(), uri.getPort()));
            }
        } catch (IllegalArgumentException exception) {
            // Do not include the configured URL in the error message.
        }
        throw new IllegalArgumentException(setting + " 必须是 http://主机:端口 格式的 HTTP 代理地址");
    }
}
