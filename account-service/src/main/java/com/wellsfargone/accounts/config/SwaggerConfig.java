package com.wellsfargone.accounts.config;

import java.lang.reflect.Field;
import java.util.List;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.ReflectionUtils;
import org.springframework.web.servlet.mvc.method.RequestMappingInfoHandlerMapping;
import springfox.documentation.builders.PathSelectors;
import springfox.documentation.builders.RequestHandlerSelectors;
import springfox.documentation.service.ApiInfo;
import springfox.documentation.spi.DocumentationType;
import springfox.documentation.spring.web.plugins.Docket;
import springfox.documentation.spring.web.plugins.WebMvcRequestHandlerProvider;

@Configuration
public class SwaggerConfig {

    @Bean
    public Docket accountsApi() {
        return new Docket(DocumentationType.OAS_30)
                .apiInfo(
                        new ApiInfo(
                                "Account Service",
                                "Wells Fargone deposit account master",
                                "3.8",
                                null,
                                null,
                                null,
                                null,
                                java.util.Collections.emptyList()))
                .select()
                .apis(RequestHandlerSelectors.basePackage("com.wellsfargone.accounts.web"))
                .paths(PathSelectors.ant("/api/**"))
                .build();
    }

    /**
     * springfox 3.0.0 cannot read handler mappings that use Spring's PathPatternParser, which is
     * what Actuator's endpoint mappings use on Boot 2.6+, and fails at startup with an NPE in
     * documentationPluginsBootstrapper (springfox issue #3462, never fixed upstream). Hiding those
     * mappings from springfox only affects doc generation: actuator paths were never documented.
     */
    @Bean
    public static BeanPostProcessor springfoxHandlerMappingFilter() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String beanName) {
                if (bean instanceof WebMvcRequestHandlerProvider) {
                    List<RequestMappingInfoHandlerMapping> mappings = handlerMappings(bean);
                    mappings.removeIf(mapping -> mapping.getPatternParser() != null);
                }
                return bean;
            }

            @SuppressWarnings("unchecked")
            private List<RequestMappingInfoHandlerMapping> handlerMappings(Object bean) {
                Field field = ReflectionUtils.findField(bean.getClass(), "handlerMappings");
                ReflectionUtils.makeAccessible(field);
                return (List<RequestMappingInfoHandlerMapping>)
                        ReflectionUtils.getField(field, bean);
            }
        };
    }
}
