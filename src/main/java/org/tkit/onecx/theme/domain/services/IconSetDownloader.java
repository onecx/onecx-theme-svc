package org.tkit.onecx.theme.domain.services;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.net.URI;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.client.ClientRequestContext;
import jakarta.ws.rs.client.ClientRequestFilter;
import jakarta.ws.rs.core.Response;

import org.eclipse.microprofile.rest.client.annotation.RegisterProvider;
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;

/**
 * Downloads an iconset from an arbitrary url. The url is passed to the client
 * per request by the {@link Url} parameter and set as the absolute request uri
 * by {@link UrlFilter}, the configured target of the client is only a
 * placeholder. Implemented by the REST Client extension, which is native image
 * friendly in contrast to the JDK HttpClient.
 */
@RegisterRestClient(configKey = "icon-set-downloader")
@RegisterProvider(IconSetDownloader.UrlFilter.class)
public interface IconSetDownloader {

    /** Downloads the resource of the url set by {@link Url}. */
    @GET
    Response download(@Url URI url);

    /** Marks the parameter with the absolute url of the request. */
    @Retention(RetentionPolicy.RUNTIME)
    @Target(ElementType.PARAMETER)
    @interface Url {
    }

    /**
     * Sets the absolute request uri from the {@link Url} parameter, which is
     * stored by the REST Client as invocation context property.
     */
    class UrlFilter implements ClientRequestFilter {

        @Override
        public void filter(ClientRequestContext context) {
            // the REST Client stores the invocation parameters as a list
            var parameters = (java.util.List<?>) context
                    .getProperty("io.quarkus.rest.client.invokedMethodParameters");
            if (parameters != null) {
                for (var value : parameters) {
                    if (value instanceof URI uri) {
                        context.setUri(uri);
                        return;
                    }
                }
            }
        }
    }
}