package com.collabflow.notification.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

import com.collabflow.common.messaging.TaskEvents;
import com.collabflow.common.messaging.WorkspaceEvents;
import com.collabflow.notification.service.TaskUpdateListener;
import com.collabflow.notification.service.WorkspaceEventListener;

import lombok.RequiredArgsConstructor;

@Configuration
@RequiredArgsConstructor
public class RedisListenerConfig {

    private final RedisConnectionFactory connectionFactory;
    private final TaskUpdateListener taskUpdateListener;
    private final WorkspaceEventListener workspaceEventListener;

    @Bean
    public ChannelTopic taskUpdatesTopic() {
        return new ChannelTopic(TaskEvents.CHANNEL);
    }

    @Bean
    public ChannelTopic workspaceEventsTopic() {
        return new ChannelTopic(WorkspaceEvents.CHANNEL);
    }

    @Bean
    public RedisMessageListenerContainer redisContainer(ChannelTopic taskUpdatesTopic,
            ChannelTopic workspaceEventsTopic) {
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connectionFactory);
        container.addMessageListener(taskUpdateListener, taskUpdatesTopic);
        container.addMessageListener(workspaceEventListener, workspaceEventsTopic);
        return container;
    }
}
