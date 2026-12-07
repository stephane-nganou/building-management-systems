package com.bms.user;

import com.bms.common.exception.ApiException;
import com.bms.common.exception.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Refuses a suspended account everything, a browser session opened before the
 * suspension included; disabling the account in Keycloak only stops new sign
 * ins. An interceptor rather than a filter, so the controller advice answers the
 * refusal in the same envelope as every other error.
 */
@Component
public class SuspensionInterceptor implements HandlerInterceptor {

    private final CurrentUserService currentUser;

    public SuspensionInterceptor(CurrentUserService currentUser) {
        this.currentUser = currentUser;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (currentUser.isSuspended()) {
            throw new ApiException(ErrorCode.ACCOUNT_SUSPENDED);
        }
        return true;
    }
}
