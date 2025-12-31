package com.example.idempotency.config;

import com.hazelcast.config.Config;
import com.hazelcast.config.MapConfig;
import com.hazelcast.core.Hazelcast;
import com.hazelcast.core.HazelcastInstance;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Hazelcast configuration for idempotency framework
 */
@Configuration
@ConditionalOnProperty(name = "idempotency.provider", havingValue = "hazelcast")
public class HazelcastConfig {
    
    @Bean
    public Config hazelcastConfig() {
        Config config = new Config();
        config.setClusterName("idempotency-cluster");
        
        // Configure idempotency map
        MapConfig mapConfig = new MapConfig("idempotency-map");
        mapConfig.setTimeToLiveSeconds(86400); // 24 hours default TTL
        mapConfig.setMaxIdleSeconds(3600); // 1 hour idle timeout
        mapConfig.setBackupCount(1); // One backup for redundancy
        mapConfig.setAsyncBackupCount(1); // One async backup
        
        config.addMapConfig(mapConfig);
        
        // Network configuration for local development
        config.getNetworkConfig().setPort(5701);
        config.getNetworkConfig().setPortAutoIncrement(true);
        config.getNetworkConfig().getJoin().getMulticastConfig().setEnabled(false);
        config.getNetworkConfig().getJoin().getTcpIpConfig().setEnabled(false);
        
        return config;
    }
    
    @Bean
    public HazelcastInstance hazelcastInstance(Config config) {
        return Hazelcast.newHazelcastInstance(config);
    }
}
