package com.collabflow.task.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

import com.collabflow.common.messaging.WorkspaceEvents;
import com.collabflow.task.event.WorkspaceProjectionListener;

import lombok.RequiredArgsConstructor;

@Configuration
@RequiredArgsConstructor
public class WorkspaceEventRedisConfig {

    private final RedisConnectionFactory connectionFactory;
    private final WorkspaceProjectionListener workspaceProjectionListener;

    @Bean
    public ChannelTopic workspaceEventsTopic() {
        return new ChannelTopic(WorkspaceEvents.CHANNEL);
    }

    @Bean
    public RedisMessageListenerContainer workspaceRedisContainer(ChannelTopic workspaceEventsTopic) {
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connectionFactory);
        container.addMessageListener(workspaceProjectionListener, workspaceEventsTopic);
        return container;
    }
}
