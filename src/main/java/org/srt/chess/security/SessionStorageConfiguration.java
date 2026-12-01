package org.srt.chess.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.ConversionService;
import org.springframework.core.convert.converter.Converter;
import org.springframework.core.convert.support.GenericConversionService;
import org.springframework.core.serializer.support.DeserializingConverter;
import org.springframework.core.serializer.support.SerializationFailedException;
import org.springframework.core.serializer.support.SerializingConverter;

/**
 * How Spring Session JDBC turns session attributes, such as the login, into bytes for Postgres and back (ADR 0019).
 * <p>
 * The same Java serialization as Spring Session's default, with one difference: a stored attribute that can't be read
 * any more, for example written by an older, incompatible version of a class, is treated as missing. The user is then
 * logged out and can log in again. Spring Session's default throws instead, inside its filter, before Spring Security
 * and our error handling run: the browser would get a 500 on every request, the login page included, until the
 * cookie expires.
 */
@Configuration(proxyBeanMethods = false)
class SessionStorageConfiguration {

    private static final Logger log = LoggerFactory.getLogger(SessionStorageConfiguration.class);

    /**
     * Spring Session looks for a conversion service by this name.
     */
    @Bean("springSessionConversionService")
    ConversionService springSessionConversionService() {
        DeserializingConverter deserializer = new DeserializingConverter(getClass().getClassLoader());
        Converter<byte[], Object> missingIfUnreadable = bytes -> {
            try {
                return deserializer.convert(bytes);
            } catch (SerializationFailedException e) {
                // Without the bytes or the session id: they could be used to log in.
                log.warn("Ignored a session attribute that can't be read any more: {}", e.getMessage());
                return null;
            }
        };
        GenericConversionService conversionService = new GenericConversionService();
        conversionService.addConverter(Object.class, byte[].class, new SerializingConverter());
        conversionService.addConverter(byte[].class, Object.class, missingIfUnreadable);
        return conversionService;
    }
}
