package uk.gov.hmcts.reform.professionalapi.util;

import feign.Response;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.cfg.ConstructorDetector;
import tools.jackson.databind.json.JsonMapper;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;


@SuppressWarnings("unchecked")
public class JsonFeignResponseUtil {
    private static final JsonMapper json = JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
            // Match JacksonConfiguration: prefer no-arg when present (Boot 3 parity)
            .constructorDetector(
                    ConstructorDetector.DEFAULT.withAllowImplicitWithDefaultConstructor(false))
            .build();

    private JsonFeignResponseUtil() {

    }

    public static Optional<Object> decode(Response response, Object clazz) {
        Optional<Object> result = Optional.empty();
        try {
            BufferedReader reader = openBufferedReader(response);
            if (reader != null && hasContent(reader)) {
                result = Optional.of(json.readValue(reader, (Class<Object>) clazz));
            }
        } catch (Exception e) {
            result = Optional.empty();
        }
        return result;
    }

    public static ResponseEntity<Object> toResponseEntity(Response response, Object clazz) {
        ResponseEntity<Object> result;
        if (response == null) {
            result = ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        } else {
            Optional<Object> payload = decode(response, clazz);
            result = ResponseEntity
                    .status(HttpStatus.valueOf(response.status()))
                    .headers(convertHeaders(response.headers()))
                    .body(payload.orElse(null));
        }
        return result;
    }

    public static HttpHeaders convertHeaders(Map<String, Collection<String>> responseHeaders) {
        HttpHeaders responseEntityHeaders = new HttpHeaders();
        if (responseHeaders != null) {
            responseHeaders.entrySet().forEach(e -> {
                if (e.getKey() != null && !(e.getKey().equalsIgnoreCase("request-context") || e.getKey()
                        .equalsIgnoreCase("x-powered-by") || e.getKey()
                        .equalsIgnoreCase("content-length") || e.getKey()
                        .equalsIgnoreCase("transfer-encoding"))) {
                    Collection<String> values = e.getValue() != null ? e.getValue() : List.of();
                    responseEntityHeaders.put(e.getKey(), new ArrayList<>(values));
                }
            });
        }
        return responseEntityHeaders;
    }

    private static BufferedReader openBufferedReader(Response response) throws IOException {
        BufferedReader reader = null;
        Response.Body body = response == null ? null : response.body();
        Reader rawReader = body == null ? null : body.asReader(Charset.defaultCharset());
        if (rawReader != null) {
            // Buffer so empty-body probe works; Feign InputStreamReaders often lack mark support
            reader = rawReader instanceof BufferedReader buffered
                    ? buffered
                    : new BufferedReader(rawReader);
        }
        return reader;
    }

    private static boolean hasContent(BufferedReader reader) throws IOException {
        reader.mark(1);
        boolean hasContent = reader.read() >= 0;
        if (hasContent) {
            reader.reset();
        }
        return hasContent;
    }
}
