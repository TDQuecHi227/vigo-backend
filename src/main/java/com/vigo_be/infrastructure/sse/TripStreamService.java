package com.vigo_be.infrastructure.sse;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

import jakarta.annotation.PreDestroy;
import org.bson.types.ObjectId;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Service
public class TripStreamService implements TripStreamLifecycle {

    private final TripStreamAccess access;
    private final SseSettings settings;
    private final Executor writer;
    private final Map<String, Connection> connections = new ConcurrentHashMap<>();

    public TripStreamService(TripStreamAccess access, SseSettings settings,
                             @Qualifier("tripSseWriter") Executor writer) {
        this.access = access;
        this.settings = settings;
        this.writer = writer;
    }

    public SseEmitter subscribe(ObjectId tripId, String authorization) {
        String token = access.bearerToken(authorization);
        TripStreamIdentity identity = access.authorize(tripId, token);
        SseEmitter emitter = newEmitter(settings.getConnectionTimeoutMs());
        Connection connection = new Connection(tripId, identity, token, emitter);

        synchronized (connections) {
            long userConnections = 0;
            for (Connection existing : connections.values()) {
                if (existing.identity.getUserId().equals(identity.getUserId())) {
                    userConnections++;
                }
            }
            if (connections.size() >= settings.getMaxConnections() || userConnections >= settings.getMaxConnectionsPerUser()) {
                throw new TripStreamException(HttpStatus.TOO_MANY_REQUESTS, "STREAM_LIMIT_REACHED", "Đã đạt giới hạn kết nối SSE.");
            }
            connections.put(connection.id, connection);
        }
        emitter.onCompletion(() -> close(connection, false));
        emitter.onError(error -> close(connection, false));
        emitter.onTimeout(() -> close(connection, true));
        enqueue(connection, new Frame(FrameType.READY, null));
        if (!connections.containsKey(connection.id)) {
            throw new TripStreamException(HttpStatus.SERVICE_UNAVAILABLE, "STREAM_UNAVAILABLE", "Chưa thể mở kết nối SSE.");
        }
        return emitter;
    }

    protected SseEmitter newEmitter(long timeout) {
        return new SseEmitter(timeout);
    }

    @EventListener
    public void onTripEvent(TripEvent event) {
        if (!ObjectId.isValid(event.getTripId())) {
            return;
        }
        ObjectId tripId = new ObjectId(event.getTripId());
        for (Connection connection : connections.values()) {
            if (connection.tripId.equals(tripId)) {
                enqueue(connection, new Frame(FrameType.EVENT, event));
            }
        }
    }

    @Scheduled(fixedDelayString = "${app.sse.check-interval-ms:1000}", scheduler = "tripSseScheduler")
    public void heartbeatTick() {
        checkConnections(Instant.now());
    }

    void checkConnections(Instant now) {
        long currentTime = now.toEpochMilli();
        for (Connection connection : connections.values()) {
            boolean stalled;
            boolean heartbeat;
            synchronized (connection) {
                stalled = connection.writeStartedAt > 0
                        && currentTime - connection.writeStartedAt >= settings.getWriteTimeoutMs();
                heartbeat = currentTime - connection.lastHeartbeatAt >= settings.getHeartbeatMs();
                if (heartbeat) {
                    connection.lastHeartbeatAt = currentTime;
                }
            }
            if (stalled) {
                close(connection, true);
            } else if (heartbeat) {
                enqueue(connection, new Frame(FrameType.HEARTBEAT, null));
            }
        }
    }

    @Override
    public void closeUserAfterCommit(ObjectId tripId, ObjectId userId) {
        afterCommit(() -> {
            for (Connection connection : connections.values()) {
                if (connection.tripId.equals(tripId) && connection.identity.getUserId().equals(userId)) {
                    close(connection, true);
                }
            }
        });
    }

    @Override
    public void closeTripAfterCommit(ObjectId tripId) {
        afterCommit(() -> {
            for (Connection connection : connections.values()) {
                if (connection.tripId.equals(tripId)) {
                    close(connection, true);
                }
            }
        });
    }

