package com.vigo_be.infrastructure.sse;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "app.sse")
public class SseSettings {

    @Min(1000)
    private long heartbeatMs = 20000;
    @Min(10000)
    private long connectionTimeoutMs = 120000;
    @Min(1000)
    private long writeTimeoutMs = 10000;
    @Min(1)
    private int maxConnections = 200;
    @Min(1)
    private int maxConnectionsPerUser = 5;
    @Min(1)
    private int pendingEventsPerConnection = 32;
    @Min(1)
    @Max(64)
    private int writerThreads = 8;
    @Min(1)
    private int writerQueueCapacity = 256;

    @AssertTrue(message = "SSE heartbeat phải nhỏ hơn timeout kết nối")
    public boolean isHeartbeatBeforeTimeout() {
        return heartbeatMs < connectionTimeoutMs;
    }
}
