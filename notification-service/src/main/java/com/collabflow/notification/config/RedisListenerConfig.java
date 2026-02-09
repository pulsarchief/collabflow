package com.collabflow.notification.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

import com.collabflow.common.messaging.TaskEvents;
import com.collabflow.notification.service.TaskUpdateListener;

import lombok.RequiredArgsConstructor;

@Configuration
@RequiredArgsConstructor
public class RedisListenerConfig {

    private final RedisConnectionFactory connectionFactory;
    private final TaskUpdateListener taskUpdateListener;

    @Bean
    public ChannelTopic taskUpdatesTopic() {
        return new ChannelTopic(TaskEvents.CHANNEL);
    }

    @Bean
    public RedisMessageListenerContainer redisContainer(ChannelTopic taskUpdatesTopic) {
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connectionFactory);
        container.addMessageListener(taskUpdateListener, taskUpdatesTopic);
        return container;
    }
}
