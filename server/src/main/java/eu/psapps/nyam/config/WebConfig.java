package eu.psapps.nyam.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** The React app routes on the client: its paths (not /api, not files) get index.html. */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    @Override
    public void addViewControllers(ViewControllerRegistry registry) {
        registry.addViewController("/{path:^(?!api|actuator|assets|mcp)[\\w-]+}").setViewName("forward:/index.html");
        registry.addViewController("/{path:^(?!api|actuator|assets|mcp)[\\w-]+}/**").setViewName("forward:/index.html");
    }
}
