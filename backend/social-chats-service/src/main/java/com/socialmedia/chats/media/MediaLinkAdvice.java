package com.socialmedia.chats.media;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

/**
 * Turns every S3 link in a JSON response (group photos, profile pictures,
 * message media) into a signed media link served by social-service. The S3
 * bucket is private, so the raw links this service used to return gave 403.
 */
@RestControllerAdvice
@RequiredArgsConstructor
public class MediaLinkAdvice implements ResponseBodyAdvice<Object> {

    private final MediaLinks mediaLinks;
    private final ObjectMapper objectMapper;

    @Override
    public boolean supports(MethodParameter returnType, Class<? extends HttpMessageConverter<?>> converterType) {
        return true;
    }

    @Override
    public Object beforeBodyWrite(Object body, MethodParameter returnType, MediaType contentType,
            Class<? extends HttpMessageConverter<?>> converterType, ServerHttpRequest request, ServerHttpResponse response) {
        if (body == null || body instanceof CharSequence || body instanceof Number || body instanceof Boolean
                || body instanceof byte[] || !MediaType.APPLICATION_JSON.isCompatibleWith(contentType)) {
            return body;
        }
        JsonNode tree = objectMapper.valueToTree(body);
        rewrite(tree);
        return tree;
    }

    private String link(JsonNode v) {
        if (!v.isTextual()) return null;
        String t = v.asText();
        if (!t.startsWith("https://") || !(t.contains(".amazonaws.com/") || mediaLinks.isOwnLink(t))) return null;
        String key = MediaLinks.keyOf(t);
        return key == null ? null : mediaLinks.linkFor(key);
    }

    private void rewrite(JsonNode node) {
        if (node.isObject()) {
            var it = ((ObjectNode) node).fields();
            while (it.hasNext()) {
                var e = it.next();
                String l = link(e.getValue());
                if (l != null) e.setValue(objectMapper.getNodeFactory().textNode(l));
                else rewrite(e.getValue());
            }
        } else if (node.isArray()) {
            ArrayNode arr = (ArrayNode) node;
            for (int i = 0; i < arr.size(); i++) {
                String l = link(arr.get(i));
                if (l != null) arr.set(i, objectMapper.getNodeFactory().textNode(l));
                else rewrite(arr.get(i));
            }
        }
    }
}
