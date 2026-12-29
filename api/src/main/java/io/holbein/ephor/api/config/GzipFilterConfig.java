package io.holbein.ephor.api.config;

import io.holbein.ephor.api.filter.GzipDecompressionFilter;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class GzipFilterConfig {

    @Bean
    public FilterRegistrationBean<GzipDecompressionFilter> gzipDecompressionFilter() {
        FilterRegistrationBean<GzipDecompressionFilter> registration = new FilterRegistrationBean<>();
        registration.setFilter(new GzipDecompressionFilter());
        registration.addUrlPatterns("/scans/ingest", "/sbom/ingest");
        registration.setOrder(1);
        return registration;
    }
}
