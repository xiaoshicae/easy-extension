package io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure;

import io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.model.Response;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodReturnValueHandler;
import org.springframework.web.method.support.ModelAndViewContainer;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;

/**
 * Writes the answers of the admin API the way the page reads them. What the application does to its own JSON, such as a
 * naming strategy, leaving out empty fields or an envelope around every answer, does not apply.
 */
final class AdminResponseHandler implements HandlerMethodReturnValueHandler {
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** Only for the admin itself: an application may use the same envelope for its own endpoints. */
    @Override
    public boolean supportsReturnType(MethodParameter returnType) {
        Class<?> declaring = returnType.getContainingClass();
        return returnType.getParameterType() == Response.class && (EasyExtensionAdminAPI.class.isAssignableFrom(declaring)
                || GlobalExceptionHandler.class.isAssignableFrom(declaring));
    }

    @Override
    public void handleReturnValue(Object returnValue, MethodParameter returnType, ModelAndViewContainer container,
                                  NativeWebRequest request) throws IOException {
        container.setRequestHandled(true);
        byte[] json = JSON.writeValueAsBytes(returnValue);
        HttpServletResponse response = request.getNativeResponse(HttpServletResponse.class);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getOutputStream().write(json);
    }
}
