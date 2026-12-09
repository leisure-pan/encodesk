package com.echodesk.controller;

import com.echodesk.auth.AuthInterceptor;
import com.echodesk.auth.CurrentUserHolder;
import com.echodesk.common.ApiException;
import com.echodesk.common.ApiResponse;
import com.echodesk.common.ErrorCode;
import com.echodesk.dto.request.LoginRequest;
import com.echodesk.dto.response.DemoSummary;
import com.echodesk.dto.response.LoginResult;
import com.echodesk.dto.response.MeView;
import com.echodesk.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;
    private final boolean demoMode;

    public AuthController(AuthService authService,
                          @Value("${echodesk.demo-mode:true}") boolean demoMode) {
        this.authService = authService;
        this.demoMode = demoMode;
    }

    @GetMapping("/demo-accounts")
    public ApiResponse<Map<String, Object>> demoAccounts() {
        if (!demoMode) {
            throw new ApiException(ErrorCode.NOT_FOUND, "演示账号列表未开放");
        }
        DemoSummary summary = authService.demoSummary();
        return ApiResponse.ok(Map.of(
                "counts", summary.counts(),
                "accounts", summary.samples()));
    }

    @PostMapping("/login")
    public ResponseEntity<ApiResponse<LoginResult>> login(@RequestBody(required = false) LoginRequest request) {
        LoginResult result = authService.login(request == null ? null : request.userId());
        ResponseCookie cookie = ResponseCookie.from("sid", result.token())
                .httpOnly(true)
                .path("/")
                .sameSite("Lax")
                .maxAge(authService.ttl())
                .build();
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookie.toString())
                .body(ApiResponse.ok(result));
    }

    @GetMapping("/me")
    public ApiResponse<MeView> me() {
        return ApiResponse.ok(authService.me(CurrentUserHolder.require()));
    }

    /** 退出登录幂等：会话不存在也返回 200，前端无需判断。 */
    @PostMapping("/logout")
    public ResponseEntity<ApiResponse<Void>> logout(HttpServletRequest request) {
        // 从请求中获取token
        Object token = request.getAttribute(AuthInterceptor.TOKEN_ATTRIBUTE);
        if (token != null) {
            authService.logout(token.toString());
        } else {
            authService.logout(AuthInterceptor.resolveToken(request));
        }
        ResponseCookie cookie = ResponseCookie.from("sid", "")
                .httpOnly(true)
                .path("/")
                .maxAge(0)
                .build();
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookie.toString())
                .body(ApiResponse.ok("logged_out", null));
    }
}
