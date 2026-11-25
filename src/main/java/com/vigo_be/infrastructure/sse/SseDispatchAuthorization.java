package com.vigo_be.infrastructure.sse;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;

/** Chỉ cho phép dispatch hoàn tất của chính request SSE đã được controller xác thực. */
public final class SseDispatchAuthorization {

    private static final String ATTRIBUTE = SseDispatchAuthorization.class.getName() + ".authorizedPath";

    private SseDispatchAuthorization() {
    }

    public static void markAuthorized(HttpServletRequest request) {
        request.setAttribute(ATTRIBUTE, request.getRequestURI());
    }

    public static boolean isAuthorizedAsyncDispatch(HttpServletRequest request) {
        return request.getDispatcherType() == DispatcherType.ASYNC
                && "GET".equals(request.getMethod())
                && request.getRequestURI().equals(request.getAttribute(ATTRIBUTE));
    }
}