    private void afterCommit(Runnable action) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || !TransactionSynchronizationManager.isSynchronizationActive()
                || TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
            throw new IllegalStateException("Stream cleanup requires an active write transaction");
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                action.run();
            }
        });
    }

    private void enqueue(Connection connection, Frame frame) {
        boolean startWriter = false;
        boolean overflow = false;
        synchronized (connection) {
            if (connection.closed) {
                return;
            }
            if (connection.pending.size() >= settings.getPendingEventsPerConnection()) {
                overflow = true;
            } else {
                connection.pending.addLast(frame);
                if (!connection.draining) {
                    connection.draining = true;
                    startWriter = true;
                }
            }
        }
        if (overflow) {
            close(connection, true);
        } else if (startWriter) {
            try {
                writer.execute(() -> drain(connection));
            } catch (RejectedExecutionException exception) {
                close(connection, true);
            }
        }
    }

    private void drain(Connection connection) {
        while (true) {
            Frame frame;
            synchronized (connection) {
                if (connection.closed || connection.pending.isEmpty()) {
                    connection.draining = false;
                    return;
                }
                frame = connection.pending.removeFirst();
                connection.writeStartedAt = System.currentTimeMillis();
            }
            try {
                // Kiểm tra trước mỗi lần gửi, kể cả event đã nằm trong queue trước khi thu hồi quyền.
                TripStreamIdentity current = access.authorize(connection.tripId, connection.token);
                if (!sameIdentity(connection.identity, current)) {
                    close(connection, true);
                    return;
                }
                // Hook có thể đóng stream trong lúc truy vấn auth đang chạy.
                // Kiểm tra lại queue lease ngay trước IO, không giữ lock khi ghi socket.
                synchronized (connection) {
                    if (connection.closed) {
                        return;
                    }
                }
                connection.emitter.send(eventBuilder(connection, frame));
            } catch (IOException exception) {
                // Servlet/Spring xử lý lỗi socket; chỉ dọn registry, không completeWithError lần nữa.
                close(connection, false);
                return;
            } catch (RuntimeException exception) {
                // Không còn quyền/session hoặc không kiểm tra được quyền: đóng, không gửi tiếp.
                close(connection, true);
                return;
            } finally {
                synchronized (connection) {
                    connection.writeStartedAt = 0;
                }
            }
        }
    }

    private boolean sameIdentity(TripStreamIdentity expected, TripStreamIdentity current) {
        return expected.getUserId().equals(current.getUserId())
                && expected.getSessionId().equals(current.getSessionId())
                && expected.getMembershipId().equals(current.getMembershipId());
    }

    private SseEmitter.SseEventBuilder eventBuilder(Connection connection, Frame frame) {
        if (frame.type == FrameType.HEARTBEAT) {
            return SseEmitter.event().comment("heartbeat");
        }
        if (frame.type == FrameType.READY) {
            return SseEmitter.event().name("STREAM_READY")
                    .data(Map.of("tripId", connection.tripId.toHexString()), MediaType.APPLICATION_JSON);
        }
        return SseEmitter.event().id(frame.event.getEventId()).name(frame.event.getType().name())
                .data(frame.event, MediaType.APPLICATION_JSON);
    }

    private void close(Connection connection, boolean completeEmitter) {
        synchronized (connection) {
            if (connection.closed) {
                return;
            }
            connection.closed = true;
            connection.pending.clear();
        }
        connections.remove(connection.id, connection);
        if (completeEmitter) {
            try {
                // Không để complete chờ một socket chậm ngay trên request ghi/afterCommit.
                writer.execute(connection.emitter::complete);
            } catch (RejectedExecutionException exception) {
                // Đã loại khỏi registry. Servlet timeout/onError sẽ giải phóng response còn lại.
            }
        }
    }

    int connectionCount() {
        return connections.size();
    }

    @PreDestroy
    public void shutdown() {
        for (Connection connection : connections.values()) {
            close(connection, true);
        }
    }

    private enum FrameType { READY, HEARTBEAT, EVENT }

    private static class Frame {
        private final FrameType type;
        private final TripEvent event;

        private Frame(FrameType type, TripEvent event) {
            this.type = type;
            this.event = event;
        }
    }

    private static class Connection {
        private final String id = UUID.randomUUID().toString();
        private final ObjectId tripId;
        private final TripStreamIdentity identity;
        // Chỉ giữ trong bộ nhớ khi kết nối còn sống; không getter/toString/log/serialize token.
        private final String token;
        private final SseEmitter emitter;
        private final ArrayDeque<Frame> pending = new ArrayDeque<>();
        private boolean draining;
        private boolean closed;
        private long writeStartedAt;
        private long lastHeartbeatAt = System.currentTimeMillis();

        private Connection(ObjectId tripId, TripStreamIdentity identity, String token, SseEmitter emitter) {
            this.tripId = tripId;
            this.identity = identity;
            this.token = token;
            this.emitter = emitter;
        }
    }
}
