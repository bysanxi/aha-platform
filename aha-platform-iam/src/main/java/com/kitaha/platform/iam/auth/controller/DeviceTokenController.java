package com.kitaha.platform.iam.auth.controller;

import cn.dev33.satoken.annotation.SaIgnore;
import com.kitaha.platform.iam.auth.session.SessionProtocol;
import com.kitaha.platform.iam.contract.session.DeviceSessionApi.Reply;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class DeviceTokenController {
    private final SessionProtocol protocol;
    private final HttpServletResponse response;

    public record Refresh(String sessionRef, String operationId, String refreshToken) {
        @Override public String toString() { return "[device refresh]"; }
    }

    @SaIgnore
    @PostMapping("/token/device/refresh")
    public Reply refresh(@RequestBody Refresh body, @RequestHeader(value = "DPoP", required = false) String proof) {
        response.setHeader("Cache-Control", "no-store");
        return protocol.refresh(body.sessionRef(), body.operationId(), body.refreshToken(), proof);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Void> malformed() {
        return ResponseEntity.badRequest().header("Cache-Control", "no-store").build();
    }
}
