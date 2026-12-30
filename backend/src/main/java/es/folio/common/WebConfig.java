package es.folio.common;

import java.io.IOException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.PathResourceResolver;

/** Sirve la SPA compilada; las rutas del cliente devuelven index.html, las de API nunca. */
@Configuration
class WebConfig implements WebMvcConfigurer {
    private final String location;

    WebConfig(@Value("${spring.web.resources.static-locations}") String location) {
        this.location = location;
    }

    /** El manejador de recursos rechaza la ruta vacía. */
    @Override
    public void addViewControllers(ViewControllerRegistry r) {
        r.addViewController("/").setViewName("forward:/index.html");
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry r) {
        r.addResourceHandler("/assets/**").addResourceLocations(location + "assets/").setCacheControl(CacheControl.maxAge(java.time.Duration.ofDays(365)).cachePublic().immutable());
        r.addResourceHandler("/**").addResourceLocations(location).setCacheControl(CacheControl.noCache()).resourceChain(true).addResolver(new PathResourceResolver() {
            @Override
            protected Resource getResource(String path, Resource root) throws IOException {
                Resource found = super.getResource(path, root);
                if (found != null) return found;
                boolean clientRoute = !path.startsWith("api/") && !path.startsWith("mcp") && !path.startsWith("assets/") && !path.startsWith("actuator") && !path.contains(".");
                return clientRoute ? super.getResource("index.html", root) : null;
            }
        });
    }
}
