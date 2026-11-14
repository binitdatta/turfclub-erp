package com.rollingstone.turfclub.common.persistence;

import javax.sql.DataSource;

import org.springframework.beans.BeansException;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.stereotype.Component;

/** Wraps the auto-configured Hikari DataSource in {@link ActorAwareDataSource}. */
@Component
public class ActorAwareDataSourcePostProcessor implements BeanPostProcessor {

    @Override
    public Object postProcessAfterInitialization(Object bean, String beanName) throws BeansException {
        if (bean instanceof DataSource dataSource && !(bean instanceof ActorAwareDataSource)) {
            return new ActorAwareDataSource(dataSource);
        }
        return bean;
    }
}
