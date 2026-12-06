package com.openbot.chat.service;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.function.Consumer;

import com.openbot.chat.domain.AgentEventRecord;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Service;

@Service
public class AgentEventBroker implements SmartLifecycle {

    private final Map<String, Set<Consumer<AgentEventRecord>>> listeners = new ConcurrentHashMap<>();
    private volatile boolean running;

    public Subscription subscribe(String threadId, Consumer<AgentEventRecord> listener) {
        Set<Consumer<AgentEventRecord>> threadListeners = listeners.computeIfAbsent(
                threadId,
                ignored -> new CopyOnWriteArraySet<>()
        );
        threadListeners.add(listener);
        return new Subscription() {

            @Override
            public boolean isOpen() {
                return threadListeners.contains(listener);
            }

            @Override
            public void close() {
            threadListeners.remove(listener);
            if (threadListeners.isEmpty()) {
                listeners.remove(threadId, threadListeners);
            }
            }
        };
    }

    public void publish(AgentEventRecord event) {
        Set<Consumer<AgentEventRecord>> threadListeners = listeners.get(event.getThreadId());
        if (threadListeners == null) {
            return;
        }
        for (Consumer<AgentEventRecord> listener : threadListeners) {
            listener.accept(event);
        }
    }

    @Override
    public void start() {
        running = true;
    }

    @Override
    public void stop() {
        running = false;
        listeners.values().forEach(Set::clear);
        listeners.clear();
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @Override
    public int getPhase() {
        return Integer.MAX_VALUE;
    }

    public interface Subscription extends AutoCloseable {

        @Override
        void close();

        boolean isOpen();
    }
}
